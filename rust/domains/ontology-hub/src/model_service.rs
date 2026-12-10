//! 本体模型管理服务（等价于 Java `OntModelService`）。
//! 负责对象类（支持平台基线 `tenant_id=0 / is_platform_base=1` 合并与租户覆写）、属性、关系的 CRUD 与审批状态校验。

use crate::auth::TenantCtx;
use crate::cache::OntologyCacheService;
use crate::config::{render_message, OntologyDomainConfig};
use crate::models::{
    parse_string_list_json, to_string_list_json, ClassDetailVO, ClassNode, ClassTreeRequest,
    CreateClassRequest, CreatePropertyRequest, CreateRelationRequest, OntAction, OntClass,
    OntDataBinding, OntKnowledgeBinding, OntProperty, OntRelation, UpdateClassRequest,
    UpdatePropertyRequest,
};
use gateway_kernel::GatewayError;
use sqlx::MySqlPool;
use std::collections::{HashMap, HashSet};
use std::sync::Arc;

#[derive(Clone)]
pub struct OntModelService {
    db: MySqlPool,
    cfg: OntologyDomainConfig,
    cache: Arc<OntologyCacheService>,
}

impl OntModelService {
    pub fn new(
        db: MySqlPool,
        cfg: OntologyDomainConfig,
        cache: Arc<OntologyCacheService>,
    ) -> Self {
        Self { db, cfg, cache }
    }

    /// 合并租户对象类与平台基线对象类（同 `code` 下租户优先覆盖基线）。
    pub async fn list_merged_classes(
        &self,
        tenant_id: i64,
        include_platform_base: bool,
    ) -> Result<Vec<OntClass>, GatewayError> {
        let rows: Vec<OntClass> = if include_platform_base {
            sqlx::query_as(
                "SELECT id, tenant_id, parent_id, code, name, version, approval_status, \
                 aliases_json, is_platform_base, deleted, created_by, updated_by, created_at, updated_at \
                 FROM ont_class \
                 WHERE deleted = 0 AND (tenant_id = ? OR tenant_id = 0 OR is_platform_base = 1) \
                 ORDER BY id ASC",
            )
            .bind(tenant_id)
            .fetch_all(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("query ont_class failed: {}", e)))?
        } else {
            sqlx::query_as(
                "SELECT id, tenant_id, parent_id, code, name, version, approval_status, \
                 aliases_json, is_platform_base, deleted, created_by, updated_by, created_at, updated_at \
                 FROM ont_class \
                 WHERE deleted = 0 AND tenant_id = ? \
                 ORDER BY id ASC",
            )
            .bind(tenant_id)
            .fetch_all(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("query ont_class failed: {}", e)))?
        };

        let mut by_code: HashMap<String, OntClass> = HashMap::new();
        for row in rows {
            let key = row.code.clone();
            match by_code.get(&key) {
                None => {
                    by_code.insert(key, row);
                }
                Some(existing) => {
                    // 租户自定义类优先覆盖平台基线
                    if row.tenant_id == tenant_id && existing.tenant_id != tenant_id {
                        by_code.insert(key, row);
                    }
                }
            }
        }
        let mut merged: Vec<OntClass> = by_code.into_values().collect();
        merged.sort_by_key(|c| c.id);
        Ok(merged)
    }

    /// 将 `codeOrId` 解析为对象类（同时兼容数字 `classId` 与字符串 `code`）。
    pub async fn resolve_class(
        &self,
        tenant_id: i64,
        code_or_id: &str,
    ) -> Result<OntClass, GatewayError> {
        let trimmed = code_or_id.trim();
        if trimmed.is_empty() {
            return Err(GatewayError::BadRequest("对象类编码不能为空".to_string()));
        }
        let classes = self.list_merged_classes(tenant_id, true).await?;
        if let Some(found) = classes.iter().find(|c| c.code == trimmed) {
            return Ok(found.clone());
        }
        if let Ok(cid) = trimmed.parse::<i64>() {
            if let Some(found) = classes.iter().find(|c| c.id == cid) {
                return Ok(found.clone());
            }
        }
        Err(GatewayError::NotFound(format!(
            "对象类不存在: {}",
            trimmed
        )))
    }

    /// 校验对象类是否通过运行态审批门禁（未通过返回 403；门禁配置错误返回 500）。
    pub fn ensure_class_approved(&self, ont_class: &OntClass) -> Result<(), GatewayError> {
        match self
            .cfg
            .approval_gate
            .is_status_allowed(ont_class.approval_status.as_deref())
        {
            Ok(true) => Ok(()),
            Ok(false) => {
                let status = ont_class
                    .approval_status
                    .as_deref()
                    .unwrap_or("UNKNOWN");
                let allowed = self.cfg.approval_gate.allowed_statuses.join(",");
                let msg = render_message(
                    &self.cfg.messages.unapproved_class,
                    &[
                        ("code", &ont_class.code),
                        ("status", status),
                        ("allowed", &allowed),
                    ],
                );
                Err(GatewayError::Forbidden(msg))
            }
            Err(_) => Err(GatewayError::Internal(
                self.cfg.messages.approval_gate_misconfigured.clone(),
            )),
        }
    }

    pub async fn class_tree(
        &self,
        ctx: &TenantCtx,
        req: ClassTreeRequest,
    ) -> Result<Vec<ClassNode>, GatewayError> {
        let include_base = req.include_platform_base.unwrap_or(true);
        let mut classes = self.list_merged_classes(ctx.tenant_id, include_base).await?;
        if let Some(kw) = req.keyword.as_deref().map(str::trim).filter(|s| !s.is_empty()) {
            let lower = kw.to_ascii_lowercase();
            classes.retain(|c| {
                c.code.to_ascii_lowercase().contains(&lower)
                    || c.name.to_ascii_lowercase().contains(&lower)
                    || c.aliases_json
                        .as_deref()
                        .unwrap_or("")
                        .to_ascii_lowercase()
                        .contains(&lower)
            });
        }
        Ok(build_class_tree(&classes))
    }

    pub async fn class_detail(
        &self,
        ctx: &TenantCtx,
        class_id: i64,
    ) -> Result<ClassDetailVO, GatewayError> {
        let ont_class: OntClass = sqlx::query_as(
            "SELECT id, tenant_id, parent_id, code, name, version, approval_status, \
             aliases_json, is_platform_base, deleted, created_by, updated_by, created_at, updated_at \
             FROM ont_class \
             WHERE id = ? AND deleted = 0 AND (tenant_id = ? OR tenant_id = 0 OR is_platform_base = 1)",
        )
        .bind(class_id)
        .bind(ctx.tenant_id)
        .fetch_optional(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("query class detail failed: {}", e)))?
        .ok_or_else(|| GatewayError::NotFound(format!("对象类不存在: {}", class_id)))?;

        let (props, rels, data_bindings, kb_bindings, actions) = tokio::try_join!(
            self.list_properties_by_class(ctx.tenant_id, class_id),
            self.list_relations_for_class(ctx.tenant_id, class_id),
            self.list_data_bindings_by_class(ctx.tenant_id, class_id),
            self.list_knowledge_bindings_by_class(ctx.tenant_id, class_id),
            self.list_actions_by_class(ctx.tenant_id, class_id),
        )?;

        Ok(ClassDetailVO {
            ont_class,
            properties: props,
            relations: rels,
            data_bindings,
            knowledge_bindings: kb_bindings,
            actions,
        })
    }

    pub async fn create_class(
        &self,
        ctx: &TenantCtx,
        req: CreateClassRequest,
    ) -> Result<OntClass, GatewayError> {
        let code = req.code.trim();
        let name = req.name.trim();
        if code.is_empty() || name.is_empty() {
            return Err(GatewayError::BadRequest("对象类编码与名称不能为空".to_string()));
        }

        let exists: Option<(i64,)> = sqlx::query_as(
            "SELECT id FROM ont_class WHERE tenant_id = ? AND code = ? AND deleted = 0 LIMIT 1",
        )
        .bind(ctx.tenant_id)
        .bind(code)
        .fetch_optional(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("check class code failed: {}", e)))?;
        if exists.is_some() {
            return Err(GatewayError::Conflict(format!("对象类编码已存在: {}", code)));
        }

        let approval_status = self.validate_or_default_approval_status(req.approval_status.as_deref())?;
        let version: i32 = req
            .version
            .as_deref()
            .map(str::trim)
            .and_then(|s| s.parse::<i32>().ok())
            .unwrap_or(1);
        let aliases_json = to_string_list_json(req.aliases.as_deref());
        let is_base = if req.is_platform_base.unwrap_or(false) { 1 } else { 0 };

        let new_id = admin_infra::next_snowflake_id();
        let _res = sqlx::query(
            "INSERT INTO ont_class (id, tenant_id, parent_id, code, name, version, approval_status, \
             aliases_json, is_platform_base, deleted, created_by, updated_by, created_at, updated_at) \
             VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 0, ?, ?, NOW(), NOW())",
        )
        .bind(new_id)
        .bind(ctx.tenant_id)
        .bind(req.parent_id.unwrap_or(0))
        .bind(code)
        .bind(name)
        .bind(version)
        .bind(&approval_status)
        .bind(&aliases_json)
        .bind(is_base)
        .bind(ctx.user_id)
        .bind(ctx.user_id)
        .execute(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("insert ont_class failed: {}", e)))?;

        self.cache.evict_class(ctx.tenant_id, code).await;

        self.fetch_class_by_id(new_id).await
    }

    pub async fn update_class(
        &self,
        ctx: &TenantCtx,
        req: UpdateClassRequest,
    ) -> Result<OntClass, GatewayError> {
        let existing: OntClass = sqlx::query_as(
            "SELECT id, tenant_id, parent_id, code, name, version, approval_status, \
             aliases_json, is_platform_base, deleted, created_by, updated_by, created_at, updated_at \
             FROM ont_class WHERE id = ? AND tenant_id = ? AND deleted = 0",
        )
        .bind(req.id)
        .bind(ctx.tenant_id)
        .fetch_optional(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("query ont_class failed: {}", e)))?
        .ok_or_else(|| GatewayError::NotFound(format!("对象类不存在或无权修改: {}", req.id)))?;

        let next_name = req
            .name
            .as_deref()
            .map(str::trim)
            .filter(|s| !s.is_empty())
            .unwrap_or(&existing.name)
            .to_string();
        let next_version: i32 = req
            .version
            .as_deref()
            .map(str::trim)
            .and_then(|s| s.parse::<i32>().ok())
            .or(existing.version)
            .unwrap_or(1);
        let next_parent = req.parent_id.or(existing.parent_id);
        let next_aliases = match req.aliases.as_deref() {
            Some(a) => to_string_list_json(Some(a)),
            None => existing.aliases_json.clone(),
        };
        let next_approval = match req.approval_status.as_deref() {
            Some(st) => Some(self.validate_or_default_approval_status(Some(st))?),
            None => existing.approval_status.clone(),
        };

        sqlx::query(
            "UPDATE ont_class SET parent_id = ?, name = ?, version = ?, approval_status = ?, \
             aliases_json = ?, updated_by = ?, updated_at = NOW() \
             WHERE id = ? AND tenant_id = ? AND deleted = 0",
        )
        .bind(next_parent)
        .bind(&next_name)
        .bind(next_version)
        .bind(&next_approval)
        .bind(&next_aliases)
        .bind(ctx.user_id)
        .bind(req.id)
        .bind(ctx.tenant_id)
        .execute(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("update ont_class failed: {}", e)))?;

        self.cache.evict_class(ctx.tenant_id, &existing.code).await;
        self.fetch_class_by_id(req.id).await
    }

    pub async fn delete_class(&self, ctx: &TenantCtx, id: i64) -> Result<(), GatewayError> {
        let existing: Option<(String,)> = sqlx::query_as(
            "SELECT code FROM ont_class WHERE id = ? AND tenant_id = ? AND deleted = 0",
        )
        .bind(id)
        .bind(ctx.tenant_id)
        .fetch_optional(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("query ont_class failed: {}", e)))?;
        let Some((code,)) = existing else {
            return Err(GatewayError::NotFound(format!("对象类不存在: {}", id)));
        };

        sqlx::query(
            "UPDATE ont_class SET deleted = 1, updated_by = ?, updated_at = NOW() \
             WHERE id = ? AND tenant_id = ?",
        )
        .bind(ctx.user_id)
        .bind(id)
        .bind(ctx.tenant_id)
        .execute(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("delete ont_class failed: {}", e)))?;

        self.cache.evict_class(ctx.tenant_id, &code).await;
        Ok(())
    }

    // ======================== Property CRUD ========================

    pub async fn list_properties_by_class(
        &self,
        tenant_id: i64,
        class_id: i64,
    ) -> Result<Vec<OntProperty>, GatewayError> {
        sqlx::query_as(
            "SELECT id, tenant_id, class_id, code, name, data_type, is_required, aliases_json, \
             property_kind, metric_formula, deleted, created_by, updated_by, created_at, updated_at \
             FROM ont_property \
             WHERE deleted = 0 AND class_id = ? AND (tenant_id = ? OR tenant_id = 0) \
             ORDER BY id ASC",
        )
        .bind(class_id)
        .bind(tenant_id)
        .fetch_all(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("query ont_property failed: {}", e)))
    }

    pub async fn create_property(
        &self,
        ctx: &TenantCtx,
        req: CreatePropertyRequest,
    ) -> Result<OntProperty, GatewayError> {
        let code = req.code.trim();
        let name = req.name.trim();
        let data_type = req.data_type.trim();
        if code.is_empty() || name.is_empty() || data_type.is_empty() {
            return Err(GatewayError::BadRequest("属性编码、名称与数据类型不能为空".to_string()));
        }
        let aliases_json = to_string_list_json(req.aliases.as_deref());
        let is_req = if req.is_required.unwrap_or(false) { 1 } else { 0 };
        let prop_kind = req
            .property_kind
            .as_deref()
            .map(str::trim)
            .filter(|s| !s.is_empty())
            .unwrap_or("ATTRIBUTE")
            .to_ascii_uppercase();

        let new_id = admin_infra::next_snowflake_id();
        let _res = sqlx::query(
            "INSERT INTO ont_property (id, tenant_id, class_id, code, name, data_type, is_required, \
             aliases_json, property_kind, metric_formula, deleted, created_by, updated_by, created_at, updated_at) \
             VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 0, ?, ?, NOW(), NOW())",
        )
        .bind(new_id)
        .bind(ctx.tenant_id)
        .bind(req.class_id)
        .bind(code)
        .bind(name)
        .bind(data_type)
        .bind(is_req)
        .bind(&aliases_json)
        .bind(&prop_kind)
        .bind(&req.metric_formula)
        .bind(ctx.user_id)
        .bind(ctx.user_id)
        .execute(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("insert ont_property failed: {}", e)))?;

        self.evict_class_by_id(ctx.tenant_id, req.class_id).await;
        sqlx::query_as(
            "SELECT id, tenant_id, class_id, code, name, data_type, is_required, aliases_json, \
             property_kind, metric_formula, deleted, created_by, updated_by, created_at, updated_at \
             FROM ont_property WHERE id = ?",
        )
        .bind(new_id)
        .fetch_one(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("fetch ont_property failed: {}", e)))
    }

    pub async fn update_property(
        &self,
        ctx: &TenantCtx,
        req: UpdatePropertyRequest,
    ) -> Result<OntProperty, GatewayError> {
        let existing: OntProperty = sqlx::query_as(
            "SELECT id, tenant_id, class_id, code, name, data_type, is_required, aliases_json, \
             property_kind, metric_formula, deleted, created_by, updated_by, created_at, updated_at \
             FROM ont_property WHERE id = ? AND tenant_id = ? AND deleted = 0",
        )
        .bind(req.id)
        .bind(ctx.tenant_id)
        .fetch_optional(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("query ont_property failed: {}", e)))?
        .ok_or_else(|| GatewayError::NotFound(format!("属性不存在: {}", req.id)))?;

        let next_name = req
            .name
            .as_deref()
            .map(str::trim)
            .filter(|s| !s.is_empty())
            .unwrap_or(&existing.name)
            .to_string();
        let next_dt = req
            .data_type
            .as_deref()
            .map(str::trim)
            .filter(|s| !s.is_empty())
            .unwrap_or(&existing.data_type)
            .to_string();
        let next_req = req
            .is_required
            .map(|b| if b { 1 } else { 0 })
            .or(existing.is_required);
        let next_aliases = match req.aliases.as_deref() {
            Some(a) => to_string_list_json(Some(a)),
            None => existing.aliases_json.clone(),
        };
        let next_kind = req
            .property_kind
            .as_deref()
            .map(str::trim)
            .filter(|s| !s.is_empty())
            .map(|s| s.to_ascii_uppercase())
            .or(existing.property_kind.clone());
        let next_formula = req.metric_formula.or(existing.metric_formula.clone());

        sqlx::query(
            "UPDATE ont_property SET name = ?, data_type = ?, is_required = ?, aliases_json = ?, \
             property_kind = ?, metric_formula = ?, updated_by = ?, updated_at = NOW() \
             WHERE id = ? AND tenant_id = ? AND deleted = 0",
        )
        .bind(&next_name)
        .bind(&next_dt)
        .bind(next_req)
        .bind(&next_aliases)
        .bind(&next_kind)
        .bind(&next_formula)
        .bind(ctx.user_id)
        .bind(req.id)
        .bind(ctx.tenant_id)
        .execute(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("update ont_property failed: {}", e)))?;

        self.evict_class_by_id(ctx.tenant_id, existing.class_id).await;
        sqlx::query_as(
            "SELECT id, tenant_id, class_id, code, name, data_type, is_required, aliases_json, \
             property_kind, metric_formula, deleted, created_by, updated_by, created_at, updated_at \
             FROM ont_property WHERE id = ?",
        )
        .bind(req.id)
        .fetch_one(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("fetch ont_property failed: {}", e)))
    }

    pub async fn delete_property(&self, ctx: &TenantCtx, id: i64) -> Result<(), GatewayError> {
        let existing: Option<(i64,)> = sqlx::query_as(
            "SELECT class_id FROM ont_property WHERE id = ? AND tenant_id = ? AND deleted = 0",
        )
        .bind(id)
        .bind(ctx.tenant_id)
        .fetch_optional(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("query ont_property failed: {}", e)))?;
        let Some((class_id,)) = existing else {
            return Err(GatewayError::NotFound(format!("属性不存在: {}", id)));
        };

        sqlx::query(
            "UPDATE ont_property SET deleted = 1, updated_by = ?, updated_at = NOW() \
             WHERE id = ? AND tenant_id = ?",
        )
        .bind(ctx.user_id)
        .bind(id)
        .bind(ctx.tenant_id)
        .execute(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("delete ont_property failed: {}", e)))?;

        self.evict_class_by_id(ctx.tenant_id, class_id).await;
        Ok(())
    }

    // ======================== Relation CRUD ========================

    pub async fn list_relations_for_class(
        &self,
        tenant_id: i64,
        class_id: i64,
    ) -> Result<Vec<OntRelation>, GatewayError> {
        sqlx::query_as(
            "SELECT id, tenant_id, source_class_id, target_class_id, code, name, aliases_json, \
             deleted, created_by, updated_by, created_at, updated_at \
             FROM ont_relation \
             WHERE deleted = 0 AND (tenant_id = ? OR tenant_id = 0) \
               AND (source_class_id = ? OR target_class_id = ?) \
             ORDER BY id ASC",
        )
        .bind(tenant_id)
        .bind(class_id)
        .bind(class_id)
        .fetch_all(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("query ont_relation failed: {}", e)))
    }

    pub async fn list_all_relations(&self, tenant_id: i64) -> Result<Vec<OntRelation>, GatewayError> {
        sqlx::query_as(
            "SELECT id, tenant_id, source_class_id, target_class_id, code, name, aliases_json, \
             deleted, created_by, updated_by, created_at, updated_at \
             FROM ont_relation \
             WHERE deleted = 0 AND (tenant_id = ? OR tenant_id = 0) \
             ORDER BY id ASC",
        )
        .bind(tenant_id)
        .fetch_all(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("query all ont_relation failed: {}", e)))
    }

    pub async fn create_relation(
        &self,
        ctx: &TenantCtx,
        req: CreateRelationRequest,
    ) -> Result<OntRelation, GatewayError> {
        let code = req.code.trim();
        let name = req.name.trim();
        if code.is_empty() || name.is_empty() {
            return Err(GatewayError::BadRequest("关系编码与名称不能为空".to_string()));
        }
        let aliases_json = to_string_list_json(req.aliases.as_deref());
        let new_id = admin_infra::next_snowflake_id();
        let _res = sqlx::query(
            "INSERT INTO ont_relation (id, tenant_id, source_class_id, target_class_id, code, name, \
             aliases_json, deleted, created_by, updated_by, created_at, updated_at) \
             VALUES (?, ?, ?, ?, ?, ?, ?, 0, ?, ?, NOW(), NOW())",
        )
        .bind(new_id)
        .bind(ctx.tenant_id)
        .bind(req.source_class_id)
        .bind(req.target_class_id)
        .bind(code)
        .bind(name)
        .bind(&aliases_json)
        .bind(ctx.user_id)
        .bind(ctx.user_id)
        .execute(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("insert ont_relation failed: {}", e)))?;

        self.cache.evict_tenant_all(ctx.tenant_id).await;
        sqlx::query_as(
            "SELECT id, tenant_id, source_class_id, target_class_id, code, name, aliases_json, \
             deleted, created_by, updated_by, created_at, updated_at \
             FROM ont_relation WHERE id = ?",
        )
        .bind(new_id)
        .fetch_one(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("fetch ont_relation failed: {}", e)))
    }

    pub async fn delete_relation(&self, ctx: &TenantCtx, id: i64) -> Result<(), GatewayError> {
        let affected = sqlx::query(
            "UPDATE ont_relation SET deleted = 1, updated_by = ?, updated_at = NOW() \
             WHERE id = ? AND tenant_id = ? AND deleted = 0",
        )
        .bind(ctx.user_id)
        .bind(id)
        .bind(ctx.tenant_id)
        .execute(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("delete ont_relation failed: {}", e)))?
        .rows_affected();

        if affected == 0 {
            return Err(GatewayError::NotFound(format!("关系不存在: {}", id)));
        }
        self.cache.evict_tenant_all(ctx.tenant_id).await;
        Ok(())
    }

    // ======================== Internal helpers ========================

    pub async fn list_data_bindings_by_class(
        &self,
        tenant_id: i64,
        class_id: i64,
    ) -> Result<Vec<OntDataBinding>, GatewayError> {
        sqlx::query_as(
            "SELECT id, tenant_id, class_id, source_service, dataset_or_table, primary_key_field, \
             display_field, field_mapping_json, row_scope_field, mask_rule_codes_json, drift_status, \
             enabled, created_at, updated_at \
             FROM ont_data_binding \
             WHERE class_id = ? AND (tenant_id = ? OR tenant_id = 0) \
             ORDER BY id ASC",
        )
        .bind(class_id)
        .bind(tenant_id)
        .fetch_all(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("query ont_data_binding failed: {}", e)))
    }

    pub async fn list_knowledge_bindings_by_class(
        &self,
        tenant_id: i64,
        class_id: i64,
    ) -> Result<Vec<OntKnowledgeBinding>, GatewayError> {
        sqlx::query_as(
            "SELECT id, tenant_id, class_id, target_type, target_id, \
             CAST(binding_weight AS DOUBLE) AS binding_weight, drift_status, enabled, created_at, updated_at \
             FROM ont_knowledge_binding \
             WHERE class_id = ? AND (tenant_id = ? OR tenant_id = 0) \
             ORDER BY id ASC",
        )
        .bind(class_id)
        .bind(tenant_id)
        .fetch_all(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("query ont_knowledge_binding failed: {}", e)))
    }

    pub async fn list_actions_by_class(
        &self,
        tenant_id: i64,
        class_id: i64,
    ) -> Result<Vec<OntAction>, GatewayError> {
        sqlx::query_as(
            "SELECT id, tenant_id, class_id, action_code, action_name, aliases_json, description, \
             target_type, target_code, target_service, http_method, endpoint_path, param_mapping_json, \
             required_perm_code, require_approval, risk_level, requires_confirmation, confusable_with, \
             required_slots, drift_status, enabled, created_at, updated_at \
             FROM ont_action \
             WHERE class_id = ? AND (tenant_id = ? OR tenant_id = 0) \
             ORDER BY id ASC",
        )
        .bind(class_id)
        .bind(tenant_id)
        .fetch_all(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("query ont_action failed: {}", e)))
    }

    async fn fetch_class_by_id(&self, id: i64) -> Result<OntClass, GatewayError> {
        sqlx::query_as(
            "SELECT id, tenant_id, parent_id, code, name, version, approval_status, \
             aliases_json, is_platform_base, deleted, created_by, updated_by, created_at, updated_at \
             FROM ont_class WHERE id = ?",
        )
        .bind(id)
        .fetch_one(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("fetch ont_class failed: {}", e)))
    }

    pub async fn evict_class_by_id(&self, tenant_id: i64, class_id: i64) {
        if let Ok(Some((code,))) = sqlx::query_as::<_, (String,)>(
            "SELECT code FROM ont_class WHERE id = ? LIMIT 1",
        )
        .bind(class_id)
        .fetch_optional(&self.db)
        .await
        {
            self.cache.evict_class(tenant_id, &code).await;
        }
    }

    fn validate_or_default_approval_status(
        &self,
        raw: Option<&str>,
    ) -> Result<String, GatewayError> {
        let Some(s) = raw.map(str::trim).filter(|s| !s.is_empty()) else {
            return Ok(self.cfg.approval_gate.effective_initial_status());
        };
        let upper = s.to_ascii_uppercase();
        let valid = self.cfg.approval_gate.normalized_valid_statuses();
        if !valid.contains(&upper) {
            let valid_str: Vec<String> = valid.into_iter().collect();
            let msg = render_message(
                &self.cfg.messages.invalid_approval_status,
                &[("status", &upper), ("valid", &valid_str.join(","))],
            );
            return Err(GatewayError::BadRequest(msg));
        }
        Ok(upper)
    }
}

/// 将扁平对象类列表组装为树结构（自动防止孤儿父节点或自环）。
pub fn build_class_tree(classes: &[OntClass]) -> Vec<ClassNode> {
    let id_set: HashSet<i64> = classes.iter().map(|c| c.id).collect();
    let mut children_map: HashMap<Option<i64>, Vec<&OntClass>> = HashMap::new();
    for c in classes {
        let parent = c
            .parent_id
            .filter(|pid| *pid > 0 && *pid != c.id && id_set.contains(pid));
        children_map.entry(parent).or_default().push(c);
    }

    fn build_subtree(
        parent_id: Option<i64>,
        children_map: &HashMap<Option<i64>, Vec<&OntClass>>,
        visited: &mut HashSet<i64>,
    ) -> Vec<ClassNode> {
        let Some(list) = children_map.get(&parent_id) else {
            return Vec::new();
        };
        let mut nodes = Vec::with_capacity(list.len());
        for c in list {
            if !visited.insert(c.id) {
                continue;
            }
            let children = build_subtree(Some(c.id), children_map, visited);
            nodes.push(ClassNode {
                id: c.id,
                parent_id: c.parent_id,
                code: c.code.clone(),
                name: c.name.clone(),
                version: c.version.map(|v| v.to_string()),
                approval_status: c.approval_status.clone(),
                aliases: parse_string_list_json(c.aliases_json.as_deref()),
                is_platform_base: c.is_platform_base.unwrap_or(0) == 1 || c.tenant_id == 0,
                children,
            });
        }
        nodes
    }

    let mut visited = HashSet::new();
    build_subtree(None, &children_map, &mut visited)
}
