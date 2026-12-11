//! 绑定与目录服务（等价于 Java `OntBindingService`）。
//! 负责数据绑定、知识绑定、动作绑定的 CRUD，以及运行态可用动作过滤和批量聚合的对象类目录 `classes/catalog`。

use crate::auth::{check_action_permission, load_user_permissions, TenantCtx};
use crate::cache::OntologyCacheService;
use crate::config::OntologyDomainConfig;
use crate::model_service::OntModelService;
use crate::models::{
    parse_string_list_json, to_string_list_json, ClassCatalogItemVO, EntityBindingVO, OntAction,
    OntDataBinding, OntEntityKeyRule, OntKnowledgeBinding, SaveActionRequest,
    SaveDataBindingRequest, SaveEntityKeyRuleRequest, SaveKnowledgeBindingRequest,
};
use admin_infra::{next_snowflake_id, RedisHelper};
use gateway_kernel::GatewayError;
use sqlx::MySqlPool;
use std::collections::HashMap;
use std::sync::Arc;

#[derive(Clone)]
pub struct OntBindingService {
    db: MySqlPool,
    redis: Option<RedisHelper>,
    cfg: OntologyDomainConfig,
    cache: Arc<OntologyCacheService>,
    model_service: OntModelService,
}

impl OntBindingService {
    pub fn new(
        db: MySqlPool,
        redis: Option<RedisHelper>,
        cfg: OntologyDomainConfig,
        cache: Arc<OntologyCacheService>,
        model_service: OntModelService,
    ) -> Self {
        Self {
            db,
            redis,
            cfg,
            cache,
            model_service,
        }
    }

    /// 对象类运行态目录（自动过滤未通过审批门禁的对象类，并批量汇总属性/数据/知识/动作数量，消除 N+1）。
    pub async fn class_catalog(&self, ctx: &TenantCtx) -> Result<Vec<ClassCatalogItemVO>, GatewayError> {
        let classes = self
            .model_service
            .list_merged_classes(ctx.tenant_id, true)
            .await?;

        let mut approved = Vec::with_capacity(classes.len());
        for c in classes {
            match self
                .cfg
                .approval_gate
                .is_status_allowed(c.approval_status.as_deref())
            {
                Ok(true) => approved.push(c),
                Ok(false) => {}
                Err(_) => {
                    return Err(GatewayError::Internal(
                        self.cfg.messages.approval_gate_misconfigured.clone(),
                    ));
                }
            }
        }
        if approved.is_empty() {
            return Ok(Vec::new());
        }

        let (prop_counts, data_counts, kb_counts, action_counts) = tokio::try_join!(
            self.count_by_class(
                "SELECT class_id, COUNT(*) AS cnt FROM ont_property \
                 WHERE deleted = 0 AND (tenant_id = ? OR tenant_id = 0) GROUP BY class_id",
                ctx.tenant_id
            ),
            self.count_by_class(
                "SELECT class_id, COUNT(*) AS cnt FROM ont_data_binding \
                 WHERE enabled = 1 AND (tenant_id = ? OR tenant_id = 0) GROUP BY class_id",
                ctx.tenant_id
            ),
            self.count_by_class(
                "SELECT class_id, COUNT(*) AS cnt FROM ont_knowledge_binding \
                 WHERE enabled = 1 AND (tenant_id = ? OR tenant_id = 0) GROUP BY class_id",
                ctx.tenant_id
            ),
            self.count_by_class(
                "SELECT class_id, COUNT(*) AS cnt FROM ont_action \
                 WHERE enabled = 1 AND (tenant_id = ? OR tenant_id = 0) GROUP BY class_id",
                ctx.tenant_id
            ),
        )?;

        Ok(approved
            .into_iter()
            .map(|c| {
                let cid = c.id;
                ClassCatalogItemVO {
                    id: cid,
                    code: c.code,
                    name: c.name,
                    version: c.version.map(|v| v.to_string()),
                    approval_status: c.approval_status,
                    aliases: parse_string_list_json(c.aliases_json.as_deref()),
                    is_platform_base: c.is_platform_base.unwrap_or(0) == 1 || c.tenant_id == 0,
                    property_count: prop_counts.get(&cid).copied().unwrap_or(0),
                    data_binding_count: data_counts.get(&cid).copied().unwrap_or(0),
                    knowledge_binding_count: kb_counts.get(&cid).copied().unwrap_or(0),
                    action_count: action_counts.get(&cid).copied().unwrap_or(0),
                }
            })
            .collect())
    }

    async fn count_by_class(
        &self,
        sql: &str,
        tenant_id: i64,
    ) -> Result<HashMap<i64, usize>, GatewayError> {
        let rows: Vec<(i64, i64)> = sqlx::query_as(sql)
            .bind(tenant_id)
            .fetch_all(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("batch count query failed: {}", e)))?;
        Ok(rows
            .into_iter()
            .map(|(cid, cnt)| (cid, cnt.max(0) as usize))
            .collect())
    }

    // ======================== Data Bindings ========================

    pub async fn list_data_bindings(
        &self,
        ctx: &TenantCtx,
        class_id: Option<i64>,
    ) -> Result<Vec<OntDataBinding>, GatewayError> {
        if let Some(cid) = class_id {
            self.model_service
                .list_data_bindings_by_class(ctx.tenant_id, cid)
                .await
        } else {
            sqlx::query_as(
                "SELECT id, tenant_id, class_id, source_service, dataset_or_table, primary_key_field, \
                 display_field, field_mapping_json, row_scope_field, mask_rule_codes_json, drift_status, \
                 enabled, created_at, updated_at \
                 FROM ont_data_binding \
                 WHERE tenant_id = ? OR tenant_id = 0 ORDER BY id ASC",
            )
            .bind(ctx.tenant_id)
            .fetch_all(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("list data bindings failed: {}", e)))
        }
    }

    pub async fn save_data_binding(
        &self,
        ctx: &TenantCtx,
        req: SaveDataBindingRequest,
    ) -> Result<OntDataBinding, GatewayError> {
        let mask_json = match (&req.mask_rule_codes_json, &req.mask_rule_codes) {
            (Some(raw), _) if !raw.trim().is_empty() => Some(raw.trim().to_string()),
            (_, Some(list)) => to_string_list_json(Some(list.as_slice())),
            _ => None,
        };
        let enabled = if req.enabled.unwrap_or(true) { 1 } else { 0 };

        let id = if let Some(existing_id) = req.id.filter(|v| *v > 0) {
            let affected = sqlx::query(
                "UPDATE ont_data_binding SET class_id = ?, source_service = ?, dataset_or_table = ?, \
                 primary_key_field = ?, display_field = ?, field_mapping_json = ?, row_scope_field = ?, \
                 mask_rule_codes_json = ?, enabled = ?, updated_at = NOW() \
                 WHERE id = ? AND tenant_id = ?",
            )
            .bind(req.class_id)
            .bind(req.source_service.trim())
            .bind(req.dataset_or_table.trim())
            .bind(req.primary_key_field.trim())
            .bind(&req.display_field)
            .bind(&req.field_mapping_json)
            .bind(&req.row_scope_field)
            .bind(&mask_json)
            .bind(enabled)
            .bind(existing_id)
            .bind(ctx.tenant_id)
            .execute(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("update ont_data_binding failed: {}", e)))?
            .rows_affected();
            if affected == 0 {
                return Err(GatewayError::NotFound(format!("数据绑定不存在: {}", existing_id)));
            }
            existing_id
        } else {
            let res = sqlx::query(
                "INSERT INTO ont_data_binding (tenant_id, class_id, source_service, dataset_or_table, \
                 primary_key_field, display_field, field_mapping_json, row_scope_field, mask_rule_codes_json, \
                 drift_status, enabled, created_at, updated_at) \
                 VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 'OK', ?, NOW(), NOW())",
            )
            .bind(ctx.tenant_id)
            .bind(req.class_id)
            .bind(req.source_service.trim())
            .bind(req.dataset_or_table.trim())
            .bind(req.primary_key_field.trim())
            .bind(&req.display_field)
            .bind(&req.field_mapping_json)
            .bind(&req.row_scope_field)
            .bind(&mask_json)
            .bind(enabled)
            .execute(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("insert ont_data_binding failed: {}", e)))?;
            res.last_insert_id() as i64
        };

        self.model_service
            .evict_class_by_id(ctx.tenant_id, req.class_id)
            .await;

        sqlx::query_as(
            "SELECT id, tenant_id, class_id, source_service, dataset_or_table, primary_key_field, \
             display_field, field_mapping_json, row_scope_field, mask_rule_codes_json, drift_status, \
             enabled, created_at, updated_at FROM ont_data_binding WHERE id = ?",
        )
        .bind(id)
        .fetch_one(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("fetch ont_data_binding failed: {}", e)))
    }

    pub async fn delete_data_binding(&self, ctx: &TenantCtx, id: i64) -> Result<(), GatewayError> {
        let existing: Option<(i64,)> = sqlx::query_as(
            "SELECT class_id FROM ont_data_binding WHERE id = ? AND tenant_id = ?",
        )
        .bind(id)
        .bind(ctx.tenant_id)
        .fetch_optional(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("query ont_data_binding failed: {}", e)))?;
        let Some((class_id,)) = existing else {
            return Err(GatewayError::NotFound(format!("数据绑定不存在: {}", id)));
        };
        sqlx::query("DELETE FROM ont_data_binding WHERE id = ? AND tenant_id = ?")
            .bind(id)
            .bind(ctx.tenant_id)
            .execute(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("delete ont_data_binding failed: {}", e)))?;
        self.model_service
            .evict_class_by_id(ctx.tenant_id, class_id)
            .await;
        Ok(())
    }

    // ======================== Knowledge Bindings ========================

    pub async fn list_knowledge_bindings(
        &self,
        ctx: &TenantCtx,
        class_id: Option<i64>,
    ) -> Result<Vec<OntKnowledgeBinding>, GatewayError> {
        if let Some(cid) = class_id {
            self.model_service
                .list_knowledge_bindings_by_class(ctx.tenant_id, cid)
                .await
        } else {
            sqlx::query_as(
                "SELECT id, tenant_id, class_id, target_type, target_id, \
                 CAST(binding_weight AS DOUBLE) AS binding_weight, drift_status, enabled, created_at, updated_at \
                 FROM ont_knowledge_binding \
                 WHERE tenant_id = ? OR tenant_id = 0 ORDER BY id ASC",
            )
            .bind(ctx.tenant_id)
            .fetch_all(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("list knowledge bindings failed: {}", e)))
        }
    }

    pub async fn save_knowledge_binding(
        &self,
        ctx: &TenantCtx,
        req: SaveKnowledgeBindingRequest,
    ) -> Result<OntKnowledgeBinding, GatewayError> {
        let weight = req.binding_weight.unwrap_or(1.0);
        let enabled = if req.enabled.unwrap_or(true) { 1 } else { 0 };

        let id = if let Some(existing_id) = req.id.filter(|v| *v > 0) {
            let affected = sqlx::query(
                "UPDATE ont_knowledge_binding SET class_id = ?, target_type = ?, target_id = ?, \
                 binding_weight = ?, enabled = ?, updated_at = NOW() \
                 WHERE id = ? AND tenant_id = ?",
            )
            .bind(req.class_id)
            .bind(req.target_type.trim())
            .bind(req.target_id.trim())
            .bind(weight)
            .bind(enabled)
            .bind(existing_id)
            .bind(ctx.tenant_id)
            .execute(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("update knowledge binding failed: {}", e)))?
            .rows_affected();
            if affected == 0 {
                return Err(GatewayError::NotFound(format!("知识绑定不存在: {}", existing_id)));
            }
            existing_id
        } else {
            let res = sqlx::query(
                "INSERT INTO ont_knowledge_binding (tenant_id, class_id, target_type, target_id, \
                 binding_weight, drift_status, enabled, created_at, updated_at) \
                 VALUES (?, ?, ?, ?, ?, 'OK', ?, NOW(), NOW())",
            )
            .bind(ctx.tenant_id)
            .bind(req.class_id)
            .bind(req.target_type.trim())
            .bind(req.target_id.trim())
            .bind(weight)
            .bind(enabled)
            .execute(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("insert knowledge binding failed: {}", e)))?;
            res.last_insert_id() as i64
        };

        self.model_service
            .evict_class_by_id(ctx.tenant_id, req.class_id)
            .await;

        sqlx::query_as(
            "SELECT id, tenant_id, class_id, target_type, target_id, \
             CAST(binding_weight AS DOUBLE) AS binding_weight, drift_status, enabled, created_at, updated_at \
             FROM ont_knowledge_binding WHERE id = ?",
        )
        .bind(id)
        .fetch_one(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("fetch knowledge binding failed: {}", e)))
    }

    pub async fn delete_knowledge_binding(&self, ctx: &TenantCtx, id: i64) -> Result<(), GatewayError> {
        let existing: Option<(i64,)> = sqlx::query_as(
            "SELECT class_id FROM ont_knowledge_binding WHERE id = ? AND tenant_id = ?",
        )
        .bind(id)
        .bind(ctx.tenant_id)
        .fetch_optional(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("query knowledge binding failed: {}", e)))?;
        let Some((class_id,)) = existing else {
            return Err(GatewayError::NotFound(format!("知识绑定不存在: {}", id)));
        };
        sqlx::query("DELETE FROM ont_knowledge_binding WHERE id = ? AND tenant_id = ?")
            .bind(id)
            .bind(ctx.tenant_id)
            .execute(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("delete knowledge binding failed: {}", e)))?;
        self.model_service
            .evict_class_by_id(ctx.tenant_id, class_id)
            .await;
        Ok(())
    }

    // ======================== Actions ========================

    pub async fn list_actions(
        &self,
        ctx: &TenantCtx,
        class_id: Option<i64>,
    ) -> Result<Vec<OntAction>, GatewayError> {
        if let Some(cid) = class_id {
            self.model_service
                .list_actions_by_class(ctx.tenant_id, cid)
                .await
        } else {
            sqlx::query_as(
                "SELECT id, tenant_id, class_id, action_code, action_name, aliases_json, description, \
                 target_type, target_code, target_service, http_method, endpoint_path, param_mapping_json, \
                 required_perm_code, require_approval, risk_level, requires_confirmation, confusable_with, \
                 required_slots, drift_status, enabled, created_at, updated_at \
                 FROM ont_action \
                 WHERE tenant_id = ? OR tenant_id = 0 ORDER BY id ASC",
            )
            .bind(ctx.tenant_id)
            .fetch_all(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("list actions failed: {}", e)))
        }
    }

    /// 列出当前用户有权限执行的启用动作。
    pub async fn list_available_actions(
        &self,
        ctx: &TenantCtx,
        class_id: Option<i64>,
    ) -> Result<Vec<OntAction>, GatewayError> {
        let all = self.list_actions(ctx, class_id).await?;
        let perms = load_user_permissions(self.redis.as_ref(), ctx.user_id).await;
        Ok(all
            .into_iter()
            .filter(|a| {
                a.enabled.unwrap_or(1) == 1
                    && check_action_permission(
                        &perms,
                        &a.action_code,
                        a.required_perm_code.as_deref(),
                        a.require_approval.unwrap_or(0) == 1,
                    )
            })
            .collect())
    }

    pub async fn save_action(
        &self,
        ctx: &TenantCtx,
        req: SaveActionRequest,
    ) -> Result<OntAction, GatewayError> {
        let aliases_json = to_string_list_json(req.aliases.as_deref());
        let confusable_json = to_string_list_json(req.confusable_with.as_deref());
        let slots_json = to_string_list_json(req.required_slots.as_deref());
        let req_approval = if req.require_approval.unwrap_or(false) { 1 } else { 0 };
        let req_confirm = if req.requires_confirmation.unwrap_or(false) { 1 } else { 0 };
        let enabled = if req.enabled.unwrap_or(true) { 1 } else { 0 };
        let risk = req
            .risk_level
            .as_deref()
            .map(str::trim)
            .filter(|s| !s.is_empty())
            .unwrap_or("LOW")
            .to_ascii_uppercase();

        let id = if let Some(existing_id) = req.id.filter(|v| *v > 0) {
            let affected = sqlx::query(
                "UPDATE ont_action SET class_id = ?, action_code = ?, action_name = ?, aliases_json = ?, \
                 description = ?, target_type = ?, target_code = ?, target_service = ?, http_method = ?, \
                 endpoint_path = ?, param_mapping_json = ?, required_perm_code = ?, require_approval = ?, \
                 risk_level = ?, requires_confirmation = ?, confusable_with = ?, required_slots = ?, \
                 enabled = ?, updated_at = NOW() \
                 WHERE id = ? AND tenant_id = ?",
            )
            .bind(req.class_id)
            .bind(req.action_code.trim())
            .bind(req.action_name.trim())
            .bind(&aliases_json)
            .bind(&req.description)
            .bind(req.target_type.trim())
            .bind(req.target_code.trim())
            .bind(&req.target_service)
            .bind(&req.http_method)
            .bind(&req.endpoint_path)
            .bind(&req.param_mapping_json)
            .bind(&req.required_perm_code)
            .bind(req_approval)
            .bind(&risk)
            .bind(req_confirm)
            .bind(&confusable_json)
            .bind(&slots_json)
            .bind(enabled)
            .bind(existing_id)
            .bind(ctx.tenant_id)
            .execute(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("update ont_action failed: {}", e)))?
            .rows_affected();
            if affected == 0 {
                return Err(GatewayError::NotFound(format!("动作绑定不存在: {}", existing_id)));
            }
            existing_id
        } else {
            let res = sqlx::query(
                "INSERT INTO ont_action (tenant_id, class_id, action_code, action_name, aliases_json, \
                 description, target_type, target_code, target_service, http_method, endpoint_path, \
                 param_mapping_json, required_perm_code, require_approval, risk_level, \
                 requires_confirmation, confusable_with, required_slots, drift_status, enabled, \
                 created_at, updated_at) \
                 VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'OK', ?, NOW(), NOW())",
            )
            .bind(ctx.tenant_id)
            .bind(req.class_id)
            .bind(req.action_code.trim())
            .bind(req.action_name.trim())
            .bind(&aliases_json)
            .bind(&req.description)
            .bind(req.target_type.trim())
            .bind(req.target_code.trim())
            .bind(&req.target_service)
            .bind(&req.http_method)
            .bind(&req.endpoint_path)
            .bind(&req.param_mapping_json)
            .bind(&req.required_perm_code)
            .bind(req_approval)
            .bind(&risk)
            .bind(req_confirm)
            .bind(&confusable_json)
            .bind(&slots_json)
            .bind(enabled)
            .execute(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("insert ont_action failed: {}", e)))?;
            res.last_insert_id() as i64
        };

        self.model_service
            .evict_class_by_id(ctx.tenant_id, req.class_id)
            .await;

        sqlx::query_as(
            "SELECT id, tenant_id, class_id, action_code, action_name, aliases_json, description, \
             target_type, target_code, target_service, http_method, endpoint_path, param_mapping_json, \
             required_perm_code, require_approval, risk_level, requires_confirmation, confusable_with, \
             required_slots, drift_status, enabled, created_at, updated_at \
             FROM ont_action WHERE id = ?",
        )
        .bind(id)
        .fetch_one(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("fetch ont_action failed: {}", e)))
    }

    pub async fn delete_action(&self, ctx: &TenantCtx, id: i64) -> Result<(), GatewayError> {
        let existing: Option<(i64,)> = sqlx::query_as(
            "SELECT class_id FROM ont_action WHERE id = ? AND tenant_id = ?",
        )
        .bind(id)
        .bind(ctx.tenant_id)
        .fetch_optional(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("query ont_action failed: {}", e)))?;
        let Some((class_id,)) = existing else {
            return Err(GatewayError::NotFound(format!("动作绑定不存在: {}", id)));
        };
        sqlx::query("DELETE FROM ont_action WHERE id = ? AND tenant_id = ?")
            .bind(id)
            .bind(ctx.tenant_id)
            .execute(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("delete ont_action failed: {}", e)))?;
        self.model_service
            .evict_class_by_id(ctx.tenant_id, class_id)
            .await;
        self.cache.evict_tenant_all(ctx.tenant_id).await;
        Ok(())
    }

    // ======================== Entity Key Rule & Binding (2 routes) ========================

    /// 保存本体类在知识库侧的实体主键抽取规则（1:1 对齐 Java `OntEntityKeyRuleService.save`）。
    pub async fn save_entity_key_rule(
        &self,
        ctx: &TenantCtx,
        req: SaveEntityKeyRuleRequest,
    ) -> Result<OntEntityKeyRule, GatewayError> {
        let strategy = req.id_strategy.trim().to_ascii_uppercase();
        if !matches!(strategy.as_str(), "METADATA" | "ALIAS_RESOLVE" | "LLM_EXTRACT") {
            return Err(GatewayError::BadRequest(
                "idStrategy 仅支持 METADATA/ALIAS_RESOLVE/LLM_EXTRACT".to_string(),
            ));
        }
        let metadata_field = req
            .metadata_field
            .as_deref()
            .map(str::trim)
            .filter(|s| !s.is_empty())
            .map(str::to_string);
        if strategy == "METADATA" && metadata_field.is_none() {
            return Err(GatewayError::BadRequest(
                "METADATA 策略必须指定 metadataField".to_string(),
            ));
        }
        let sensitivity = req
            .sensitivity
            .as_deref()
            .map(str::trim)
            .filter(|s| !s.is_empty())
            .map(|s| s.to_ascii_uppercase())
            .unwrap_or_else(|| "LOW".to_string());
        if !matches!(sensitivity.as_str(), "LOW" | "MEDIUM" | "HIGH") {
            return Err(GatewayError::BadRequest(
                "sensitivity 仅支持 LOW/MEDIUM/HIGH".to_string(),
            ));
        }
        let enabled_flag: i8 = if req.enabled.unwrap_or(true) { 1 } else { 0 };

        let cls_exists: Option<i64> = sqlx::query_scalar(
            "SELECT id FROM ont_class WHERE id = ? AND (tenant_id = ? OR tenant_id = 0) AND deleted = 0 LIMIT 1",
        )
        .bind(req.class_id)
        .bind(ctx.tenant_id)
        .fetch_optional(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询本体类失败: {}", e)))?;
        if cls_exists.is_none() {
            return Err(GatewayError::NotFound("关联本体类不存在或无权访问".to_string()));
        }

        let existing: Option<OntEntityKeyRule> = sqlx::query_as(
            "SELECT id, tenant_id, class_id, id_strategy, metadata_field, sensitivity, enabled, created_at, updated_at              FROM ont_entity_key_rule WHERE tenant_id = ? AND class_id = ? AND deleted = 0 LIMIT 1",
        )
        .bind(ctx.tenant_id)
        .bind(req.class_id)
        .fetch_optional(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询实体主键规则失败: {}", e)))?;

        if let Some(ex) = existing {
            sqlx::query(
                "UPDATE ont_entity_key_rule                  SET id_strategy = ?, metadata_field = ?, sensitivity = ?, enabled = ?                  WHERE tenant_id = ? AND id = ? AND deleted = 0",
            )
            .bind(&strategy)
            .bind(&metadata_field)
            .bind(&sensitivity)
            .bind(enabled_flag)
            .bind(ctx.tenant_id)
            .bind(ex.id)
            .execute(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("更新实体主键规则失败: {}", e)))?;
        } else {
            let id = next_snowflake_id();
            sqlx::query(
                "INSERT INTO ont_entity_key_rule                  (id, tenant_id, class_id, id_strategy, metadata_field, sensitivity, enabled)                  VALUES (?, ?, ?, ?, ?, ?, ?)",
            )
            .bind(id)
            .bind(ctx.tenant_id)
            .bind(req.class_id)
            .bind(&strategy)
            .bind(&metadata_field)
            .bind(&sensitivity)
            .bind(enabled_flag)
            .execute(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("新增实体主键规则失败: {}", e)))?;
        }

        sqlx::query_as::<_, OntEntityKeyRule>(
            "SELECT id, tenant_id, class_id, id_strategy, metadata_field, sensitivity, enabled, created_at, updated_at              FROM ont_entity_key_rule WHERE tenant_id = ? AND class_id = ? AND deleted = 0 LIMIT 1",
        )
        .bind(ctx.tenant_id)
        .bind(req.class_id)
        .fetch_one(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("读取实体主键规则失败: {}", e)))
    }

    /// 按本体类编码返回实体主键抽取规则 + 启用中的数据绑定视图（1:1 对齐 Java `OntEntityKeyRuleService.getEntityBinding`）。
    pub async fn get_entity_binding(
        &self,
        ctx: &TenantCtx,
        class_code: &str,
    ) -> Result<EntityBindingVO, GatewayError> {
        let code = class_code.trim();
        let clazz: (i64, String) = sqlx::query_as(
            "SELECT id, code FROM ont_class              WHERE code = ? AND (tenant_id = ? OR tenant_id = 0) AND deleted = 0              ORDER BY tenant_id DESC LIMIT 1",
        )
        .bind(code)
        .bind(ctx.tenant_id)
        .fetch_optional(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询本体类失败: {}", e)))?
        .ok_or_else(|| GatewayError::NotFound(format!("本体类不存在: {}", code)))?;
        let (clazz_id, clazz_code) = clazz;

        let rule: Option<OntEntityKeyRule> = sqlx::query_as(
            "SELECT id, tenant_id, class_id, id_strategy, metadata_field, sensitivity, enabled, created_at, updated_at              FROM ont_entity_key_rule WHERE tenant_id = ? AND class_id = ? AND deleted = 0 LIMIT 1",
        )
        .bind(ctx.tenant_id)
        .bind(clazz_id)
        .fetch_optional(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询实体主键规则失败: {}", e)))?;

        let rule = match rule {
            Some(r) if r.enabled.unwrap_or(0) != 0 => r,
            _ => return Err(GatewayError::NotFound(format!("未配置实体绑定: {}", code))),
        };

        let bindings: Vec<OntDataBinding> = sqlx::query_as(
            "SELECT * FROM ont_data_binding              WHERE class_id = ? AND (tenant_id = ? OR tenant_id = 0) AND enabled = 1              ORDER BY tenant_id DESC, id ASC LIMIT 1",
        )
        .bind(clazz_id)
        .bind(ctx.tenant_id)
        .fetch_all(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询数据绑定失败: {}", e)))?;

        let binding = bindings
            .into_iter()
            .next()
            .ok_or_else(|| GatewayError::NotFound(format!("未配置数据绑定: {}", code)))?;

        Ok(EntityBindingVO {
            class_code: clazz_code,
            class_id: clazz_id,
            id_strategy: rule.id_strategy,
            metadata_field: rule.metadata_field,
            sensitivity: rule.sensitivity,
            dataset_or_table: binding.dataset_or_table,
            primary_key_field: binding.primary_key_field,
            display_field: binding.display_field,
            row_scope_field: binding.row_scope_field,
            mask_rule_codes: parse_string_list_json(binding.mask_rule_codes_json.as_deref()),
        })
    }

}
