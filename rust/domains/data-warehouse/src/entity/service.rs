//! `EntityService`：实体类型、标准实体、别名与候选审批、字段绑定、合并/拆分、
//! 异步字段扫描、规则+AI 候选发现、三层关系图与变更审计。

use crate::config::DataWarehouseDomainConfig;
use crate::dataset_service::DatasetService;
use crate::entity::model::{
    DwEntity, DwEntityAlias, DwEntityChangeLog, DwEntityFieldBinding, DwEntityOccurrence,
    DwEntityType, EntityAliasConfirmReq, EntityAliasListReq, EntityAliasReassignReq,
    EntityAliasRejectReq, EntityAliasSaveReq, EntityAliasVO, EntityBindingListReq,
    EntityBindingSaveReq, EntityBindingVO, EntityChangelogReq, EntityDetailVO, EntityGraphEdge,
    EntityGraphNode, EntityGraphReq, EntityGraphResponse, EntityListItemVO, EntityListReq,
    EntityMergeReq, EntityOccurrenceVO, EntityResolveCandidate, EntityResolveReq, EntitySaveReq,
    EntityScanReq, EntityScanTaskStatus, EntitySplitReq, EntitySuggestReq, EntitySuggestResult,
    EntityTypeListReq, EntityTypeSaveReq,
};
use crate::entity::resolver::{
    bigram_jaccard, normalize_entity_text, parse_normalize_rule, EntityResolver,
};
use crate::provider::DatasourceProvider;
use crate::sql_guard::BiSqlValidator;
use admin_infra::{build_http_client, next_snowflake_id, InternalAuthConfig, PageResult};
use gateway_kernel::{
    sql_like_contains, GatewayError, PageBounds, HEADER_GATEWAY_VERIFIED, HEADER_INTERNAL_TOKEN,
};
use moka::future::Cache;
use serde_json::{json, Value};
use sqlx::{MySql, MySqlPool, QueryBuilder};
use std::collections::{HashMap, HashSet};
use std::sync::Arc;
use std::time::Duration;
use tracing::warn;
use uuid::Uuid;

#[derive(Clone)]
pub struct EntityService {
    db: MySqlPool,
    dataset: Arc<DatasetService>,
    provider: Arc<DatasourceProvider>,
    resolver: Arc<EntityResolver>,
    cfg: Arc<DataWarehouseDomainConfig>,
    internal_auth: Arc<InternalAuthConfig>,
    http: reqwest::Client,
    scan_tasks: Cache<String, EntityScanTaskStatus>,
}

impl EntityService {
    pub fn new(
        db: MySqlPool,
        dataset: Arc<DatasetService>,
        provider: Arc<DatasourceProvider>,
        resolver: Arc<EntityResolver>,
        cfg: Arc<DataWarehouseDomainConfig>,
        internal_auth: Arc<InternalAuthConfig>,
    ) -> Self {
        let http = build_http_client(cfg.api_timeout_seconds.max(30));
        let scan_tasks = Cache::builder()
            .max_capacity(512)
            .time_to_live(Duration::from_secs(3600))
            .build();
        Self {
            db,
            dataset,
            provider,
            resolver,
            cfg,
            internal_auth,
            http,
            scan_tasks,
        }
    }

    // ======================== 1. Entity Type (4) ========================

    pub async fn list_types(&self, req: EntityTypeListReq) -> Result<Vec<DwEntityType>, GatewayError> {
        let mut qb: QueryBuilder<MySql> = QueryBuilder::new(
            "SELECT id, code, name, ont_class_id, normalize_rule, description, create_by, create_time, update_time, deleted \
             FROM dw_entity_type WHERE deleted = 0",
        );
        if let Some(like) = sql_like_contains(req.keyword.as_deref()) {
            qb.push(" AND (code LIKE ")
                .push_bind(like.clone())
                .push(" ESCAPE '\\\\' OR name LIKE ")
                .push_bind(like)
                .push(" ESCAPE '\\\\')");
        }
        qb.push(" ORDER BY create_time ASC, id ASC");
        qb.build_query_as()
            .fetch_all(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("查询实体类型失败: {}", e)))
    }

    pub async fn get_type(&self, id: i64) -> Result<DwEntityType, GatewayError> {
        sqlx::query_as::<_, DwEntityType>(
            "SELECT id, code, name, ont_class_id, normalize_rule, description, create_by, create_time, update_time, deleted \
             FROM dw_entity_type WHERE id = ? AND deleted = 0 LIMIT 1",
        )
        .bind(id)
        .fetch_optional(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询实体类型失败: {}", e)))?
        .ok_or_else(|| GatewayError::NotFound(format!("实体类型不存在: {}", id)))
    }

    pub async fn save_type(
        &self,
        req: EntityTypeSaveReq,
        operator: Option<&str>,
    ) -> Result<DwEntityType, GatewayError> {
        let code = req.code.trim();
        let name = req.name.trim();
        if code.is_empty() || name.is_empty() {
            return Err(GatewayError::BadRequest("实体类型编码与名称不能为空".to_string()));
        }
        let rule_str = req.normalize_rule.as_ref().map(value_to_json_str);
        let id = next_snowflake_id();
        sqlx::query(
            "INSERT INTO dw_entity_type (id, code, name, ont_class_id, normalize_rule, description, create_by, deleted) \
             VALUES (?, ?, ?, ?, ?, ?, ?, 0)",
        )
        .bind(id)
        .bind(code)
        .bind(name)
        .bind(req.ont_class_id)
        .bind(rule_str.as_deref())
        .bind(req.description.as_deref())
        .bind(operator)
        .execute(&self.db)
        .await
        .map_err(|e| map_dup_or_internal(e, &format!("实体类型编码已存在: {}", code)))?;

        let created = self.get_type(id).await?;
        self.record_changelog("CREATE", "ENTITY_TYPE", id, None::<&()>, Some(&created), operator)
            .await;
        Ok(created)
    }

    pub async fn update_type(
        &self,
        req: EntityTypeSaveReq,
        operator: Option<&str>,
    ) -> Result<DwEntityType, GatewayError> {
        let id = req
            .id
            .ok_or_else(|| GatewayError::BadRequest("更新实体类型必须提供 id".to_string()))?;
        let before = self.get_type(id).await?;
        let code = req.code.trim();
        let name = req.name.trim();
        if code.is_empty() || name.is_empty() {
            return Err(GatewayError::BadRequest("实体类型编码与名称不能为空".to_string()));
        }
        let rule_str = req.normalize_rule.as_ref().map(value_to_json_str);
        sqlx::query(
            "UPDATE dw_entity_type \
             SET code = ?, name = ?, ont_class_id = ?, normalize_rule = COALESCE(?, normalize_rule), \
                 description = ?, update_time = NOW() \
             WHERE id = ? AND deleted = 0",
        )
        .bind(code)
        .bind(name)
        .bind(req.ont_class_id)
        .bind(rule_str.as_deref())
        .bind(req.description.as_deref())
        .bind(id)
        .execute(&self.db)
        .await
        .map_err(|e| map_dup_or_internal(e, &format!("实体类型编码已存在: {}", code)))?;

        let after = self.get_type(id).await?;
        self.resolver.invalidate_all();
        self.record_changelog(
            "UPDATE",
            "ENTITY_TYPE",
            id,
            Some(&before),
            Some(&after),
            operator,
        )
        .await;
        Ok(after)
    }

    pub async fn delete_type(&self, id: i64, operator: Option<&str>) -> Result<(), GatewayError> {
        let before = self.get_type(id).await?;
        let entity_cnt: i64 = sqlx::query_scalar(
            "SELECT COUNT(*) FROM dw_entity WHERE type_id = ? AND deleted = 0",
        )
        .bind(id)
        .fetch_one(&self.db)
        .await
        .unwrap_or(0);
        if entity_cnt > 0 {
            return Err(GatewayError::BadRequest(format!(
                "该实体类型下仍有 {} 个实体，无法删除",
                entity_cnt
            )));
        }
        sqlx::query("UPDATE dw_entity_type SET deleted = 1, update_time = NOW() WHERE id = ?")
            .bind(id)
            .execute(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("删除实体类型失败: {}", e)))?;
        self.resolver.invalidate_all();
        self.record_changelog("DELETE", "ENTITY_TYPE", id, Some(&before), None::<&()>, operator)
            .await;
        Ok(())
    }

    // ======================== 2. Standard Entity (7) ========================

    pub async fn list_entities(
        &self,
        req: EntityListReq,
    ) -> Result<PageResult<EntityListItemVO>, GatewayError> {
        let bounds = PageBounds::new(req.page_num, req.page_size, 50, 200);
        let mut count_qb: QueryBuilder<MySql> =
            QueryBuilder::new("SELECT COUNT(*) FROM dw_entity WHERE deleted = 0");
        if let Some(tid) = req.type_id {
            count_qb.push(" AND type_id = ").push_bind(tid);
        }
        if let Some(st) = req.status.as_deref() {
            count_qb.push(" AND status = ").push_bind(st.to_uppercase());
        }
        if let Some(like) = sql_like_contains(req.keyword.as_deref()) {
            count_qb
                .push(" AND (canonical_name LIKE ")
                .push_bind(like.clone())
                .push(" ESCAPE '\\\\' OR code LIKE ")
                .push_bind(like.clone())
                .push(" ESCAPE '\\\\' OR id IN (SELECT entity_id FROM dw_entity_alias WHERE entity_id IS NOT NULL AND alias_text LIKE ")
                .push_bind(like)
                .push(" ESCAPE '\\\\'))");
        }
        let total: i64 = count_qb
            .build_query_scalar()
            .fetch_one(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("统计标准实体失败: {}", e)))?;

        let mut qb: QueryBuilder<MySql> = QueryBuilder::new(
            "SELECT id, type_id, canonical_name, code, attributes, status, merged_into, create_by, create_time, update_time, deleted \
             FROM dw_entity WHERE deleted = 0",
        );
        if let Some(tid) = req.type_id {
            qb.push(" AND type_id = ").push_bind(tid);
        }
        if let Some(st) = req.status.as_deref() {
            qb.push(" AND status = ").push_bind(st.to_uppercase());
        }
        if let Some(like) = sql_like_contains(req.keyword.as_deref()) {
            qb.push(" AND (canonical_name LIKE ")
                .push_bind(like.clone())
                .push(" ESCAPE '\\\\' OR code LIKE ")
                .push_bind(like.clone())
                .push(" ESCAPE '\\\\' OR id IN (SELECT entity_id FROM dw_entity_alias WHERE entity_id IS NOT NULL AND alias_text LIKE ")
                .push_bind(like)
                .push(" ESCAPE '\\\\'))");
        }
        qb.push(" ORDER BY update_time DESC, id DESC LIMIT ")
            .push_bind(bounds.size)
            .push(" OFFSET ")
            .push_bind(bounds.offset);

        let rows: Vec<DwEntity> = qb
            .build_query_as()
            .fetch_all(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("查询标准实体列表失败: {}", e)))?;

        let mut alias_counts: HashMap<i64, i64> = HashMap::new();
        if !rows.is_empty() {
            let mut ac_qb: QueryBuilder<MySql> = QueryBuilder::new(
                "SELECT entity_id, COUNT(*) FROM dw_entity_alias WHERE status = 'CONFIRMED' AND entity_id IN (",
            );
            {
                let mut sep = ac_qb.separated(", ");
                for r in &rows {
                    sep.push_bind(r.id);
                }
            }
            ac_qb.push(") GROUP BY entity_id");
            if let Ok(cnts) = ac_qb.build_query_as::<(i64, i64)>().fetch_all(&self.db).await {
                for (eid, c) in cnts {
                    alias_counts.insert(eid, c);
                }
            }
        }

        let items = rows
            .into_iter()
            .map(|e| {
                let alias_count = alias_counts.get(&e.id).copied().unwrap_or(0);
                EntityListItemVO {
                    entity: e,
                    alias_count,
                    occurrence_count: 0,
                }
            })
            .collect();
        Ok(PageResult::of(items, total, bounds.page, bounds.size))
    }

    pub async fn get_entity(&self, id: i64) -> Result<DwEntity, GatewayError> {
        sqlx::query_as::<_, DwEntity>(
            "SELECT id, type_id, canonical_name, code, attributes, status, merged_into, create_by, create_time, update_time, deleted \
             FROM dw_entity WHERE id = ? AND deleted = 0 LIMIT 1",
        )
        .bind(id)
        .fetch_optional(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询标准实体失败: {}", e)))?
        .ok_or_else(|| GatewayError::NotFound(format!("标准实体不存在: {}", id)))
    }

    pub async fn entity_detail(&self, id: i64) -> Result<EntityDetailVO, GatewayError> {
        let entity = self.get_entity(id).await?;
        let entity_type = self.get_type(entity.type_id).await.ok();
        let aliases: Vec<DwEntityAlias> = sqlx::query_as(
            "SELECT id, type_id, entity_id, suggested_entity_name, alias_text, normalized_text, \
                    source, status, CAST(confidence AS DOUBLE) AS confidence, reason, reviewed_by, \
                    reviewed_time, create_time, update_time \
             FROM dw_entity_alias WHERE entity_id = ? ORDER BY status ASC, id ASC",
        )
        .bind(id)
        .fetch_all(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询实体别名失败: {}", e)))?;

        let alias_texts: Vec<String> = aliases
            .iter()
            .filter(|a| a.status != "REJECTED")
            .map(|a| a.alias_text.clone())
            .collect();

        let occurrences = if alias_texts.is_empty() {
            Vec::new()
        } else {
            let mut oq: QueryBuilder<MySql> = QueryBuilder::new(
                "SELECT o.id, o.binding_id, o.dataset_id, o.field_name, o.raw_value, o.normalized_text, o.row_count, o.last_scan_time \
                 FROM dw_entity_occurrence o \
                 INNER JOIN dw_entity_field_binding b ON b.id = o.binding_id \
                 WHERE b.type_id = ",
            );
            oq.push_bind(entity.type_id).push(" AND o.raw_value IN (");
            {
                let mut sep = oq.separated(", ");
                for t in &alias_texts {
                    sep.push_bind(t);
                }
            }
            oq.push(") ORDER BY o.row_count DESC LIMIT 200");
            let occs: Vec<DwEntityOccurrence> = oq
                .build_query_as()
                .fetch_all(&self.db)
                .await
                .unwrap_or_default();
            let ds_names = self.load_dataset_name_map().await;
            occs.into_iter()
                .map(|o| {
                    let ds_name = ds_names.get(&o.dataset_id).cloned();
                    EntityOccurrenceVO {
                        occurrence: o,
                        dataset_name: ds_name,
                    }
                })
                .collect()
        };

        Ok(EntityDetailVO {
            entity,
            entity_type,
            aliases,
            occurrences,
        })
    }

    pub async fn save_entity(
        &self,
        req: EntitySaveReq,
        operator: Option<&str>,
    ) -> Result<DwEntity, GatewayError> {
        let et = self.get_type(req.type_id).await?;
        let canonical = req.canonical_name.trim();
        if canonical.is_empty() {
            return Err(GatewayError::BadRequest("标准实体名称不能为空".to_string()));
        }
        let rule = parse_normalize_rule(et.normalize_rule.as_deref());
        let norm = normalize_entity_text(canonical, Some(&rule));
        let attr_str = req.attributes.as_ref().map(value_to_json_str);
        let status = req
            .status
            .as_deref()
            .map(|s| s.trim().to_uppercase())
            .filter(|s| matches!(s.as_str(), "ACTIVE" | "DISABLED"))
            .unwrap_or_else(|| "ACTIVE".to_string());

        let id = next_snowflake_id();
        let alias_id = next_snowflake_id();
        let mut tx = self
            .db
            .begin()
            .await
            .map_err(|e| GatewayError::Internal(format!("开启事务失败: {}", e)))?;

        sqlx::query(
            "INSERT INTO dw_entity (id, type_id, canonical_name, code, attributes, status, create_by, deleted) \
             VALUES (?, ?, ?, ?, ?, ?, ?, 0)",
        )
        .bind(id)
        .bind(req.type_id)
        .bind(canonical)
        .bind(req.code.as_deref())
        .bind(attr_str.as_deref())
        .bind(&status)
        .bind(operator)
        .execute(&mut *tx)
        .await
        .map_err(|e| map_dup_or_internal(e, &format!("同类型下标准实体已存在: {}", canonical)))?;

        // 标准名本身也写一条 source=CANONICAL, status=CONFIRMED 的别名，统一查找路径
        sqlx::query(
            "INSERT INTO dw_entity_alias \
             (id, type_id, entity_id, alias_text, normalized_text, source, status, confidence, reviewed_by, reviewed_time) \
             VALUES (?, ?, ?, ?, ?, 'CANONICAL', 'CONFIRMED', 1.000, ?, NOW())",
        )
        .bind(alias_id)
        .bind(req.type_id)
        .bind(id)
        .bind(canonical)
        .bind(&norm)
        .bind(operator)
        .execute(&mut *tx)
        .await
        .map_err(|e| {
            map_dup_or_internal(
                e,
                &format!("名称「{}」已被同类型其他实体占用为已确认别名", canonical),
            )
        })?;

        tx.commit()
            .await
            .map_err(|e| GatewayError::Internal(format!("提交事务失败: {}", e)))?;

        self.resolver.invalidate_all();
        let created = self.get_entity(id).await?;
        self.record_changelog("CREATE", "ENTITY", id, None::<&()>, Some(&created), operator)
            .await;
        Ok(created)
    }

    pub async fn update_entity(
        &self,
        req: EntitySaveReq,
        operator: Option<&str>,
    ) -> Result<DwEntity, GatewayError> {
        let id = req
            .id
            .ok_or_else(|| GatewayError::BadRequest("更新实体必须提供 id".to_string()))?;
        let before = self.get_entity(id).await?;
        let et = self.get_type(before.type_id).await?;
        let canonical = req.canonical_name.trim();
        if canonical.is_empty() {
            return Err(GatewayError::BadRequest("标准实体名称不能为空".to_string()));
        }
        let attr_str = req.attributes.as_ref().map(value_to_json_str);
        let status = req
            .status
            .as_deref()
            .map(|s| s.trim().to_uppercase())
            .filter(|s| matches!(s.as_str(), "ACTIVE" | "DISABLED" | "MERGED"))
            .unwrap_or_else(|| before.status.clone());

        let mut tx = self
            .db
            .begin()
            .await
            .map_err(|e| GatewayError::Internal(format!("开启事务失败: {}", e)))?;

        sqlx::query(
            "UPDATE dw_entity \
             SET canonical_name = ?, code = ?, attributes = COALESCE(?, attributes), status = ?, update_time = NOW() \
             WHERE id = ? AND deleted = 0",
        )
        .bind(canonical)
        .bind(req.code.as_deref())
        .bind(attr_str.as_deref())
        .bind(&status)
        .bind(id)
        .execute(&mut *tx)
        .await
        .map_err(|e| map_dup_or_internal(e, &format!("同类型下标准实体已存在: {}", canonical)))?;

        if canonical != before.canonical_name {
            let rule = parse_normalize_rule(et.normalize_rule.as_deref());
            let norm = normalize_entity_text(canonical, Some(&rule));
            // 把原 CANONICAL 别名降级为 MANUAL 保留历史映射，再确保新标准名存在 CANONICAL 别名
            sqlx::query(
                "UPDATE dw_entity_alias SET source = 'MANUAL', update_time = NOW() \
                 WHERE entity_id = ? AND source = 'CANONICAL'",
            )
            .bind(id)
            .execute(&mut *tx)
            .await
            .map_err(|e| GatewayError::Internal(format!("更新旧标准别名失败: {}", e)))?;

            let existing_new: Option<i64> = sqlx::query_scalar(
                "SELECT id FROM dw_entity_alias WHERE entity_id = ? AND alias_text = ? LIMIT 1",
            )
            .bind(id)
            .bind(canonical)
            .fetch_optional(&mut *tx)
            .await
            .unwrap_or(None);

            if let Some(aid) = existing_new {
                sqlx::query(
                    "UPDATE dw_entity_alias SET source = 'CANONICAL', status = 'CONFIRMED', normalized_text = ?, update_time = NOW() WHERE id = ?",
                )
                .bind(&norm)
                .bind(aid)
                .execute(&mut *tx)
                .await
                .map_err(|e| map_dup_or_internal(e, "新标准名与其他已确认别名冲突"))?;
            } else {
                sqlx::query(
                    "INSERT INTO dw_entity_alias \
                     (id, type_id, entity_id, alias_text, normalized_text, source, status, confidence, reviewed_by, reviewed_time) \
                     VALUES (?, ?, ?, ?, ?, 'CANONICAL', 'CONFIRMED', 1.000, ?, NOW())",
                )
                .bind(next_snowflake_id())
                .bind(before.type_id)
                .bind(id)
                .bind(canonical)
                .bind(&norm)
                .bind(operator)
                .execute(&mut *tx)
                .await
                .map_err(|e| map_dup_or_internal(e, "新标准名与其他已确认别名冲突"))?;
            }
        }

        tx.commit()
            .await
            .map_err(|e| GatewayError::Internal(format!("提交事务失败: {}", e)))?;

        self.resolver.invalidate_all();
        let after = self.get_entity(id).await?;
        self.record_changelog("UPDATE", "ENTITY", id, Some(&before), Some(&after), operator)
            .await;
        Ok(after)
    }

    pub async fn delete_entity(&self, id: i64, operator: Option<&str>) -> Result<(), GatewayError> {
        let before = self.get_entity(id).await?;
        let mut tx = self
            .db
            .begin()
            .await
            .map_err(|e| GatewayError::Internal(format!("开启事务失败: {}", e)))?;
        sqlx::query("UPDATE dw_entity SET deleted = 1, status = 'DISABLED', update_time = NOW() WHERE id = ?")
            .bind(id)
            .execute(&mut *tx)
            .await
            .map_err(|e| GatewayError::Internal(format!("删除实体失败: {}", e)))?;
        sqlx::query("DELETE FROM dw_entity_alias WHERE entity_id = ?")
            .bind(id)
            .execute(&mut *tx)
            .await
            .map_err(|e| GatewayError::Internal(format!("清理实体别名失败: {}", e)))?;
        tx.commit()
            .await
            .map_err(|e| GatewayError::Internal(format!("提交事务失败: {}", e)))?;

        self.resolver.invalidate_all();
        self.record_changelog("DELETE", "ENTITY", id, Some(&before), None::<&()>, operator)
            .await;
        Ok(())
    }

    /// 实体合并：source -> target（单事务展平历史 merged_into 链，防止链式合并环路）。
    pub async fn merge_entities(
        &self,
        req: EntityMergeReq,
        operator: Option<&str>,
    ) -> Result<DwEntity, GatewayError> {
        if req.source_id == req.target_id {
            return Err(GatewayError::BadRequest("源实体与目标实体不能相同".to_string()));
        }
        let source = self.get_entity(req.source_id).await?;
        let target = self.get_entity(req.target_id).await?;
        if source.type_id != target.type_id {
            return Err(GatewayError::BadRequest("只能合并相同实体类型下的实体".to_string()));
        }
        if !target.status.eq_ignore_ascii_case("ACTIVE") {
            return Err(GatewayError::BadRequest("目标保留实体必须处于 ACTIVE 状态".to_string()));
        }

        let mut tx = self
            .db
            .begin()
            .await
            .map_err(|e| GatewayError::Internal(format!("开启合并事务失败: {}", e)))?;

        // 1. 标记 source 为 MERGED，并展平所有原本指向 source 的历史 MERGED 记录
        sqlx::query(
            "UPDATE dw_entity SET status = 'MERGED', merged_into = ?, update_time = NOW() WHERE id = ?",
        )
        .bind(target.id)
        .bind(source.id)
        .execute(&mut *tx)
        .await
        .map_err(|e| GatewayError::Internal(format!("更新被合并实体状态失败: {}", e)))?;

        sqlx::query(
            "UPDATE dw_entity SET merged_into = ?, update_time = NOW() WHERE merged_into = ? AND deleted = 0",
        )
        .bind(target.id)
        .bind(source.id)
        .execute(&mut *tx)
        .await
        .map_err(|e| GatewayError::Internal(format!("展平链式合并引用失败: {}", e)))?;

        // 2. 迁移 source 下全部别名到 target（原 CANONICAL 降级为 MANUAL）
        sqlx::query(
            "UPDATE dw_entity_alias \
             SET entity_id = ?, \
                 source = CASE WHEN source = 'CANONICAL' THEN 'MANUAL' ELSE source END, \
                 update_time = NOW() \
             WHERE entity_id = ?",
        )
        .bind(target.id)
        .bind(source.id)
        .execute(&mut *tx)
        .await
        .map_err(|e| GatewayError::Internal(format!("迁移合并别名失败: {}", e)))?;

        tx.commit()
            .await
            .map_err(|e| GatewayError::Internal(format!("提交合并事务失败: {}", e)))?;

        self.resolver.invalidate_all();
        self.record_changelog(
            "MERGE",
            "ENTITY",
            target.id,
            Some(&json!({ "source": source, "target": target })),
            Some(&json!({ "retainedId": target.id.to_string(), "mergedId": source.id.to_string() })),
            operator,
        )
        .await;
        self.get_entity(target.id).await
    }

    /// 实体拆分：新建标准实体并将选中的别名改挂到新实体。
    pub async fn split_entity(
        &self,
        req: EntitySplitReq,
        operator: Option<&str>,
    ) -> Result<DwEntity, GatewayError> {
        let new_name = req.new_canonical_name.trim();
        if new_name.is_empty() {
            return Err(GatewayError::BadRequest("拆分出的新实体名称不能为空".to_string()));
        }
        if req.alias_ids.is_empty() {
            return Err(GatewayError::BadRequest("请至少选择一个要拆分出去的别名".to_string()));
        }
        let source = self.get_entity(req.source_id).await?;
        let et = self.get_type(source.type_id).await?;
        let rule = parse_normalize_rule(et.normalize_rule.as_deref());
        let norm = normalize_entity_text(new_name, Some(&rule));

        let new_id = next_snowflake_id();
        let mut tx = self
            .db
            .begin()
            .await
            .map_err(|e| GatewayError::Internal(format!("开启拆分事务失败: {}", e)))?;

        sqlx::query(
            "INSERT INTO dw_entity (id, type_id, canonical_name, code, status, create_by, deleted) \
             VALUES (?, ?, ?, ?, 'ACTIVE', ?, 0)",
        )
        .bind(new_id)
        .bind(source.type_id)
        .bind(new_name)
        .bind(req.code.as_deref())
        .bind(operator)
        .execute(&mut *tx)
        .await
        .map_err(|e| map_dup_or_internal(e, &format!("新实体名称已存在: {}", new_name)))?;

        let mut moved_has_canonical = false;
        for aid in &req.alias_ids {
            let row: Option<(String,)> = sqlx::query_as(
                "SELECT alias_text FROM dw_entity_alias WHERE id = ? AND entity_id = ? LIMIT 1",
            )
            .bind(*aid)
            .bind(source.id)
            .fetch_optional(&mut *tx)
            .await
            .map_err(|e| GatewayError::Internal(format!("查询待拆分别名失败: {}", e)))?;

            if let Some((text,)) = row {
                let new_src = if text == new_name {
                    moved_has_canonical = true;
                    Some("CANONICAL")
                } else {
                    None
                };
                sqlx::query(
                    "UPDATE dw_entity_alias SET entity_id = ?, source = COALESCE(?, source), update_time = NOW() WHERE id = ?",
                )
                .bind(new_id)
                .bind(new_src)
                .bind(*aid)
                .execute(&mut *tx)
                .await
                .map_err(|e| GatewayError::Internal(format!("迁移拆分别名失败: {}", e)))?;
            }
        }

        if !moved_has_canonical {
            sqlx::query(
                "INSERT INTO dw_entity_alias \
                 (id, type_id, entity_id, alias_text, normalized_text, source, status, confidence, reviewed_by, reviewed_time) \
                 VALUES (?, ?, ?, ?, ?, 'CANONICAL', 'CONFIRMED', 1.000, ?, NOW())",
            )
            .bind(next_snowflake_id())
            .bind(source.type_id)
            .bind(new_id)
            .bind(new_name)
            .bind(&norm)
            .bind(operator)
            .execute(&mut *tx)
            .await
            .map_err(|e| map_dup_or_internal(e, "新实体名称已被其他已确认别名占用"))?;
        }

        tx.commit()
            .await
            .map_err(|e| GatewayError::Internal(format!("提交拆分事务失败: {}", e)))?;

        self.resolver.invalidate_all();
        let created = self.get_entity(new_id).await?;
        self.record_changelog(
            "SPLIT",
            "ENTITY",
            new_id,
            Some(&json!({ "sourceId": source.id.to_string(), "aliasIds": req.alias_ids })),
            Some(&created),
            operator,
        )
        .await;
        Ok(created)
    }

    // ======================== 3. Alias & Review Queue (6) ========================

    pub async fn list_aliases(
        &self,
        req: EntityAliasListReq,
    ) -> Result<PageResult<EntityAliasVO>, GatewayError> {
        let bounds = PageBounds::new(req.page_num, req.page_size, 50, 200);
        let mut count_qb: QueryBuilder<MySql> =
            QueryBuilder::new("SELECT COUNT(*) FROM dw_entity_alias WHERE 1=1");
        if let Some(tid) = req.type_id {
            count_qb.push(" AND type_id = ").push_bind(tid);
        }
        if let Some(eid) = req.entity_id {
            count_qb.push(" AND entity_id = ").push_bind(eid);
        }
        if let Some(st) = req.status.as_deref() {
            count_qb.push(" AND status = ").push_bind(st.to_uppercase());
        }
        if let Some(like) = sql_like_contains(req.keyword.as_deref()) {
            count_qb
                .push(" AND (alias_text LIKE ")
                .push_bind(like.clone())
                .push(" ESCAPE '\\\\' OR suggested_entity_name LIKE ")
                .push_bind(like)
                .push(" ESCAPE '\\\\')");
        }
        let total: i64 = count_qb
            .build_query_scalar()
            .fetch_one(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("统计别名列表失败: {}", e)))?;

        let mut qb: QueryBuilder<MySql> = QueryBuilder::new(
            "SELECT id, type_id, entity_id, suggested_entity_name, alias_text, normalized_text, \
                    source, status, CAST(confidence AS DOUBLE) AS confidence, reason, reviewed_by, \
                    reviewed_time, create_time, update_time \
             FROM dw_entity_alias WHERE 1=1",
        );
        if let Some(tid) = req.type_id {
            qb.push(" AND type_id = ").push_bind(tid);
        }
        if let Some(eid) = req.entity_id {
            qb.push(" AND entity_id = ").push_bind(eid);
        }
        if let Some(st) = req.status.as_deref() {
            qb.push(" AND status = ").push_bind(st.to_uppercase());
        }
        if let Some(like) = sql_like_contains(req.keyword.as_deref()) {
            qb.push(" AND (alias_text LIKE ")
                .push_bind(like.clone())
                .push(" ESCAPE '\\\\' OR suggested_entity_name LIKE ")
                .push_bind(like)
                .push(" ESCAPE '\\\\')");
        }
        qb.push(" ORDER BY confidence DESC, create_time DESC, id DESC LIMIT ")
            .push_bind(bounds.size)
            .push(" OFFSET ")
            .push_bind(bounds.offset);

        let rows: Vec<DwEntityAlias> = qb
            .build_query_as()
            .fetch_all(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("查询别名列表失败: {}", e)))?;

        let eids: Vec<i64> = rows
            .iter()
            .filter_map(|r| r.entity_id)
            .collect::<HashSet<_>>()
            .into_iter()
            .collect();
        let name_map = self.load_entity_name_map(&eids).await;

        let vos = rows
            .into_iter()
            .map(|a| {
                let canonical_name = a.entity_id.and_then(|eid| name_map.get(&eid).cloned());
                EntityAliasVO {
                    alias: a,
                    canonical_name,
                }
            })
            .collect();
        Ok(PageResult::of(vos, total, bounds.page, bounds.size))
    }

    pub async fn get_alias(&self, id: i64) -> Result<DwEntityAlias, GatewayError> {
        sqlx::query_as::<_, DwEntityAlias>(
            "SELECT id, type_id, entity_id, suggested_entity_name, alias_text, normalized_text, \
                    source, status, CAST(confidence AS DOUBLE) AS confidence, reason, reviewed_by, \
                    reviewed_time, create_time, update_time \
             FROM dw_entity_alias WHERE id = ? LIMIT 1",
        )
        .bind(id)
        .fetch_optional(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询别名失败: {}", e)))?
        .ok_or_else(|| GatewayError::NotFound(format!("别名记录不存在: {}", id)))
    }

    pub async fn save_alias(
        &self,
        req: EntityAliasSaveReq,
        operator: Option<&str>,
    ) -> Result<DwEntityAlias, GatewayError> {
        let et = self.get_type(req.type_id).await?;
        let alias_text = req.alias_text.as_str();
        if alias_text.trim().is_empty() {
            return Err(GatewayError::BadRequest("别名内容不能为空".to_string()));
        }
        let status = req
            .status
            .as_deref()
            .map(|s| s.trim().to_uppercase())
            .filter(|s| matches!(s.as_str(), "CANDIDATE" | "CONFIRMED" | "REJECTED"))
            .unwrap_or_else(|| "CONFIRMED".to_string());
        if status == "CONFIRMED" && req.entity_id.is_none() {
            return Err(GatewayError::BadRequest("直接确认的别名必须指定 entityId".to_string()));
        }
        if let Some(eid) = req.entity_id {
            let ent = self.get_entity(eid).await?;
            if ent.type_id != req.type_id {
                return Err(GatewayError::BadRequest("目标实体与别名实体类型不一致".to_string()));
            }
        }
        let source = req
            .source
            .as_deref()
            .map(|s| s.trim().to_uppercase())
            .filter(|s| matches!(s.as_str(), "MANUAL" | "RULE" | "AI" | "CANONICAL"))
            .unwrap_or_else(|| "MANUAL".to_string());
        let rule = parse_normalize_rule(et.normalize_rule.as_deref());
        let norm = normalize_entity_text(alias_text, Some(&rule));
        let id = next_snowflake_id();
        let reviewed_by = if status == "CONFIRMED" { operator } else { None };

        sqlx::query(
            "INSERT INTO dw_entity_alias \
             (id, type_id, entity_id, suggested_entity_name, alias_text, normalized_text, source, status, confidence, reason, reviewed_by, reviewed_time) \
             VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, CASE WHEN ? = 'CONFIRMED' THEN NOW() ELSE NULL END)",
        )
        .bind(id)
        .bind(req.type_id)
        .bind(req.entity_id)
        .bind(req.suggested_entity_name.as_deref())
        .bind(alias_text)
        .bind(&norm)
        .bind(&source)
        .bind(&status)
        .bind(req.confidence)
        .bind(req.reason.as_deref())
        .bind(reviewed_by)
        .bind(&status)
        .execute(&self.db)
        .await
        .map_err(|e| {
            map_dup_or_internal(
                e,
                &format!("别名「{}」在该实体类型下已确认归属其他实体，请先处理冲突", alias_text),
            )
        })?;

        if status == "CONFIRMED" {
            self.resolver.invalidate_all();
        }
        let created = self.get_alias(id).await?;
        self.record_changelog("CREATE", "ALIAS", id, None::<&()>, Some(&created), operator)
            .await;
        Ok(created)
    }

    /// 人工确认候选别名：支持绑定已有实体，或针对 AI `new_entity` 候选在单事务内幂等建实体并回填 `entity_id`。
    pub async fn confirm_alias(
        &self,
        req: EntityAliasConfirmReq,
        operator: Option<&str>,
    ) -> Result<DwEntityAlias, GatewayError> {
        let before = self.get_alias(req.id).await?;
        let et = self.get_type(before.type_id).await?;
        let rule = parse_normalize_rule(et.normalize_rule.as_deref());

        let mut tx = self
            .db
            .begin()
            .await
            .map_err(|e| GatewayError::Internal(format!("开启确认事务失败: {}", e)))?;

        let target_entity_id = if let Some(eid) = req.entity_id.or(before.entity_id) {
            let ent_type: Option<i64> = sqlx::query_scalar(
                "SELECT type_id FROM dw_entity WHERE id = ? AND deleted = 0 LIMIT 1",
            )
            .bind(eid)
            .fetch_optional(&mut *tx)
            .await
            .map_err(|e| GatewayError::Internal(format!("校验目标实体失败: {}", e)))?;
            match ent_type {
                Some(t) if t == before.type_id => eid,
                Some(_) => {
                    return Err(GatewayError::BadRequest(
                        "目标实体与别名实体类型不一致".to_string(),
                    ))
                }
                None => return Err(GatewayError::NotFound(format!("目标实体不存在: {}", eid))),
            }
        } else {
            // AI 建议新建实体：按 (type_id, canonical_name) 幂等复用或新建 dw_entity
            let cname = req
                .canonical_name
                .as_deref()
                .or(before.suggested_entity_name.as_deref())
                .map(str::trim)
                .filter(|s| !s.is_empty())
                .ok_or_else(|| {
                    GatewayError::BadRequest(
                        "该候选未关联实体且缺少建议标准名，请指定 entityId 或 canonicalName"
                            .to_string(),
                    )
                })?;

            let existing_eid: Option<i64> = sqlx::query_scalar(
                "SELECT id FROM dw_entity WHERE type_id = ? AND canonical_name = ? AND deleted = 0 LIMIT 1",
            )
            .bind(before.type_id)
            .bind(cname)
            .fetch_optional(&mut *tx)
            .await
            .map_err(|e| GatewayError::Internal(format!("查重标准实体失败: {}", e)))?;

            if let Some(eid) = existing_eid {
                eid
            } else {
                let new_eid = next_snowflake_id();
                sqlx::query(
                    "INSERT INTO dw_entity (id, type_id, canonical_name, status, create_by, deleted) \
                     VALUES (?, ?, ?, 'ACTIVE', ?, 0)",
                )
                .bind(new_eid)
                .bind(before.type_id)
                .bind(cname)
                .bind(operator)
                .execute(&mut *tx)
                .await
                .map_err(|e| map_dup_or_internal(e, &format!("创建新实体失败: {}", cname)))?;

                // 若当前被确认的别名本身不等于标准名，则额外写入一条 CANONICAL 别名
                if before.alias_text != cname {
                    let c_norm = normalize_entity_text(cname, Some(&rule));
                    sqlx::query(
                        "INSERT INTO dw_entity_alias \
                         (id, type_id, entity_id, alias_text, normalized_text, source, status, confidence, reviewed_by, reviewed_time) \
                         VALUES (?, ?, ?, ?, ?, 'CANONICAL', 'CONFIRMED', 1.000, ?, NOW())",
                    )
                    .bind(next_snowflake_id())
                    .bind(before.type_id)
                    .bind(new_eid)
                    .bind(cname)
                    .bind(&c_norm)
                    .bind(operator)
                    .execute(&mut *tx)
                    .await
                    .map_err(|e| {
                        map_dup_or_internal(
                            e,
                            &format!("新建实体名称「{}」已被其他已确认别名占用", cname),
                        )
                    })?;
                }
                new_eid
            }
        };

        sqlx::query(
            "UPDATE dw_entity_alias \
             SET entity_id = ?, status = 'CONFIRMED', reviewed_by = ?, reviewed_time = NOW(), update_time = NOW() \
             WHERE id = ?",
        )
        .bind(target_entity_id)
        .bind(operator)
        .bind(before.id)
        .execute(&mut *tx)
        .await
        .map_err(|e| {
            map_dup_or_internal(
                e,
                &format!(
                    "别名「{}」在该实体类型下已确认归属其他实体，请先处理冲突",
                    before.alias_text
                ),
            )
        })?;

        tx.commit()
            .await
            .map_err(|e| GatewayError::Internal(format!("提交确认事务失败: {}", e)))?;

        self.resolver.invalidate_all();
        let after = self.get_alias(before.id).await?;
        self.record_changelog(
            "CONFIRM",
            "ALIAS",
            before.id,
            Some(&before),
            Some(&after),
            operator,
        )
        .await;
        Ok(after)
    }

    pub async fn reject_alias(
        &self,
        req: EntityAliasRejectReq,
        operator: Option<&str>,
    ) -> Result<DwEntityAlias, GatewayError> {
        let before = self.get_alias(req.id).await?;
        sqlx::query(
            "UPDATE dw_entity_alias \
             SET status = 'REJECTED', reason = COALESCE(?, reason), reviewed_by = ?, reviewed_time = NOW(), update_time = NOW() \
             WHERE id = ?",
        )
        .bind(req.reason.as_deref())
        .bind(operator)
        .bind(req.id)
        .execute(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("驳回别名失败: {}", e)))?;

        if before.status.eq_ignore_ascii_case("CONFIRMED") {
            self.resolver.invalidate_all();
        }
        let after = self.get_alias(req.id).await?;
        self.record_changelog(
            "REJECT",
            "ALIAS",
            req.id,
            Some(&before),
            Some(&after),
            operator,
        )
        .await;
        Ok(after)
    }

    pub async fn reassign_alias(
        &self,
        req: EntityAliasReassignReq,
        operator: Option<&str>,
    ) -> Result<DwEntityAlias, GatewayError> {
        let before = self.get_alias(req.id).await?;
        let target = self.get_entity(req.target_entity_id).await?;
        if target.type_id != before.type_id {
            return Err(GatewayError::BadRequest("只能改挂到相同实体类型下的实体".to_string()));
        }
        sqlx::query(
            "UPDATE dw_entity_alias \
             SET entity_id = ?, source = CASE WHEN source = 'CANONICAL' THEN 'MANUAL' ELSE source END, \
                 reviewed_by = ?, reviewed_time = NOW(), update_time = NOW() \
             WHERE id = ?",
        )
        .bind(target.id)
        .bind(operator)
        .bind(req.id)
        .execute(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("改挂别名失败: {}", e)))?;

        self.resolver.invalidate_all();
        let after = self.get_alias(req.id).await?;
        self.record_changelog(
            "REASSIGN",
            "ALIAS",
            req.id,
            Some(&before),
            Some(&after),
            operator,
        )
        .await;
        Ok(after)
    }

    pub async fn delete_alias(&self, id: i64, operator: Option<&str>) -> Result<(), GatewayError> {
        let before = self.get_alias(id).await?;
        if before.source.eq_ignore_ascii_case("CANONICAL") {
            return Err(GatewayError::BadRequest(
                "不能直接删除标准名自身别名，请通过修改或删除实体操作".to_string(),
            ));
        }
        sqlx::query("DELETE FROM dw_entity_alias WHERE id = ?")
            .bind(id)
            .execute(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("删除别名失败: {}", e)))?;
        if before.status.eq_ignore_ascii_case("CONFIRMED") {
            self.resolver.invalidate_all();
        }
        self.record_changelog("DELETE", "ALIAS", id, Some(&before), None::<&()>, operator)
            .await;
        Ok(())
    }

    // ======================== 4. Field Binding (3) ========================

    pub async fn list_bindings(
        &self,
        req: EntityBindingListReq,
    ) -> Result<Vec<EntityBindingVO>, GatewayError> {
        let mut qb: QueryBuilder<MySql> = QueryBuilder::new(
            "SELECT id, dataset_id, field_name, type_id, enabled, create_by, create_time, update_time \
             FROM dw_entity_field_binding WHERE 1=1",
        );
        if let Some(did) = req.dataset_id {
            qb.push(" AND dataset_id = ").push_bind(did);
        }
        if let Some(tid) = req.type_id {
            qb.push(" AND type_id = ").push_bind(tid);
        }
        qb.push(" ORDER BY create_time DESC, id DESC");
        let rows: Vec<DwEntityFieldBinding> = qb
            .build_query_as()
            .fetch_all(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("查询字段绑定失败: {}", e)))?;

        let ds_names = self.load_dataset_name_map().await;
        let types = self.list_types(EntityTypeListReq::default()).await.unwrap_or_default();
        let type_map: HashMap<i64, (String, String)> = types
            .into_iter()
            .map(|t| (t.id, (t.code, t.name)))
            .collect();

        Ok(rows
            .into_iter()
            .map(|b| {
                let ds_name = ds_names.get(&b.dataset_id).cloned();
                let (tc, tn) = type_map
                    .get(&b.type_id)
                    .map(|(c, n)| (Some(c.clone()), Some(n.clone())))
                    .unwrap_or((None, None));
                EntityBindingVO {
                    binding: b,
                    dataset_name: ds_name,
                    type_code: tc,
                    type_name: tn,
                }
            })
            .collect())
    }

    pub async fn save_binding(
        &self,
        req: EntityBindingSaveReq,
        operator: Option<&str>,
    ) -> Result<DwEntityFieldBinding, GatewayError> {
        let _ = self.get_type(req.type_id).await?;
        let fname = req.field_name.trim();
        if fname.is_empty() {
            return Err(GatewayError::BadRequest("字段名不能为空".to_string()));
        }
        let safe_field = BiSqlValidator::require_safe_ident(fname)?;

        // 校验数据集存在，且绑定字段必须为原始物理列（禁止计算字段）
        let _ = self.dataset.get_table_entity(req.dataset_id).await?;
        let fields = self.dataset.list_fields(req.dataset_id).await?;
        let mut resolved_field_name = safe_field;
        if !fields.is_empty() {
            let matched = fields.iter().find(|f| {
                f.origin_name
                    .as_deref()
                    .is_some_and(|n| n.trim().eq_ignore_ascii_case(fname))
                    || f.name
                        .as_deref()
                        .is_some_and(|n| n.trim().eq_ignore_ascii_case(fname))
            });
            let Some(f) = matched else {
                return Err(GatewayError::BadRequest(format!(
                    "字段「{}」不属于数据集 {}",
                    fname, req.dataset_id
                )));
            };
            if f.ext_field != 0 {
                return Err(GatewayError::BadRequest(
                    "计算字段禁止绑定实体类型，请先物化为物理列后再绑定".to_string(),
                ));
            }
            if let Some(orig) = f.origin_name.as_deref().map(str::trim).filter(|s| !s.is_empty()) {
                resolved_field_name = BiSqlValidator::require_safe_ident(orig)?;
            }
        }

        let enabled = req.enabled.unwrap_or(1);
        let existing_id: Option<i64> = if let Some(id) = req.id {
            Some(id)
        } else {
            sqlx::query_scalar(
                "SELECT id FROM dw_entity_field_binding WHERE dataset_id = ? AND field_name = ? LIMIT 1",
            )
            .bind(req.dataset_id)
            .bind(&resolved_field_name)
            .fetch_optional(&self.db)
            .await
            .unwrap_or(None)
        };

        let bid = if let Some(id) = existing_id {
            sqlx::query(
                "UPDATE dw_entity_field_binding SET type_id = ?, enabled = ?, update_time = NOW() WHERE id = ?",
            )
            .bind(req.type_id)
            .bind(enabled)
            .bind(id)
            .execute(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("更新字段绑定失败: {}", e)))?;
            id
        } else {
            let new_id = next_snowflake_id();
            sqlx::query(
                "INSERT INTO dw_entity_field_binding (id, dataset_id, field_name, type_id, enabled, create_by) \
                 VALUES (?, ?, ?, ?, ?, ?)",
            )
            .bind(new_id)
            .bind(req.dataset_id)
            .bind(&resolved_field_name)
            .bind(req.type_id)
            .bind(enabled)
            .bind(operator)
            .execute(&self.db)
            .await
            .map_err(|e| map_dup_or_internal(e, "该数据集字段已绑定实体类型"))?;
            new_id
        };

        self.resolver.invalidate_dataset(req.dataset_id).await;
        let saved: DwEntityFieldBinding = sqlx::query_as(
            "SELECT id, dataset_id, field_name, type_id, enabled, create_by, create_time, update_time \
             FROM dw_entity_field_binding WHERE id = ?",
        )
        .bind(bid)
        .fetch_one(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("回查字段绑定失败: {}", e)))?;

        self.record_changelog("BIND", "BINDING", bid, None::<&()>, Some(&saved), operator)
            .await;
        Ok(saved)
    }

    pub async fn delete_binding(&self, id: i64, operator: Option<&str>) -> Result<(), GatewayError> {
        let before: DwEntityFieldBinding = sqlx::query_as(
            "SELECT id, dataset_id, field_name, type_id, enabled, create_by, create_time, update_time \
             FROM dw_entity_field_binding WHERE id = ? LIMIT 1",
        )
        .bind(id)
        .fetch_optional(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询字段绑定失败: {}", e)))?
        .ok_or_else(|| GatewayError::NotFound(format!("字段绑定不存在: {}", id)))?;

        let mut tx = self
            .db
            .begin()
            .await
            .map_err(|e| GatewayError::Internal(format!("开启事务失败: {}", e)))?;
        sqlx::query("DELETE FROM dw_entity_occurrence WHERE binding_id = ?")
            .bind(id)
            .execute(&mut *tx)
            .await
            .map_err(|e| GatewayError::Internal(format!("清理绑定扫描记录失败: {}", e)))?;
        sqlx::query("DELETE FROM dw_entity_field_binding WHERE id = ?")
            .bind(id)
            .execute(&mut *tx)
            .await
            .map_err(|e| GatewayError::Internal(format!("删除字段绑定失败: {}", e)))?;
        tx.commit()
            .await
            .map_err(|e| GatewayError::Internal(format!("提交事务失败: {}", e)))?;

        self.resolver.invalidate_dataset(before.dataset_id).await;
        self.record_changelog("UNBIND", "BINDING", id, Some(&before), None::<&()>, operator)
            .await;
        Ok(())
    }

    // ======================== 5. Async Scan / Suggest / Graph / Resolve / Changelog ========================

    pub async fn start_scan(&self, req: EntityScanReq) -> Result<EntityScanTaskStatus, GatewayError> {
        let mut qb: QueryBuilder<MySql> = QueryBuilder::new(
            "SELECT id, dataset_id, field_name, type_id, enabled, create_by, create_time, update_time \
             FROM dw_entity_field_binding WHERE enabled = 1",
        );
        if let Some(bid) = req.binding_id {
            qb.push(" AND id = ").push_bind(bid);
        }
        if let Some(did) = req.dataset_id {
            qb.push(" AND dataset_id = ").push_bind(did);
        }
        if let Some(tid) = req.type_id {
            qb.push(" AND type_id = ").push_bind(tid);
        }
        let bindings: Vec<DwEntityFieldBinding> = qb
            .build_query_as()
            .fetch_all(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("查询待扫描字段绑定失败: {}", e)))?;

        let task_id = Uuid::new_v4().simple().to_string();
        let now_str = chrono::Utc::now().to_rfc3339();
        let initial = EntityScanTaskStatus {
            task_id: task_id.clone(),
            status: if bindings.is_empty() {
                "COMPLETED".to_string()
            } else {
                "RUNNING".to_string()
            },
            binding_count: bindings.len(),
            scanned_bindings: 0,
            total_values: 0,
            error_message: None,
            started_at: now_str.clone(),
            finished_at: if bindings.is_empty() {
                Some(now_str)
            } else {
                None
            },
        };
        self.scan_tasks.insert(task_id.clone(), initial.clone()).await;

        if !bindings.is_empty() {
            let svc = self.clone();
            let tid = task_id.clone();
            tokio::spawn(async move {
                svc.run_scan_background(tid, bindings).await;
            });
        }
        Ok(initial)
    }

    pub async fn scan_status(&self, task_id: &str) -> Result<EntityScanTaskStatus, GatewayError> {
        self.scan_tasks
            .get(task_id.trim())
            .await
            .ok_or_else(|| GatewayError::NotFound(format!("扫描任务不存在或已过期: {}", task_id)))
    }

    async fn run_scan_background(&self, task_id: String, bindings: Vec<DwEntityFieldBinding>) {
        let mut scanned = 0usize;
        let mut total_values = 0usize;
        let mut errors: Vec<String> = Vec::new();
        let limit = self.cfg.entity.scan_limit.clamp(100, 50_000);

        for b in &bindings {
            match self.scan_single_binding(b, limit).await {
                Ok(cnt) => total_values += cnt,
                Err(e) => {
                    warn!(binding_id = b.id, dataset_id = b.dataset_id, field = %b.field_name, error = %e, "扫描实体字段失败");
                    errors.push(format!("{}.{}: {}", b.dataset_id, b.field_name, e));
                }
            }
            scanned += 1;
            if let Some(mut st) = self.scan_tasks.get(&task_id).await {
                st.scanned_bindings = scanned;
                st.total_values = total_values;
                self.scan_tasks.insert(task_id.clone(), st).await;
            }
        }

        if let Some(mut st) = self.scan_tasks.get(&task_id).await {
            st.scanned_bindings = scanned;
            st.total_values = total_values;
            st.status = if errors.is_empty() {
                "COMPLETED".to_string()
            } else if scanned > errors.len() {
                "COMPLETED_WITH_ERRORS".to_string()
            } else {
                "FAILED".to_string()
            };
            st.error_message = if errors.is_empty() {
                None
            } else {
                Some(errors.join("; "))
            };
            st.finished_at = Some(chrono::Utc::now().to_rfc3339());
            self.scan_tasks.insert(task_id, st).await;
        }
    }

    async fn scan_single_binding(
        &self,
        b: &DwEntityFieldBinding,
        limit: i32,
    ) -> Result<usize, GatewayError> {
        let et = self.get_type(b.type_id).await?;
        let rule = parse_normalize_rule(et.normalize_rule.as_deref());
        let (_table, pool, from_expr) = self.dataset.resolve_dataset_source(b.dataset_id).await?;
        let qf = BiSqlValidator::quote_ident(&b.field_name)?;
        let sql = format!(
            "SELECT {qf} AS raw_value, COUNT(*) AS row_count \
             FROM {from_expr} \
             WHERE {qf} IS NOT NULL AND TRIM({qf}) != '' \
             GROUP BY {qf} \
             ORDER BY row_count DESC \
             LIMIT {limit}"
        );
        let res = self.provider.execute_select(&pool, &sql, None).await?;
        let mut written = 0usize;
        for row in res.rows {
            let raw_val = match row.get("raw_value") {
                Some(Value::String(s)) => s.clone(),
                Some(Value::Number(n)) => n.to_string(),
                _ => continue,
            };
            if raw_val.trim().is_empty() || raw_val.chars().count() > 255 {
                continue;
            }
            let row_count = row
                .get("row_count")
                .and_then(|v| {
                    v.as_i64()
                        .or_else(|| v.as_str().and_then(|s| s.parse::<i64>().ok()))
                })
                .unwrap_or(0);
            let norm = normalize_entity_text(&raw_val, Some(&rule));
            sqlx::query(
                "INSERT INTO dw_entity_occurrence \
                 (id, binding_id, dataset_id, field_name, raw_value, normalized_text, row_count, last_scan_time) \
                 VALUES (?, ?, ?, ?, ?, ?, ?, NOW()) \
                 ON DUPLICATE KEY UPDATE \
                   normalized_text = VALUES(normalized_text), \
                   row_count = VALUES(row_count), \
                   last_scan_time = NOW()",
            )
            .bind(next_snowflake_id())
            .bind(b.id)
            .bind(b.dataset_id)
            .bind(&b.field_name)
            .bind(&raw_val)
            .bind(&norm)
            .bind(row_count)
            .execute(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("写入扫描分布失败: {}", e)))?;
            written += 1;
        }
        Ok(written)
    }

    /// 规则候选（规范化文本一致 0.95 + bigram Jaccard >= 0.6）+ 可选 AI 候选发现。
    pub async fn suggest_candidates(
        &self,
        req: EntitySuggestReq,
    ) -> Result<EntitySuggestResult, GatewayError> {
        let et = self.get_type(req.type_id).await?;
        let rule = parse_normalize_rule(et.normalize_rule.as_deref());

        let entities: Vec<DwEntity> = sqlx::query_as(
            "SELECT id, type_id, canonical_name, code, attributes, status, merged_into, create_by, create_time, update_time, deleted \
             FROM dw_entity WHERE type_id = ? AND status = 'ACTIVE' AND deleted = 0",
        )
        .bind(req.type_id)
        .fetch_all(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询实体失败: {}", e)))?;

        let existing_aliases: Vec<DwEntityAlias> = sqlx::query_as(
            "SELECT id, type_id, entity_id, suggested_entity_name, alias_text, normalized_text, \
                    source, status, CAST(confidence AS DOUBLE) AS confidence, reason, reviewed_by, \
                    reviewed_time, create_time, update_time \
             FROM dw_entity_alias WHERE type_id = ?",
        )
        .bind(req.type_id)
        .fetch_all(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询已有别名失败: {}", e)))?;

        let mut known_texts: HashSet<String> = HashSet::new();
        let mut norm_to_entity: HashMap<String, (i64, String)> = HashMap::new();
        let mut entity_norms: Vec<(i64, String, String)> = Vec::new();

        for e in &entities {
            let n = normalize_entity_text(&e.canonical_name, Some(&rule));
            norm_to_entity
                .entry(n.clone())
                .or_insert_with(|| (e.id, e.canonical_name.clone()));
            entity_norms.push((e.id, e.canonical_name.clone(), n));
        }
        for a in &existing_aliases {
            // 任何已确认、待审或已驳回的原始值均跳过，不再重复推荐
            known_texts.insert(a.alias_text.clone());
            if a.status.eq_ignore_ascii_case("CONFIRMED") {
                if let Some(eid) = a.entity_id {
                    if let Some(ent) = entities.iter().find(|e| e.id == eid) {
                        norm_to_entity
                            .entry(a.normalized_text.clone())
                            .or_insert_with(|| (ent.id, ent.canonical_name.clone()));
                    }
                }
            }
        }

        let occs: Vec<DwEntityOccurrence> = sqlx::query_as(
            "SELECT o.id, o.binding_id, o.dataset_id, o.field_name, o.raw_value, o.normalized_text, o.row_count, o.last_scan_time \
             FROM dw_entity_occurrence o \
             INNER JOIN dw_entity_field_binding b ON b.id = o.binding_id \
             WHERE b.type_id = ? AND b.enabled = 1 \
             ORDER BY o.row_count DESC LIMIT 5000",
        )
        .bind(req.type_id)
        .fetch_all(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询扫描值失败: {}", e)))?;

        let mut unique_raws: Vec<(String, String)> = Vec::new();
        let mut seen_raw: HashSet<String> = HashSet::new();
        let mut skipped_existing = 0usize;

        for o in &occs {
            if !seen_raw.insert(o.raw_value.clone()) {
                continue;
            }
            if known_texts.contains(&o.raw_value) {
                skipped_existing += 1;
                continue;
            }
            let norm = normalize_entity_text(&o.raw_value, Some(&rule));
            unique_raws.push((o.raw_value.clone(), norm));
        }

        let mut rule_candidates = 0usize;
        let mut unmatched_for_ai: Vec<(String, String)> = Vec::new();

        for (raw, norm) in unique_raws {
            if let Some((eid, cname)) = norm_to_entity.get(&norm) {
                self.insert_candidate_alias(
                    req.type_id,
                    Some(*eid),
                    None,
                    &raw,
                    &norm,
                    "RULE",
                    0.95,
                    &format!("规范化文本与「{}」完全一致", cname),
                )
                .await?;
                known_texts.insert(raw);
                rule_candidates += 1;
                continue;
            }

            let mut best: Option<(i64, &str, f64)> = None;
            for (eid, cname, enorm) in &entity_norms {
                let sim = bigram_jaccard(&norm, enorm);
                if sim >= 0.60 && best.is_none_or(|(_, _, bs)| sim > bs) {
                    best = Some((*eid, cname.as_str(), sim));
                }
            }
            if let Some((eid, cname, sim)) = best {
                let conf = (sim * 1000.0).round() / 1000.0;
                self.insert_candidate_alias(
                    req.type_id,
                    Some(eid),
                    None,
                    &raw,
                    &norm,
                    "RULE",
                    conf,
                    &format!("字符 bigram 相似度 {:.2} 命中「{}」", conf, cname),
                )
                .await?;
                known_texts.insert(raw);
                rule_candidates += 1;
            } else {
                unmatched_for_ai.push((raw, norm));
            }
        }

        let mut ai_candidates = 0usize;
        let mut warnings: Vec<String> = Vec::new();
        if req.use_ai && !unmatched_for_ai.is_empty() {
            if self.cfg.ai_gateway_base_url.trim().is_empty() {
                warnings.push("未配置 aiGatewayBaseUrl，已跳过 AI 候选推荐".to_string());
            } else {
                let entity_name_to_id: HashMap<String, i64> = entities
                    .iter()
                    .map(|e| (e.canonical_name.clone(), e.id))
                    .collect();
                let entity_list: Vec<String> =
                    entities.iter().take(200).map(|e| e.canonical_name.clone()).collect();

                for chunk in unmatched_for_ai.chunks(100) {
                    match self
                        .request_ai_suggestions(&et.name, &entity_list, chunk)
                        .await
                    {
                        Ok(items) => {
                            let norm_lookup: HashMap<&str, &str> = chunk
                                .iter()
                                .map(|(r, n)| (r.as_str(), n.as_str()))
                                .collect();
                            for item in items {
                                let Some(raw) = item
                                    .get("raw")
                                    .and_then(Value::as_str)
                                    .filter(|s| !s.trim().is_empty())
                                else {
                                    continue;
                                };
                                if known_texts.contains(raw) {
                                    continue;
                                }
                                let Some(&norm) = norm_lookup.get(raw) else {
                                    continue;
                                };
                                let conf = item
                                    .get("confidence")
                                    .and_then(Value::as_f64)
                                    .unwrap_or(0.75)
                                    .clamp(0.0, 1.0);
                                let reason = item
                                    .get("reason")
                                    .and_then(Value::as_str)
                                    .unwrap_or("AI 语义实体对齐推荐");
                                let existing_name = item
                                    .get("entity")
                                    .and_then(Value::as_str)
                                    .map(str::trim)
                                    .filter(|s| !s.is_empty());
                                let new_name = item
                                    .get("new_entity")
                                    .or_else(|| item.get("newEntity"))
                                    .and_then(Value::as_str)
                                    .map(str::trim)
                                    .filter(|s| !s.is_empty());

                                if let Some(en) = existing_name {
                                    if let Some(&eid) = entity_name_to_id.get(en) {
                                        if self
                                            .insert_candidate_alias(
                                                req.type_id,
                                                Some(eid),
                                                None,
                                                raw,
                                                norm,
                                                "AI",
                                                conf,
                                                reason,
                                            )
                                            .await
                                            .is_ok()
                                        {
                                            known_texts.insert(raw.to_string());
                                            ai_candidates += 1;
                                        }
                                        continue;
                                    }
                                }
                                if let Some(nn) = new_name {
                                    if self
                                        .insert_candidate_alias(
                                            req.type_id,
                                            None,
                                            Some(nn),
                                            raw,
                                            norm,
                                            "AI",
                                            conf,
                                            reason,
                                        )
                                        .await
                                        .is_ok()
                                    {
                                        known_texts.insert(raw.to_string());
                                        ai_candidates += 1;
                                    }
                                }
                            }
                        }
                        Err(e) => {
                            warn!(type_id = req.type_id, error = %e, "AI 候选推荐批次调用失败，已跳过");
                            warnings.push(format!("AI 推荐调用失败: {}", e));
                        }
                    }
                }
            }
        }

        Ok(EntitySuggestResult {
            scanned_values: occs.len(),
            rule_candidates,
            ai_candidates,
            skipped_existing,
            warnings,
        })
    }

    #[allow(clippy::too_many_arguments)]
    async fn insert_candidate_alias(
        &self,
        type_id: i64,
        entity_id: Option<i64>,
        suggested_entity_name: Option<&str>,
        alias_text: &str,
        normalized_text: &str,
        source: &str,
        confidence: f64,
        reason: &str,
    ) -> Result<(), GatewayError> {
        sqlx::query(
            "INSERT INTO dw_entity_alias \
             (id, type_id, entity_id, suggested_entity_name, alias_text, normalized_text, source, status, confidence, reason) \
             VALUES (?, ?, ?, ?, ?, ?, ?, 'CANDIDATE', ?, ?)",
        )
        .bind(next_snowflake_id())
        .bind(type_id)
        .bind(entity_id)
        .bind(suggested_entity_name)
        .bind(alias_text)
        .bind(normalized_text)
        .bind(source)
        .bind(confidence)
        .bind(reason)
        .execute(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("写入候选别名失败: {}", e)))?;
        Ok(())
    }

    async fn request_ai_suggestions(
        &self,
        type_name: &str,
        existing_entities: &[String],
        raw_batch: &[(String, String)],
    ) -> Result<Vec<Value>, GatewayError> {
        let raws: Vec<&str> = raw_batch.iter().map(|(r, _)| r.as_str()).collect();
        let prompt = format!(
            "你是企业数据治理专家，正在做实体类型为「{}」的实体对齐。\
             请将下列待识别原始值归并到已有标准实体中，若确认是全新独立实体可填 new_entity（禁止把总公司与下属省市分公司误合并，如“国网总部”与“国网北京分公司”不是同一个实体）。\
             仅返回 JSON 数组：[{{\"raw\":\"原始值\",\"entity\":\"命中的已有标准实体名或null\",\"new_entity\":\"建议新建标准实体名或null\",\"confidence\":0.85,\"reason\":\"简要理由\"}}]。\n\
             已有标准实体：{}\n\
             待识别原始值：{}",
            type_name,
            serde_json::to_string(existing_entities).unwrap_or_else(|_| "[]".to_string()),
            serde_json::to_string(&raws).unwrap_or_else(|_| "[]".to_string()),
        );
        let url = format!(
            "{}/v1/chat/completions",
            self.cfg.ai_gateway_base_url.trim_end_matches('/')
        );
        let resp = self
            .http
            .post(&url)
            .header(HEADER_GATEWAY_VERIFIED, "1")
            .header(HEADER_INTERNAL_TOKEN, &self.internal_auth.internal_token)
            .json(&json!({
                "model": "default",
                "temperature": 0.1,
                "messages": [
                    { "role": "system", "content": "严格输出合法 JSON 数组，不要包含 Markdown 代码块或多余解释。" },
                    { "role": "user", "content": prompt }
                ]
            }))
            .send()
            .await
            .map_err(|e| GatewayError::Internal(format!("请求 AI 网关失败: {}", e)))?;

        if !resp.status().is_success() {
            return Err(GatewayError::Internal(format!(
                "AI 网关返回异常状态 {}",
                resp.status()
            )));
        }
        let body: Value = resp
            .json()
            .await
            .map_err(|e| GatewayError::Internal(format!("解析 AI 网关响应失败: {}", e)))?;
        let content = body
            .pointer("/choices/0/message/content")
            .and_then(Value::as_str)
            .unwrap_or("[]");
        let cleaned = content
            .trim()
            .trim_start_matches("```json")
            .trim_start_matches("```")
            .trim_end_matches("```")
            .trim();
        let parsed: Value = serde_json::from_str(cleaned)
            .map_err(|e| GatewayError::Internal(format!("AI 返回非合法 JSON: {}", e)))?;
        Ok(parsed.as_array().cloned().unwrap_or_default())
    }

    /// 构造三层实体对齐图谱（标准实体 ← 别名 ← 数据集.字段出现位置）。
    pub async fn get_graph(
        &self,
        req: EntityGraphReq,
    ) -> Result<EntityGraphResponse, GatewayError> {
        let entities: Vec<DwEntity> = if let Some(eid) = req.entity_id {
            vec![self.get_entity(eid).await?]
        } else {
            let mut qb: QueryBuilder<MySql> = QueryBuilder::new(
                "SELECT id, type_id, canonical_name, code, attributes, status, merged_into, create_by, create_time, update_time, deleted \
                 FROM dw_entity WHERE deleted = 0 AND status = 'ACTIVE'",
            );
            if let Some(tid) = req.type_id {
                qb.push(" AND type_id = ").push_bind(tid);
            }
            if let Some(like) = sql_like_contains(req.keyword.as_deref()) {
                qb.push(" AND canonical_name LIKE ")
                    .push_bind(like)
                    .push(" ESCAPE '\\\\'");
            }
            qb.push(" ORDER BY update_time DESC, id DESC LIMIT 30");
            qb.build_query_as()
                .fetch_all(&self.db)
                .await
                .map_err(|e| GatewayError::Internal(format!("查询图谱实体失败: {}", e)))?
        };

        if entities.is_empty() {
            return Ok(EntityGraphResponse {
                nodes: Vec::new(),
                edges: Vec::new(),
            });
        }

        let eids: Vec<i64> = entities.iter().map(|e| e.id).collect();
        let mut aq: QueryBuilder<MySql> = QueryBuilder::new(
            "SELECT id, type_id, entity_id, suggested_entity_name, alias_text, normalized_text, \
                    source, status, CAST(confidence AS DOUBLE) AS confidence, reason, reviewed_by, \
                    reviewed_time, create_time, update_time \
             FROM dw_entity_alias WHERE status IN ('CONFIRMED', 'CANDIDATE') AND entity_id IN (",
        );
        {
            let mut sep = aq.separated(", ");
            for id in &eids {
                sep.push_bind(*id);
            }
        }
        aq.push(") ORDER BY status ASC, id ASC LIMIT 500");
        let aliases: Vec<DwEntityAlias> = aq
            .build_query_as()
            .fetch_all(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("查询图谱别名失败: {}", e)))?;

        let depth = req.depth.unwrap_or(2).clamp(1, 3);
        let raw_values: Vec<String> = aliases
            .iter()
            .map(|a| a.alias_text.clone())
            .collect::<HashSet<_>>()
            .into_iter()
            .collect();
        let type_ids: Vec<i64> = entities
            .iter()
            .map(|e| e.type_id)
            .collect::<HashSet<_>>()
            .into_iter()
            .collect();

        let occurrences: Vec<DwEntityOccurrence> = if depth >= 2 && !raw_values.is_empty() {
            let mut oq: QueryBuilder<MySql> = QueryBuilder::new(
                "SELECT o.id, o.binding_id, o.dataset_id, o.field_name, o.raw_value, o.normalized_text, o.row_count, o.last_scan_time \
                 FROM dw_entity_occurrence o \
                 INNER JOIN dw_entity_field_binding b ON b.id = o.binding_id \
                 WHERE b.type_id IN (",
            );
            {
                let mut sep = oq.separated(", ");
                for tid in &type_ids {
                    sep.push_bind(*tid);
                }
            }
            oq.push(") AND o.raw_value IN (");
            {
                let mut sep = oq.separated(", ");
                for rv in &raw_values {
                    sep.push_bind(rv);
                }
            }
            oq.push(") ORDER BY o.row_count DESC LIMIT 500");
            oq.build_query_as()
                .fetch_all(&self.db)
                .await
                .unwrap_or_default()
        } else {
            Vec::new()
        };

        let ds_names = self.load_dataset_name_map().await;

        let mut nodes: Vec<EntityGraphNode> = Vec::new();
        let mut edges: Vec<EntityGraphEdge> = Vec::new();
        let mut seen_nodes: HashSet<String> = HashSet::new();

        for e in &entities {
            let nid = format!("entity:{}", e.id);
            if seen_nodes.insert(nid.clone()) {
                nodes.push(EntityGraphNode {
                    id: nid,
                    label: e.canonical_name.clone(),
                    category: "entity".to_string(),
                    meta: json!({
                        "entityId": e.id.to_string(),
                        "typeId": e.type_id.to_string(),
                        "code": e.code,
                        "status": e.status,
                    }),
                });
            }
        }

        // alias_text -> Vec<alias_node_id>
        let mut alias_nodes_by_text: HashMap<String, Vec<String>> = HashMap::new();
        for a in &aliases {
            let Some(eid) = a.entity_id else {
                continue;
            };
            let aid = format!("alias:{}", a.id);
            if seen_nodes.insert(aid.clone()) {
                nodes.push(EntityGraphNode {
                    id: aid.clone(),
                    label: a.alias_text.clone(),
                    category: if a.status == "CONFIRMED" {
                        "alias".to_string()
                    } else {
                        "candidate".to_string()
                    },
                    meta: json!({
                        "aliasId": a.id.to_string(),
                        "entityId": eid.to_string(),
                        "source": a.source,
                        "status": a.status,
                        "confidence": a.confidence,
                    }),
                });
            }
            alias_nodes_by_text
                .entry(a.alias_text.clone())
                .or_default()
                .push(aid.clone());
            edges.push(EntityGraphEdge {
                source: aid,
                target: format!("entity:{}", eid),
                relation: if a.status == "CONFIRMED" {
                    "ALIAS_OF".to_string()
                } else {
                    "CANDIDATE_OF".to_string()
                },
                dashed: a.status != "CONFIRMED",
                label: if a.status == "CONFIRMED" {
                    None
                } else {
                    a.confidence.map(|c| format!("{:.2}", c))
                },
            });
        }

        for o in occurrences {
            let ds_name = ds_names
                .get(&o.dataset_id)
                .cloned()
                .unwrap_or_else(|| format!("数据集#{}", o.dataset_id));
            let occ_nid = format!("field:{}:{}", o.dataset_id, o.field_name);
            if seen_nodes.insert(occ_nid.clone()) {
                nodes.push(EntityGraphNode {
                    id: occ_nid.clone(),
                    label: format!("{}.{}", ds_name, o.field_name),
                    category: "field".to_string(),
                    meta: json!({
                        "datasetId": o.dataset_id.to_string(),
                        "datasetName": ds_name,
                        "fieldName": o.field_name,
                    }),
                });
            }
            if let Some(aids) = alias_nodes_by_text.get(&o.raw_value) {
                for aid in aids {
                    edges.push(EntityGraphEdge {
                        source: occ_nid.clone(),
                        target: aid.clone(),
                        relation: "OCCURS_IN".to_string(),
                        dashed: false,
                        label: Some(format!("{} 行", o.row_count)),
                    });
                }
            }
        }

        Ok(EntityGraphResponse { nodes, edges })
    }

    pub async fn resolve_text(
        &self,
        req: EntityResolveReq,
    ) -> Result<Vec<EntityResolveCandidate>, GatewayError> {
        self.resolver
            .resolve_text(&req.text, req.type_code.as_deref(), req.dataset_id)
            .await
    }

    pub async fn list_changelog(
        &self,
        req: EntityChangelogReq,
    ) -> Result<Vec<DwEntityChangeLog>, GatewayError> {
        let limit = req.limit.unwrap_or(50).clamp(1, 200);
        let mut qb: QueryBuilder<MySql> = QueryBuilder::new(
            "SELECT id, action, target_type, target_id, before_json, after_json, operator, create_time \
             FROM dw_entity_change_log WHERE 1=1",
        );
        if let Some(tt) = req.target_type.as_deref() {
            qb.push(" AND target_type = ").push_bind(tt.to_uppercase());
        }
        if let Some(tid) = req.target_id {
            qb.push(" AND target_id = ").push_bind(tid);
        }
        qb.push(" ORDER BY create_time DESC, id DESC LIMIT ")
            .push_bind(limit);
        qb.build_query_as()
            .fetch_all(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("查询实体变更日志失败: {}", e)))
    }

    // ======================== Internal Helpers ========================

    async fn record_changelog<B: serde::Serialize, A: serde::Serialize>(
        &self,
        action: &str,
        target_type: &str,
        target_id: i64,
        before: Option<&B>,
        after: Option<&A>,
        operator: Option<&str>,
    ) {
        let before_str = before.and_then(|v| serde_json::to_string(v).ok());
        let after_str = after.and_then(|v| serde_json::to_string(v).ok());
        let _ = sqlx::query(
            "INSERT INTO dw_entity_change_log (id, action, target_type, target_id, before_json, after_json, operator) \
             VALUES (?, ?, ?, ?, ?, ?, ?)",
        )
        .bind(next_snowflake_id())
        .bind(action)
        .bind(target_type)
        .bind(target_id)
        .bind(before_str.as_deref())
        .bind(after_str.as_deref())
        .bind(operator)
        .execute(&self.db)
        .await;
    }

    async fn load_dataset_name_map(&self) -> HashMap<i64, String> {
        sqlx::query_as::<_, (i64, String)>(
            "SELECT id, name FROM dw_dataset_table WHERE COALESCE(deleted, 0) = 0",
        )
        .fetch_all(&self.db)
        .await
        .unwrap_or_default()
        .into_iter()
        .collect()
    }

    async fn load_entity_name_map(&self, ids: &[i64]) -> HashMap<i64, String> {
        if ids.is_empty() {
            return HashMap::new();
        }
        let mut qb: QueryBuilder<MySql> =
            QueryBuilder::new("SELECT id, canonical_name FROM dw_entity WHERE id IN (");
        {
            let mut sep = qb.separated(", ");
            for id in ids {
                sep.push_bind(*id);
            }
        }
        qb.push(")");
        qb.build_query_as::<(i64, String)>()
            .fetch_all(&self.db)
            .await
            .unwrap_or_default()
            .into_iter()
            .collect()
    }
}

fn value_to_json_str(v: &Value) -> String {
    match v {
        Value::String(s) => s.clone(),
        other => other.to_string(),
    }
}

fn map_dup_or_internal(e: sqlx::Error, conflict_msg: &str) -> GatewayError {
    let msg = e.to_string();
    if msg.contains("Duplicate entry") || msg.contains("1062") {
        GatewayError::Conflict(conflict_msg.to_string())
    } else {
        GatewayError::Internal(format!("数据库操作失败: {}", msg))
    }
}
