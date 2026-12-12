//! 本体语义引擎与动作派发服务（等价于 Java `OntSemanticEngineService`）。
//! 涵盖：
//! - 两级缓存语义上下文聚合（2-Hop BFS 关系展开 + 数据资产情报并发拉取）
//! - 受控对象预览（行级数据域下推 + 敏感列脱敏 + 批量关联对象展开）
//! - 动作预演 `dryRunAction` 与受控派发 `dispatchAction`（审批门禁、槽位解析、一次性审批单、直连 REST/Agent 路由、回包脱敏）

use crate::approval::{ApprovalTicket, ApprovalTicketService};
use crate::auth::{check_action_permission, load_user_permissions, TenantCtx};
use crate::cache::OntologyCacheService;
use crate::config::{render_message, OntologyDomainConfig};
use crate::downstream::OntologyDownstreamClient;
use crate::masking::{mask_json_value, mask_row, normalize_rule_codes};
use crate::model_service::OntModelService;
use crate::models::{
    parse_string_list_json, ActionDispatchRequest, ActionDispatchVO, ActionDryRunVO,
    ApproveTicketRequest, OntAction, OntClass, OntDataBinding, OntRelation, PreviewObjectsRequest,
    PreviewObjectsVO, RelationPathVO, SemanticContextVO,
};
use crate::rules::resolve_action_slots;
use admin_infra::RedisHelper;
use futures_util::future::join_all;
use gateway_kernel::GatewayError;
use serde_json::{Map, Value};
use sqlx::MySqlPool;
use std::collections::{HashMap, HashSet, VecDeque};
use std::sync::Arc;

const MAX_RELATION_DEPTH: i32 = 2;

#[derive(Clone)]
pub struct OntSemanticEngineService {
    db: MySqlPool,
    redis: Option<RedisHelper>,
    cfg: OntologyDomainConfig,
    cache: Arc<OntologyCacheService>,
    approval: Arc<ApprovalTicketService>,
    downstream: OntologyDownstreamClient,
    model_service: OntModelService,
}

impl OntSemanticEngineService {
    pub fn new(
        db: MySqlPool,
        redis: Option<RedisHelper>,
        cfg: OntologyDomainConfig,
        cache: Arc<OntologyCacheService>,
        approval: Arc<ApprovalTicketService>,
        downstream: OntologyDownstreamClient,
        model_service: OntModelService,
    ) -> Self {
        Self {
            db,
            redis,
            cfg,
            cache,
            approval,
            downstream,
            model_service,
        }
    }

    /// 聚合对象类完整语义上下文（通过 L1+L2 缓存加速，未命中时并发拉取属性/关系/绑定/动作与数据情报）。
    pub async fn semantic_context(
        &self,
        ctx: &TenantCtx,
        code_or_id: &str,
    ) -> Result<SemanticContextVO, GatewayError> {
        let ont_class = self
            .model_service
            .resolve_class(ctx.tenant_id, code_or_id)
            .await?;
        self.model_service.ensure_class_approved(&ont_class)?;

        if let Some(cached) = self.cache.get(ctx.tenant_id, &ont_class.code).await {
            return Ok(cached);
        }

        let (all_classes, all_relations, props, data_bindings, kb_bindings, actions) =
            tokio::try_join!(
                self.model_service.list_merged_classes(ctx.tenant_id, true),
                self.model_service.list_all_relations(ctx.tenant_id),
                self.model_service
                    .list_properties_by_class(ctx.tenant_id, ont_class.id),
                self.model_service
                    .list_data_bindings_by_class(ctx.tenant_id, ont_class.id),
                self.model_service
                    .list_knowledge_bindings_by_class(ctx.tenant_id, ont_class.id),
                self.model_service
                    .list_actions_by_class(ctx.tenant_id, ont_class.id),
            )?;

        let relation_paths =
            expand_relations_bfs(&ont_class, &all_classes, &all_relations, MAX_RELATION_DEPTH);

        let enabled_data: Vec<OntDataBinding> = data_bindings
            .into_iter()
            .filter(|b| b.enabled.unwrap_or(1) == 1)
            .collect();
        let enabled_kb = kb_bindings
            .into_iter()
            .filter(|b| b.enabled.unwrap_or(1) == 1)
            .collect();
        let enabled_actions = actions
            .into_iter()
            .filter(|a| a.enabled.unwrap_or(1) == 1)
            .collect();

        // 并发拉取各数据绑定的血缘/质量情报
        let intel_futs = enabled_data.iter().map(|b| {
            self.downstream
                .fetch_dataset_intelligence(ctx, &b.source_service, &b.dataset_or_table)
        });
        let dataset_intelligence: Vec<Value> = join_all(intel_futs)
            .await
            .into_iter()
            .flatten()
            .collect();

        let vo = SemanticContextVO {
            class_id: ont_class.id,
            class_code: ont_class.code.clone(),
            class_name: ont_class.name.clone(),
            version: ont_class.version.map(|v| v.to_string()),
            approval_status: ont_class.approval_status.clone(),
            aliases: parse_string_list_json(ont_class.aliases_json.as_deref()),
            properties: props,
            relations: relation_paths,
            data_bindings: enabled_data,
            knowledge_bindings: enabled_kb,
            actions: enabled_actions,
            dataset_intelligence,
        };

        self.cache.put(ctx.tenant_id, &ont_class.code, &vo).await;
        Ok(vo)
    }

    /// 受控对象实例预览：审批门禁 + 行级数据域下推 + 字段脱敏 + 可选 1-Hop 关联对象展开。
    pub async fn preview_objects(
        &self,
        ctx: &TenantCtx,
        code_or_id: &str,
        req: PreviewObjectsRequest,
    ) -> Result<PreviewObjectsVO, GatewayError> {
        let ont_class = self
            .model_service
            .resolve_class(ctx.tenant_id, code_or_id)
            .await?;
        self.model_service.ensure_class_approved(&ont_class)?;

        let bindings: Vec<OntDataBinding> = self
            .model_service
            .list_data_bindings_by_class(ctx.tenant_id, ont_class.id)
            .await?
            .into_iter()
            .filter(|b| b.enabled.unwrap_or(1) == 1)
            .collect();

        let binding = if let Some(bid) = req.binding_id {
            bindings
                .into_iter()
                .find(|b| b.id == bid)
                .ok_or_else(|| GatewayError::NotFound(format!("未找到指定的数据绑定: {}", bid)))?
        } else {
            bindings
                .into_iter()
                .next()
                .ok_or_else(|| {
                    GatewayError::NotFound(format!("对象类 {} 尚未配置启用的数据绑定", ont_class.code))
                })?
        };

        let row_scope_field = binding
            .row_scope_field
            .as_deref()
            .map(str::trim)
            .filter(|s| !s.is_empty());
        let org_scope = if row_scope_field.is_some() {
            self.downstream.resolve_user_org_scope(ctx).await
        } else {
            Vec::new()
        };
        let row_scope_applied = row_scope_field.is_some() && !org_scope.is_empty();

        let limit = req
            .limit
            .unwrap_or(20)
            .clamp(1, self.cfg.preview_max_rows.max(1));
        let filters = req.filters.unwrap_or_default();

        let raw_rows = self
            .downstream
            .preview_controlled_objects(
                ctx,
                &binding.source_service,
                &binding.dataset_or_table,
                &filters,
                row_scope_field,
                &org_scope,
                limit,
            )
            .await?;

        let rules = normalize_rule_codes(binding.mask_rule_codes_json.as_deref());
        let masked_rows: Vec<Map<String, Value>> = raw_rows
            .into_iter()
            .map(|r| mask_row(r, &rules, &self.cfg.masking.ip))
            .collect();

        let mut expanded_relations: HashMap<String, Vec<Value>> = HashMap::new();
        if req.expand_relations.unwrap_or(false) && !masked_rows.is_empty() {
            let rels = self
                .model_service
                .list_relations_for_class(ctx.tenant_id, ont_class.id)
                .await?;
            let pk_vals: Vec<Value> = masked_rows
                .iter()
                .filter_map(|r| r.get(&binding.primary_key_field).cloned())
                .take(50)
                .collect();
            if !pk_vals.is_empty() {
                for rel in rels.into_iter().take(5) {
                    let target_cid = if rel.source_class_id == ont_class.id {
                        rel.target_class_id
                    } else {
                        rel.source_class_id
                    };
                    if let Ok(t_bindings) = self
                        .model_service
                        .list_data_bindings_by_class(ctx.tenant_id, target_cid)
                        .await
                    {
                        if let Some(tb) = t_bindings.into_iter().find(|b| b.enabled.unwrap_or(1) == 1)
                        {
                            let mut sub_filters = HashMap::new();
                            sub_filters.insert(
                                tb.primary_key_field.clone(),
                                Value::Array(pk_vals.clone()),
                            );
                            if let Ok(sub_rows) = self
                                .downstream
                                .preview_controlled_objects(
                                    ctx,
                                    &tb.source_service,
                                    &tb.dataset_or_table,
                                    &sub_filters,
                                    None,
                                    &[],
                                    50,
                                )
                                .await
                            {
                                let t_rules =
                                    normalize_rule_codes(tb.mask_rule_codes_json.as_deref());
                                let masked_sub: Vec<Value> = sub_rows
                                    .into_iter()
                                    .map(|r| Value::Object(mask_row(r, &t_rules, &self.cfg.masking.ip)))
                                    .collect();
                                expanded_relations.insert(rel.code, masked_sub);
                            }
                        }
                    }
                }
            }
        }

        let total = masked_rows.len();
        Ok(PreviewObjectsVO {
            class_code: ont_class.code,
            source_service: binding.source_service,
            dataset_or_table: binding.dataset_or_table,
            row_scope_applied,
            total,
            rows: masked_rows,
            expanded_relations,
        })
    }

    /// 动作预演（校验权限、解析参数映射与必填槽位，不产生副作用，允许缺槽位时返回缺口列表）。
    pub async fn dry_run_action(
        &self,
        ctx: &TenantCtx,
        action_code: &str,
        req: ActionDispatchRequest,
    ) -> Result<ActionDryRunVO, GatewayError> {
        let action = self.find_enabled_action(ctx.tenant_id, action_code).await?;
        let pk_fields = self.load_class_pk_fields(ctx.tenant_id, action.class_id).await?;
        let perms = load_user_permissions(self.redis.as_ref(), ctx.user_id).await;
        let require_approval = action.require_approval.unwrap_or(0) == 1;
        let permission_granted = check_action_permission(
            &perms,
            &action.action_code,
            action.required_perm_code.as_deref(),
            require_approval,
        );

        let resolved = resolve_action_slots(
            &action,
            req.params.as_ref(),
            req.object_ids.as_deref(),
            &pk_fields,
        );

        let message = if !permission_granted {
            render_message(
                &self.cfg.messages.action_permission_denied,
                &[
                    ("actionCode", &action.action_code),
                    (
                        "permCode",
                        action.required_perm_code.as_deref().unwrap_or("UNSPECIFIED"),
                    ),
                ],
            )
        } else if !resolved.missing_slots.is_empty() {
            render_message(
                &self.cfg.messages.missing_required_slots,
                &[("slots", &resolved.missing_slots.join(", "))],
            )
        } else {
            render_message(
                &self.cfg.messages.action_dry_run_ok,
                &[("actionCode", &action.action_code)],
            )
        };

        Ok(ActionDryRunVO {
            action_code: action.action_code,
            action_name: action.action_name,
            target_type: action.target_type,
            target_code: action.target_code,
            target_service: action.target_service,
            http_method: action.http_method,
            endpoint_path: action.endpoint_path,
            risk_level: action.risk_level.unwrap_or_else(|| "LOW".to_string()),
            require_approval,
            requires_confirmation: action.requires_confirmation.unwrap_or(0) == 1,
            permission_granted,
            missing_slots: resolved.missing_slots,
            mapped_params: resolved.mapped_params,
            message,
        })
    }

    /// 动作正式派发（对象类审批门禁 -> 动作权限 -> 必填槽位 -> 审批单校验/生成 -> 直连 REST 或 Agent 执行 -> 回包脱敏）。
    pub async fn dispatch_action(
        &self,
        ctx: &TenantCtx,
        action_code: &str,
        req: ActionDispatchRequest,
    ) -> Result<ActionDispatchVO, GatewayError> {
        let action = self.find_enabled_action(ctx.tenant_id, action_code).await?;

        // 1. 校验所属对象类是否已通过运行态审批门禁
        let ont_class = self
            .model_service
            .resolve_class(ctx.tenant_id, &action.class_id.to_string())
            .await?;
        self.model_service.ensure_class_approved(&ont_class)?;

        // 2. 动作权限校验
        let perms = load_user_permissions(self.redis.as_ref(), ctx.user_id).await;
        let require_approval = action.require_approval.unwrap_or(0) == 1;
        if !check_action_permission(
            &perms,
            &action.action_code,
            action.required_perm_code.as_deref(),
            require_approval,
        ) {
            let msg = render_message(
                &self.cfg.messages.action_permission_denied,
                &[
                    ("actionCode", &action.action_code),
                    (
                        "permCode",
                        action.required_perm_code.as_deref().unwrap_or("UNSPECIFIED"),
                    ),
                ],
            );
            return Err(GatewayError::Forbidden(msg));
        }

        // 3. 槽位解析与必填项校验（缺失直接 400）
        let pk_fields = self.load_class_pk_fields(ctx.tenant_id, action.class_id).await?;
        let resolved = resolve_action_slots(
            &action,
            req.params.as_ref(),
            req.object_ids.as_deref(),
            &pk_fields,
        );
        if !resolved.missing_slots.is_empty() {
            let msg = render_message(
                &self.cfg.messages.missing_required_slots,
                &[("slots", &resolved.missing_slots.join(", "))],
            );
            return Err(GatewayError::BadRequest(msg));
        }

        // 4. 高危动作审批流
        if require_approval {
            let ticket_id = req
                .approval_ticket_id
                .as_deref()
                .map(str::trim)
                .filter(|s| !s.is_empty());
            match ticket_id {
                None => {
                    let ticket = self
                        .approval
                        .create_ticket(
                            ctx.tenant_id,
                            &action.action_code,
                            ctx.user_id,
                            &resolved.mapped_params,
                            req.reason.clone(),
                        )
                        .await?;
                    let msg = render_message(
                        &self.cfg.messages.action_pending_approval,
                        &[
                            ("actionCode", &action.action_code),
                            ("ticketId", &ticket.ticket_id),
                        ],
                    );
                    return Ok(ActionDispatchVO {
                        status: "PENDING_APPROVAL".to_string(),
                        action_code: action.action_code,
                        approval_ticket_id: Some(ticket.ticket_id),
                        mapped_params: resolved.mapped_params,
                        result: None,
                        message: msg,
                    });
                }
                Some(tid) => {
                    let ok = self
                        .approval
                        .verify_and_consume(
                            ctx.tenant_id,
                            &action.action_code,
                            ctx.user_id,
                            tid,
                            &resolved.mapped_params,
                        )
                        .await?;
                    if !ok {
                        let msg = render_message(
                            &self.cfg.messages.action_ticket_invalid,
                            &[("ticketId", tid)],
                        );
                        return Err(GatewayError::Forbidden(msg));
                    }
                }
            }
        }

        // 5. 路由派发：TOOL 且配置了 targetService + endpointPath 则直连下游，否则转交 ai-agent-service
        let target_service = action.target_service.as_deref().map(str::trim).unwrap_or("");
        let endpoint_path = action.endpoint_path.as_deref().map(str::trim).unwrap_or("");
        let raw_result = if action.target_type.eq_ignore_ascii_case("TOOL")
            && !target_service.is_empty()
            && !endpoint_path.is_empty()
        {
            let method = action
                .http_method
                .as_deref()
                .map(str::trim)
                .filter(|s| !s.is_empty())
                .unwrap_or("POST");
            self.downstream
                .dispatch_direct_rest_action(
                    ctx,
                    target_service,
                    method,
                    endpoint_path,
                    &resolved.mapped_params,
                )
                .await?
        } else {
            self.downstream
                .dispatch_agent_action(
                    ctx,
                    &action.action_code,
                    &action.target_type,
                    &action.target_code,
                    &resolved.mapped_params,
                )
                .await?
        };

        // 6. 回包敏感信息脱敏（按匹配到的数据绑定规则或回退动作所属类的数据绑定规则）
        let masked_result = self
            .mask_action_result(ctx.tenant_id, action.class_id, &resolved.mapped_params, raw_result)
            .await;

        let msg = render_message(
            &self.cfg.messages.action_dispatched,
            &[("actionCode", &action.action_code)],
        );
        Ok(ActionDispatchVO {
            status: "DISPATCHED".to_string(),
            action_code: action.action_code,
            approval_ticket_id: req.approval_ticket_id,
            mapped_params: resolved.mapped_params,
            result: Some(masked_result),
            message: msg,
        })
    }

    pub async fn approve_action_ticket(
        &self,
        ctx: &TenantCtx,
        ticket_id: &str,
        req: ApproveTicketRequest,
    ) -> Result<ApprovalTicket, GatewayError> {
        self.approval
            .approve_ticket(ctx.tenant_id, ticket_id, ctx.user_id, req.comment)
            .await
    }

    pub async fn find_enabled_action(
        &self,
        tenant_id: i64,
        action_code: &str,
    ) -> Result<OntAction, GatewayError> {
        let code = action_code.trim();
        let rows: Vec<OntAction> = sqlx::query_as(
            "SELECT id, tenant_id, class_id, action_code, action_name, aliases_json, description, \
             target_type, target_code, target_service, http_method, endpoint_path, param_mapping_json, \
             required_perm_code, require_approval, risk_level, requires_confirmation, confusable_with, \
             required_slots, drift_status, enabled, created_at, updated_at \
             FROM ont_action \
             WHERE action_code = ? AND enabled = 1 AND (tenant_id = ? OR tenant_id = 0) \
             ORDER BY CASE WHEN tenant_id = ? THEN 0 ELSE 1 END, id ASC LIMIT 1",
        )
        .bind(code)
        .bind(tenant_id)
        .bind(tenant_id)
        .fetch_all(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("query ont_action failed: {}", e)))?;

        rows.into_iter()
            .next()
            .ok_or_else(|| GatewayError::NotFound(format!("未找到启用的动作: {}", code)))
    }

    async fn load_class_pk_fields(
        &self,
        tenant_id: i64,
        class_id: i64,
    ) -> Result<HashSet<String>, GatewayError> {
        let bindings = self
            .model_service
            .list_data_bindings_by_class(tenant_id, class_id)
            .await?;
        Ok(bindings
            .into_iter()
            .filter(|b| b.enabled.unwrap_or(1) == 1)
            .map(|b| b.primary_key_field)
            .collect())
    }

    async fn mask_action_result(
        &self,
        tenant_id: i64,
        class_id: i64,
        mapped_params: &Map<String, Value>,
        raw_result: Value,
    ) -> Value {
        let bindings = self
            .model_service
            .list_data_bindings_by_class(tenant_id, class_id)
            .await
            .unwrap_or_default();

        // 尝试通过参数中的 dataset/table 标识匹配具体数据绑定，否则合并该类全部启用绑定的脱敏规则
        let dataset_hint = mapped_params
            .get("datasetOrTable")
            .or_else(|| mapped_params.get("dataset"))
            .or_else(|| mapped_params.get("table"))
            .and_then(Value::as_str)
            .map(|s| s.trim().to_ascii_lowercase());

        let mut merged_rules = HashSet::new();
        if let Some(hint) = dataset_hint {
            for b in &bindings {
                if b.dataset_or_table.trim().to_ascii_lowercase() == hint {
                    merged_rules.extend(normalize_rule_codes(b.mask_rule_codes_json.as_deref()));
                }
            }
        }
        if merged_rules.is_empty() {
            for b in &bindings {
                if b.enabled.unwrap_or(1) == 1 {
                    merged_rules.extend(normalize_rule_codes(b.mask_rule_codes_json.as_deref()));
                }
            }
        }

        mask_json_value(None, raw_result, &merged_rules, &self.cfg.masking.ip)
    }
}

/// 2-Hop BFS 关系图谱展开（同时追踪 `OUT` 与 `IN` 方向，避免回环重复访问）。
pub fn expand_relations_bfs(
    root: &OntClass,
    all_classes: &[OntClass],
    all_relations: &[OntRelation],
    max_depth: i32,
) -> Vec<RelationPathVO> {
    let class_map: HashMap<i64, &OntClass> = all_classes.iter().map(|c| (c.id, c)).collect();
    let mut visited_classes: HashSet<i64> = HashSet::new();
    let mut visited_edges: HashSet<(i64, i64, String)> = HashSet::new();
    let mut queue: VecDeque<(i64, i32)> = VecDeque::new();
    let mut paths = Vec::new();

    visited_classes.insert(root.id);
    queue.push_back((root.id, 0));

    while let Some((curr_id, depth)) = queue.pop_front() {
        if depth >= max_depth {
            continue;
        }
        let Some(curr_cls) = class_map.get(&curr_id) else {
            continue;
        };
        for rel in all_relations {
            let (dir, next_id) = if rel.source_class_id == curr_id {
                ("OUT", rel.target_class_id)
            } else if rel.target_class_id == curr_id {
                ("IN", rel.source_class_id)
            } else {
                continue;
            };
            let Some(next_cls) = class_map.get(&next_id) else {
                continue;
            };
            let edge_key = (curr_id, next_id, rel.code.clone());
            if !visited_edges.insert(edge_key) {
                continue;
            }
            paths.push(RelationPathVO {
                hop: depth + 1,
                direction: dir.to_string(),
                relation_code: rel.code.clone(),
                relation_name: rel.name.clone(),
                from_class_code: curr_cls.code.clone(),
                to_class_code: next_cls.code.clone(),
                to_class_name: next_cls.name.clone(),
            });
            if visited_classes.insert(next_id) {
                queue.push_back((next_id, depth + 1));
            }
        }
    }
    paths
}
