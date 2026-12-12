//! 本体治理服务（等价于 Java `OntGovernanceService`）。
//! 涵盖：
//! - 三类绑定并发漂移巡检 (`driftCheck`)
//! - 变更影响面分析 (`impactAnalysis`)
//! - 数据表反向建模草稿 (`reverseDraft`)
//! - 本体版本快照发布、列表与事务回滚 (`publishSnapshot` / `listSnapshots` / `rollbackSnapshot`)

use crate::auth::TenantCtx;
use crate::binding_service::OntBindingService;
use crate::cache::OntologyCacheService;
use crate::config::OntologyDomainConfig;
use crate::downstream::OntologyDownstreamClient;
use crate::model_service::OntModelService;
use crate::models::{
    CreateClassRequest, CreatePropertyRequest, DriftCheckVO, DriftItemVO, ImpactAnalysisVO,
    OntAction, OntClass, OntDataBinding, OntKnowledgeBinding, OntProperty, OntRelation,
    OntVersionSnapshot, PublishSnapshotRequest, ReverseDraftRequest, ReverseDraftVO,
    SaveDataBindingRequest,
};
use crate::rules::evaluate_action_drift;
use futures_util::future::join_all;
use gateway_kernel::GatewayError;
use serde::{Deserialize, Serialize};
use sqlx::MySqlPool;
use std::collections::HashSet;
use std::sync::Arc;

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
struct OntologySnapshotPayload {
    classes: Vec<OntClass>,
    properties: Vec<OntProperty>,
    relations: Vec<OntRelation>,
    data_bindings: Vec<OntDataBinding>,
    knowledge_bindings: Vec<OntKnowledgeBinding>,
    actions: Vec<OntAction>,
}

#[derive(Clone)]
pub struct OntGovernanceService {
    db: MySqlPool,
    cfg: OntologyDomainConfig,
    cache: Arc<OntologyCacheService>,
    downstream: OntologyDownstreamClient,
    model_service: OntModelService,
    binding_service: OntBindingService,
}

impl OntGovernanceService {
    pub fn new(
        db: MySqlPool,
        cfg: OntologyDomainConfig,
        cache: Arc<OntologyCacheService>,
        downstream: OntologyDownstreamClient,
        model_service: OntModelService,
        binding_service: OntBindingService,
    ) -> Self {
        Self {
            db,
            cfg,
            cache,
            downstream,
            model_service,
            binding_service,
        }
    }

    /// 并发漂移巡检：同时检查数据绑定、知识绑定、动作绑定，并写回各表的 `drift_status`。
    pub async fn drift_check(
        &self,
        ctx: &TenantCtx,
        class_id: Option<i64>,
    ) -> Result<DriftCheckVO, GatewayError> {
        let (data_bindings, kb_bindings, actions) = tokio::try_join!(
            self.binding_service.list_data_bindings(ctx, class_id),
            self.binding_service.list_knowledge_bindings(ctx, class_id),
            self.binding_service.list_actions(ctx, class_id),
        )?;

        let data_futs = data_bindings.into_iter().map(|b| {
            let ds = self.downstream.clone();
            let db = self.db.clone();
            let ctx = ctx.clone();
            async move {
                let (status, detail) = match ds
                    .fetch_table_columns(&ctx, &b.source_service, &b.dataset_or_table)
                    .await
                {
                    Ok(cols) => {
                        let col_names: HashSet<String> = cols
                            .iter()
                            .map(|c| c.name.trim().to_ascii_lowercase())
                            .collect();
                        if cols.is_empty() {
                            ("DRIFTED".to_string(), "下游表不存在或列结构为空".to_string())
                        } else if !col_names.contains(&b.primary_key_field.trim().to_ascii_lowercase())
                        {
                            (
                                "DRIFTED".to_string(),
                                format!("主键列 {} 在下游表中不存在", b.primary_key_field),
                            )
                        } else {
                            ("SYNCED".to_string(), "正常".to_string())
                        }
                    }
                    Err(e) => ("UNKNOWN".to_string(), format!("检查表结构失败: {}", e)),
                };
                if b.tenant_id == ctx.tenant_id {
                    let _ = sqlx::query(
                        "UPDATE ont_data_binding SET drift_status = ?, updated_at = NOW() WHERE id = ?",
                    )
                    .bind(&status)
                    .bind(b.id)
                    .execute(&db)
                    .await;
                }
                DriftItemVO {
                    binding_type: "DATA".to_string(),
                    binding_id: b.id,
                    class_id: b.class_id,
                    target: format!("{}:{}", b.source_service, b.dataset_or_table),
                    status,
                    detail,
                }
            }
        });

        let kb_futs = kb_bindings.into_iter().map(|b| {
            let ds = self.downstream.clone();
            let db = self.db.clone();
            let ctx = ctx.clone();
            async move {
                let (status, detail) = match ds
                    .check_knowledge_asset_exists(&ctx, &b.target_type, &b.target_id.to_string())
                    .await
                {
                    Ok(true) => ("SYNCED".to_string(), "正常".to_string()),
                    Ok(false) => ("DRIFTED".to_string(), "目标知识资产已删除或不存在".to_string()),
                    Err(e) => ("UNKNOWN".to_string(), e),
                };
                if b.tenant_id == ctx.tenant_id {
                    let _ = sqlx::query(
                        "UPDATE ont_knowledge_binding SET drift_status = ?, updated_at = NOW() WHERE id = ?",
                    )
                    .bind(&status)
                    .bind(b.id)
                    .execute(&db)
                    .await;
                }
                DriftItemVO {
                    binding_type: "KNOWLEDGE".to_string(),
                    binding_id: b.id,
                    class_id: b.class_id,
                    target: format!("{}:{}", b.target_type, b.target_id),
                    status,
                    detail,
                }
            }
        });

        let action_futs = actions.into_iter().map(|a| {
            let ds = self.downstream.clone();
            let db = self.db.clone();
            let cfg = self.cfg.clone();
            let ctx = ctx.clone();
            async move {
                let service_resolvable = a
                    .target_service
                    .as_deref()
                    .and_then(|s| cfg.resolve_service_base_url(s))
                    .is_some();
                let static_res = evaluate_action_drift(&a, service_resolvable);
                let (status, detail) = if static_res.drifted {
                    ("DRIFTED".to_string(), static_res.reasons.join("; "))
                } else if a
                    .target_service
                    .as_deref()
                    .map(str::trim)
                    .unwrap_or("")
                    .is_empty()
                {
                    match ds
                        .check_agent_target_enabled(&ctx, &a.target_type, &a.target_code)
                        .await
                    {
                        Ok(true) => ("SYNCED".to_string(), "正常".to_string()),
                        Ok(false) => ("DRIFTED".to_string(), "智能体目标未注册或已停用".to_string()),
                        Err(e) => ("UNKNOWN".to_string(), e),
                    }
                } else {
                    ("SYNCED".to_string(), "正常".to_string())
                };
                if a.tenant_id == ctx.tenant_id {
                    let _ = sqlx::query(
                        "UPDATE ont_action SET drift_status = ?, updated_at = NOW() WHERE id = ?",
                    )
                    .bind(&status)
                    .bind(a.id)
                    .execute(&db)
                    .await;
                }
                DriftItemVO {
                    binding_type: "ACTION".to_string(),
                    binding_id: a.id,
                    class_id: a.class_id,
                    target: a.action_code,
                    status,
                    detail,
                }
            }
        });

        let (data_items, kb_items, action_items) =
            tokio::join!(join_all(data_futs), join_all(kb_futs), join_all(action_futs));

        let mut items = Vec::with_capacity(data_items.len() + kb_items.len() + action_items.len());
        items.extend(data_items);
        items.extend(kb_items);
        items.extend(action_items);

        let drifted_count = items.iter().filter(|i| i.status == "DRIFTED").count();
        let degraded = items.iter().filter(|i| i.status == "UNKNOWN").count();
        Ok(DriftCheckVO {
            total_checked: items.len(),
            drifted_count,
            degraded,
            items,
        })
    }

    /// 影响面分析：统计指定对象类的直接子类、关联对象类、数据绑定、知识绑定与动作绑定。
    pub async fn impact_analysis(
        &self,
        ctx: &TenantCtx,
        code_or_id: &str,
    ) -> Result<ImpactAnalysisVO, GatewayError> {
        let ont_class = self
            .model_service
            .resolve_class(ctx.tenant_id, code_or_id)
            .await?;

        let (all_classes, rels, data_bindings, kb_bindings, actions) = tokio::try_join!(
            self.model_service.list_merged_classes(ctx.tenant_id, true),
            self.model_service
                .list_relations_for_class(ctx.tenant_id, ont_class.id),
            self.model_service
                .list_data_bindings_by_class(ctx.tenant_id, ont_class.id),
            self.model_service
                .list_knowledge_bindings_by_class(ctx.tenant_id, ont_class.id),
            self.model_service
                .list_actions_by_class(ctx.tenant_id, ont_class.id),
        )?;

        let child_classes: Vec<String> = all_classes
            .iter()
            .filter(|c| c.parent_id == Some(ont_class.id))
            .map(|c| c.code.clone())
            .collect();

        let mut related_set = HashSet::new();
        for r in rels {
            let other_id = if r.source_class_id == ont_class.id {
                r.target_class_id
            } else {
                r.source_class_id
            };
            if let Some(other) = all_classes.iter().find(|c| c.id == other_id) {
                related_set.insert(other.code.clone());
            }
        }
        let mut related_classes: Vec<String> = related_set.into_iter().collect();
        related_classes.sort();

        Ok(ImpactAnalysisVO {
            class_id: ont_class.id,
            class_code: ont_class.code,
            class_name: ont_class.name,
            child_classes,
            related_classes,
            data_bindings: data_bindings
                .into_iter()
                .map(|b| format!("{}:{}", b.source_service, b.dataset_or_table))
                .collect(),
            knowledge_bindings: kb_bindings
                .into_iter()
                .map(|b| format!("{}:{}", b.target_type, b.target_id))
                .collect(),
            actions: actions.into_iter().map(|a| a.action_code).collect(),
        })
    }

    /// 反向建模草稿：从下游数据表拉取列结构，自动生成 DRAFT 状态对象类、属性及数据绑定。
    pub async fn reverse_draft(
        &self,
        ctx: &TenantCtx,
        req: ReverseDraftRequest,
    ) -> Result<ReverseDraftVO, GatewayError> {
        let dataset = req.dataset_or_table.trim();
        if dataset.is_empty() {
            return Err(GatewayError::BadRequest("datasetOrTable 不能为空".to_string()));
        }
        let source_service = req
            .source_service
            .as_deref()
            .map(str::trim)
            .filter(|s| !s.is_empty())
            .unwrap_or("data-warehouse")
            .to_string();

        let columns = self
            .downstream
            .fetch_table_columns(ctx, &source_service, dataset)
            .await?;

        let class_code = req
            .class_code
            .as_deref()
            .map(str::trim)
            .filter(|s| !s.is_empty())
            .map(String::from)
            .unwrap_or_else(|| sanitize_code(dataset));
        let class_name = req
            .class_name
            .as_deref()
            .map(str::trim)
            .filter(|s| !s.is_empty())
            .map(String::from)
            .unwrap_or_else(|| class_code.clone());

        let ont_class = self
            .model_service
            .create_class(
                ctx,
                CreateClassRequest {
                    parent_id: None,
                    code: class_code,
                    name: class_name,
                    version: Some("1.0.0".to_string()),
                    approval_status: Some(self.cfg.approval_gate.effective_initial_status()),
                    aliases: None,
                    is_platform_base: Some(false),
                },
            )
            .await?;

        let mut created_properties = Vec::with_capacity(columns.len());
        for col in &columns {
            let prop_name = col
                .comment
                .as_deref()
                .map(str::trim)
                .filter(|s| !s.is_empty())
                .unwrap_or(&col.name)
                .to_string();
            let prop = self
                .model_service
                .create_property(
                    ctx,
                    CreatePropertyRequest {
                        class_id: ont_class.id,
                        code: col.name.clone(),
                        name: prop_name,
                        data_type: map_sql_type_to_ont_type(&col.data_type).to_string(),
                        is_required: Some(!col.nullable),
                        aliases: None,
                        property_kind: Some("ATTRIBUTE".to_string()),
                        metric_formula: None,
                    },
                )
                .await?;
            created_properties.push(prop);
        }

        let pk = req
            .primary_key_field
            .as_deref()
            .map(str::trim)
            .filter(|s| !s.is_empty())
            .map(String::from)
            .or_else(|| {
                columns
                    .iter()
                    .find(|c| c.name.eq_ignore_ascii_case("id"))
                    .or_else(|| columns.first())
                    .map(|c| c.name.clone())
            })
            .unwrap_or_else(|| "id".to_string());

        let data_binding = self
            .binding_service
            .save_data_binding(
                ctx,
                SaveDataBindingRequest {
                    id: None,
                    class_id: ont_class.id,
                    source_service,
                    dataset_or_table: dataset.to_string(),
                    primary_key_field: pk,
                    display_field: req.display_field,
                    field_mapping_json: None,
                    row_scope_field: req.row_scope_field,
                    mask_rule_codes: None,
                    mask_rule_codes_json: None,
                    enabled: Some(true),
                },
            )
            .await?;

        Ok(ReverseDraftVO {
            ont_class,
            created_properties,
            data_binding,
        })
    }

    /// 发布租户当前完整本体快照。
    pub async fn publish_snapshot(
        &self,
        ctx: &TenantCtx,
        req: PublishSnapshotRequest,
    ) -> Result<OntVersionSnapshot, GatewayError> {
        let tag = req.version_tag.trim();
        if tag.is_empty() {
            return Err(GatewayError::BadRequest("versionTag 不能为空".to_string()));
        }

        let (classes, props, rels, data_b, kb_b, actions) = tokio::try_join!(
            sqlx::query_as::<_, OntClass>(
                "SELECT id, tenant_id, parent_id, code, name, version, approval_status, \
                 aliases_json, is_platform_base, deleted, created_by, updated_by, created_at, updated_at \
                 FROM ont_class WHERE tenant_id = ? AND deleted = 0 ORDER BY id ASC"
            )
            .bind(ctx.tenant_id)
            .fetch_all(&self.db),
            sqlx::query_as::<_, OntProperty>(
                "SELECT id, tenant_id, class_id, code, name, data_type, is_required, aliases_json, \
                 property_kind, metric_formula, deleted, created_by, updated_by, created_at, updated_at \
                 FROM ont_property WHERE tenant_id = ? AND deleted = 0 ORDER BY id ASC"
            )
            .bind(ctx.tenant_id)
            .fetch_all(&self.db),
            sqlx::query_as::<_, OntRelation>(
                "SELECT id, tenant_id, source_class_id, target_class_id, code, name, aliases_json, \
                 deleted, created_by, updated_by, created_at, updated_at \
                 FROM ont_relation WHERE tenant_id = ? AND deleted = 0 ORDER BY id ASC"
            )
            .bind(ctx.tenant_id)
            .fetch_all(&self.db),
            sqlx::query_as::<_, OntDataBinding>(
                "SELECT id, tenant_id, class_id, source_service, dataset_or_table, primary_key_field, \
                 display_field, field_mapping_json, row_scope_field, mask_rule_codes_json, drift_status, \
                 enabled, created_at, updated_at \
                 FROM ont_data_binding WHERE tenant_id = ? ORDER BY id ASC"
            )
            .bind(ctx.tenant_id)
            .fetch_all(&self.db),
            sqlx::query_as::<_, OntKnowledgeBinding>(
                "SELECT id, tenant_id, class_id, target_type, target_id, \
                 CAST(binding_weight AS DOUBLE) AS binding_weight, drift_status, enabled, created_at, updated_at \
                 FROM ont_knowledge_binding WHERE tenant_id = ? ORDER BY id ASC"
            )
            .bind(ctx.tenant_id)
            .fetch_all(&self.db),
            sqlx::query_as::<_, OntAction>(
                "SELECT id, tenant_id, class_id, action_code, action_name, aliases_json, description, \
                 target_type, target_code, target_service, http_method, endpoint_path, param_mapping_json, \
                 required_perm_code, require_approval, risk_level, requires_confirmation, confusable_with, \
                 required_slots, drift_status, enabled, created_at, updated_at \
                 FROM ont_action WHERE tenant_id = ? ORDER BY id ASC"
            )
            .bind(ctx.tenant_id)
            .fetch_all(&self.db),
        )
        .map_err(|e| GatewayError::Internal(format!("query snapshot data failed: {}", e)))?;

        let payload = OntologySnapshotPayload {
            classes,
            properties: props,
            relations: rels,
            data_bindings: data_b,
            knowledge_bindings: kb_b,
            actions,
        };
        let snapshot_json = serde_json::to_string(&payload)
            .map_err(|e| GatewayError::Internal(format!("serialize snapshot failed: {}", e)))?;

        let res = sqlx::query(
            "INSERT INTO ont_version_snapshot (tenant_id, version_tag, snapshot_json, published_by, created_at) \
             VALUES (?, ?, ?, ?, NOW())",
        )
        .bind(ctx.tenant_id)
        .bind(tag)
        .bind(&snapshot_json)
        .bind(ctx.user_id)
        .execute(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("insert snapshot failed: {}", e)))?;

        self.cache.evict_tenant_all(ctx.tenant_id).await;
        let new_id = res.last_insert_id() as i64;
        sqlx::query_as(
            "SELECT id, tenant_id, version_tag, snapshot_json, published_by, created_at \
             FROM ont_version_snapshot WHERE id = ?",
        )
        .bind(new_id)
        .fetch_one(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("fetch snapshot failed: {}", e)))
    }

    pub async fn list_snapshots(
        &self,
        ctx: &TenantCtx,
    ) -> Result<Vec<OntVersionSnapshot>, GatewayError> {
        sqlx::query_as(
            "SELECT id, tenant_id, version_tag, snapshot_json, published_by, created_at \
             FROM ont_version_snapshot WHERE tenant_id = ? ORDER BY id DESC LIMIT 50",
        )
        .bind(ctx.tenant_id)
        .fetch_all(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("list snapshots failed: {}", e)))
    }

    /// 事务回滚到指定历史快照并清空该租户全部语义上下文缓存。
    pub async fn rollback_snapshot(
        &self,
        ctx: &TenantCtx,
        snapshot_id: i64,
    ) -> Result<(), GatewayError> {
        let snap: OntVersionSnapshot = sqlx::query_as(
            "SELECT id, tenant_id, version_tag, snapshot_json, published_by, created_at \
             FROM ont_version_snapshot WHERE id = ? AND tenant_id = ?",
        )
        .bind(snapshot_id)
        .bind(ctx.tenant_id)
        .fetch_optional(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("query snapshot failed: {}", e)))?
        .ok_or_else(|| GatewayError::NotFound(format!("版本快照不存在: {}", snapshot_id)))?;

        let payload: OntologySnapshotPayload = serde_json::from_str(&snap.snapshot_json)
            .map_err(|e| GatewayError::Internal(format!("parse snapshot json failed: {}", e)))?;

        let mut tx = self
            .db
            .begin()
            .await
            .map_err(|e| GatewayError::Internal(format!("begin rollback tx failed: {}", e)))?;

        // 清理租户当前数据
        sqlx::query("DELETE FROM ont_action WHERE tenant_id = ?")
            .bind(ctx.tenant_id)
            .execute(&mut *tx)
            .await
            .map_err(|e| GatewayError::Internal(format!("clear ont_action failed: {}", e)))?;
        sqlx::query("DELETE FROM ont_knowledge_binding WHERE tenant_id = ?")
            .bind(ctx.tenant_id)
            .execute(&mut *tx)
            .await
            .map_err(|e| GatewayError::Internal(format!("clear ont_knowledge_binding failed: {}", e)))?;
        sqlx::query("DELETE FROM ont_data_binding WHERE tenant_id = ?")
            .bind(ctx.tenant_id)
            .execute(&mut *tx)
            .await
            .map_err(|e| GatewayError::Internal(format!("clear ont_data_binding failed: {}", e)))?;
        sqlx::query("DELETE FROM ont_relation WHERE tenant_id = ?")
            .bind(ctx.tenant_id)
            .execute(&mut *tx)
            .await
            .map_err(|e| GatewayError::Internal(format!("clear ont_relation failed: {}", e)))?;
        sqlx::query("DELETE FROM ont_property WHERE tenant_id = ?")
            .bind(ctx.tenant_id)
            .execute(&mut *tx)
            .await
            .map_err(|e| GatewayError::Internal(format!("clear ont_property failed: {}", e)))?;
        sqlx::query("DELETE FROM ont_class WHERE tenant_id = ?")
            .bind(ctx.tenant_id)
            .execute(&mut *tx)
            .await
            .map_err(|e| GatewayError::Internal(format!("clear ont_class failed: {}", e)))?;

        // 恢复快照中的记录（保留原始 ID 以维持引用完整性）
        for c in payload.classes {
            sqlx::query(
                "INSERT INTO ont_class (id, tenant_id, parent_id, code, name, version, approval_status, \
                 aliases_json, is_platform_base, deleted, created_by, updated_by, created_at, updated_at) \
                 VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 0, ?, ?, NOW(), NOW())",
            )
            .bind(c.id)
            .bind(ctx.tenant_id)
            .bind(c.parent_id)
            .bind(&c.code)
            .bind(&c.name)
            .bind(c.version.unwrap_or(1))
            .bind(&c.approval_status)
            .bind(&c.aliases_json)
            .bind(c.is_platform_base.unwrap_or(0))
            .bind(c.created_by.unwrap_or(ctx.user_id))
            .bind(ctx.user_id)
            .execute(&mut *tx)
            .await
            .map_err(|e| GatewayError::Internal(format!("restore ont_class failed: {}", e)))?;
        }
        for p in payload.properties {
            sqlx::query(
                "INSERT INTO ont_property (id, tenant_id, class_id, code, name, data_type, is_required, \
                 aliases_json, property_kind, metric_formula, deleted, created_by, updated_by, created_at, updated_at) \
                 VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0, ?, ?, NOW(), NOW())",
            )
            .bind(p.id)
            .bind(ctx.tenant_id)
            .bind(p.class_id)
            .bind(&p.code)
            .bind(&p.name)
            .bind(&p.data_type)
            .bind(p.is_required.unwrap_or(0))
            .bind(&p.aliases_json)
            .bind(&p.property_kind)
            .bind(&p.metric_formula)
            .bind(p.created_by.unwrap_or(ctx.user_id))
            .bind(ctx.user_id)
            .execute(&mut *tx)
            .await
            .map_err(|e| GatewayError::Internal(format!("restore ont_property failed: {}", e)))?;
        }
        for r in payload.relations {
            sqlx::query(
                "INSERT INTO ont_relation (id, tenant_id, source_class_id, target_class_id, code, name, \
                 aliases_json, deleted, created_by, updated_by, created_at, updated_at) \
                 VALUES (?, ?, ?, ?, ?, ?, ?, 0, ?, ?, NOW(), NOW())",
            )
            .bind(r.id)
            .bind(ctx.tenant_id)
            .bind(r.source_class_id)
            .bind(r.target_class_id)
            .bind(&r.code)
            .bind(&r.name)
            .bind(&r.aliases_json)
            .bind(r.created_by.unwrap_or(ctx.user_id))
            .bind(ctx.user_id)
            .execute(&mut *tx)
            .await
            .map_err(|e| GatewayError::Internal(format!("restore ont_relation failed: {}", e)))?;
        }
        for b in payload.data_bindings {
            sqlx::query(
                "INSERT INTO ont_data_binding (id, tenant_id, class_id, source_service, dataset_or_table, \
                 primary_key_field, display_field, field_mapping_json, row_scope_field, mask_rule_codes_json, \
                 drift_status, enabled, created_at, updated_at) \
                 VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, NOW(), NOW())",
            )
            .bind(b.id)
            .bind(ctx.tenant_id)
            .bind(b.class_id)
            .bind(&b.source_service)
            .bind(&b.dataset_or_table)
            .bind(&b.primary_key_field)
            .bind(&b.display_field)
            .bind(&b.field_mapping_json)
            .bind(&b.row_scope_field)
            .bind(&b.mask_rule_codes_json)
            .bind(&b.drift_status)
            .bind(b.enabled.unwrap_or(1))
            .execute(&mut *tx)
            .await
            .map_err(|e| GatewayError::Internal(format!("restore ont_data_binding failed: {}", e)))?;
        }
        for b in payload.knowledge_bindings {
            sqlx::query(
                "INSERT INTO ont_knowledge_binding (id, tenant_id, class_id, target_type, target_id, \
                 binding_weight, drift_status, enabled, created_at, updated_at) \
                 VALUES (?, ?, ?, ?, ?, ?, ?, ?, NOW(), NOW())",
            )
            .bind(b.id)
            .bind(ctx.tenant_id)
            .bind(b.class_id)
            .bind(&b.target_type)
            .bind(b.target_id)
            .bind(b.binding_weight.unwrap_or(1.0))
            .bind(&b.drift_status)
            .bind(b.enabled.unwrap_or(1))
            .execute(&mut *tx)
            .await
            .map_err(|e| {
                GatewayError::Internal(format!("restore ont_knowledge_binding failed: {}", e))
            })?;
        }
        for a in payload.actions {
            sqlx::query(
                "INSERT INTO ont_action (id, tenant_id, class_id, action_code, action_name, aliases_json, \
                 description, target_type, target_code, target_service, http_method, endpoint_path, \
                 param_mapping_json, required_perm_code, require_approval, risk_level, \
                 requires_confirmation, confusable_with, required_slots, drift_status, enabled, \
                 created_at, updated_at) \
                 VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, NOW(), NOW())",
            )
            .bind(a.id)
            .bind(ctx.tenant_id)
            .bind(a.class_id)
            .bind(&a.action_code)
            .bind(&a.action_name)
            .bind(&a.aliases_json)
            .bind(&a.description)
            .bind(&a.target_type)
            .bind(&a.target_code)
            .bind(&a.target_service)
            .bind(&a.http_method)
            .bind(&a.endpoint_path)
            .bind(&a.param_mapping_json)
            .bind(&a.required_perm_code)
            .bind(a.require_approval.unwrap_or(0))
            .bind(&a.risk_level)
            .bind(a.requires_confirmation.unwrap_or(0))
            .bind(&a.confusable_with)
            .bind(&a.required_slots)
            .bind(&a.drift_status)
            .bind(a.enabled.unwrap_or(1))
            .execute(&mut *tx)
            .await
            .map_err(|e| GatewayError::Internal(format!("restore ont_action failed: {}", e)))?;
        }

        tx.commit()
            .await
            .map_err(|e| GatewayError::Internal(format!("commit rollback tx failed: {}", e)))?;

        self.cache.evict_tenant_all(ctx.tenant_id).await;
        Ok(())
    }
}

fn sanitize_code(dataset: &str) -> String {
    let last = dataset.rsplit('.').next().unwrap_or(dataset);
    let cleaned: String = last
        .chars()
        .map(|c| {
            if c.is_ascii_alphanumeric() || c == '_' {
                c.to_ascii_lowercase()
            } else {
                '_'
            }
        })
        .collect();
    if cleaned.is_empty() {
        "ont_entity".to_string()
    } else {
        cleaned
    }
}

fn map_sql_type_to_ont_type(sql_type: &str) -> &'static str {
    let up = sql_type.trim().to_ascii_uppercase();
    if up.contains("INT") {
        "INTEGER"
    } else if up.contains("DECIMAL") || up.contains("NUMERIC") || up.contains("DOUBLE") || up.contains("FLOAT") {
        "NUMBER"
    } else if up.contains("BOOL") || up.contains("BIT") {
        "BOOLEAN"
    } else if up.contains("DATE") || up.contains("TIME") {
        "DATETIME"
    } else if up.contains("JSON") {
        "JSON"
    } else {
        "STRING"
    }
}
