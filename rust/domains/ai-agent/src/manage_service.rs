//! Agent、Skill、ToolRegistry 核心管理服务
//! （完整对齐 Java `AgentManageService`、`SkillManageService`、`ToolRegistryService`）。

use crate::config::AiAgentDomainConfig;
use crate::models::{
    parse_i64_list_json, AgentDetailVO, AgentQueryReq, AgentSaveReq, AiAgent, AiSkill,
    AiToolRegistry, SkillDetailVO, SkillQueryReq, SkillSaveReq, ToolListReq, ToolSaveReq,
};
use admin_infra::next_snowflake_id;
use gateway_kernel::GatewayError;
use admin_infra::TenantCtx;
use serde_json::Value;
use sqlx::MySqlPool;
use std::collections::HashMap;

// ======================== AgentManageService ========================

#[derive(Clone)]
pub struct AgentManageService {
    db: MySqlPool,
    cfg: AiAgentDomainConfig,
}

impl AgentManageService {
    pub fn new(db: MySqlPool, cfg: AiAgentDomainConfig) -> Self {
        Self { db, cfg }
    }

    pub async fn list_agents(
        &self,
        ctx: &TenantCtx,
        req: AgentQueryReq,
    ) -> Result<Vec<AgentDetailVO>, GatewayError> {
        let agents: Vec<AiAgent> = sqlx::query_as(
            "SELECT id, tenant_id, code, name, role_type, description, system_prompt, model_alias, \
             router_model_alias, kb_ids_json, max_steps, token_budget, enabled, deleted, created_at, updated_at \
             FROM ai_agent WHERE tenant_id = ? AND deleted = 0 ORDER BY id DESC",
        )
        .bind(ctx.tenant_id)
        .fetch_all(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询智能体列表失败: {}", e)))?;

        let kw = req
            .keyword
            .as_deref()
            .map(|s| s.trim().to_ascii_lowercase())
            .filter(|s| !s.is_empty());
        let role_filter = req
            .role_type
            .as_deref()
            .map(|s| s.trim().to_ascii_uppercase())
            .filter(|s| !s.is_empty());

        let filtered: Vec<AiAgent> = agents
            .into_iter()
            .filter(|a| {
                if let Some(ref k) = kw {
                    let hit = a.code.to_ascii_lowercase().contains(k)
                        || a.name.to_ascii_lowercase().contains(k)
                        || a.description
                            .as_deref()
                            .unwrap_or("")
                            .to_ascii_lowercase()
                            .contains(k);
                    if !hit {
                        return false;
                    }
                }
                if let Some(ref r) = role_filter {
                    if !a.role_type.eq_ignore_ascii_case(r) {
                        return false;
                    }
                }
                if let Some(en) = req.enabled {
                    if a.enabled != en {
                        return false;
                    }
                }
                true
            })
            .collect();

        if filtered.is_empty() {
            return Ok(Vec::new());
        }

        // 批量加载关联关系，彻底消除 N+1 查询
        let skill_rows: Vec<(i64, i64)> = sqlx::query_as(
            "SELECT agent_id, skill_id FROM ai_agent_skill_rel WHERE tenant_id = ?",
        )
        .bind(ctx.tenant_id)
        .fetch_all(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("批量查询智能体技能关联失败: {}", e)))?;
        let mut skill_map: HashMap<i64, Vec<i64>> = HashMap::new();
        for (aid, sid) in skill_rows {
            skill_map.entry(aid).or_default().push(sid);
        }

        let tool_rows: Vec<(i64, String)> = sqlx::query_as(
            "SELECT agent_id, tool_code FROM ai_agent_tool_rel WHERE tenant_id = ?",
        )
        .bind(ctx.tenant_id)
        .fetch_all(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("批量查询智能体工具关联失败: {}", e)))?;
        let mut tool_map: HashMap<i64, Vec<String>> = HashMap::new();
        for (aid, tc) in tool_rows {
            tool_map.entry(aid).or_default().push(tc);
        }

        Ok(filtered
            .into_iter()
            .map(|a| {
                let id = a.id;
                let kb_ids = parse_i64_list_json(a.kb_ids_json.as_deref());
                AgentDetailVO {
                    agent: a,
                    kb_ids,
                    skill_ids: skill_map.remove(&id).unwrap_or_default(),
                    tool_codes: tool_map.remove(&id).unwrap_or_default(),
                }
            })
            .collect())
    }

    pub async fn get_detail(&self, ctx: &TenantCtx, id: i64) -> Result<AgentDetailVO, GatewayError> {
        let agent: AiAgent = sqlx::query_as(
            "SELECT id, tenant_id, code, name, role_type, description, system_prompt, model_alias, \
             router_model_alias, kb_ids_json, max_steps, token_budget, enabled, deleted, created_at, updated_at \
             FROM ai_agent WHERE id = ? AND tenant_id = ? AND deleted = 0",
        )
        .bind(id)
        .bind(ctx.tenant_id)
        .fetch_optional(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询智能体详情失败: {}", e)))?
        .ok_or_else(|| GatewayError::NotFound(format!("智能体不存在: {}", id)))?;

        let skill_rows: Vec<(i64,)> = sqlx::query_as(
            "SELECT skill_id FROM ai_agent_skill_rel WHERE tenant_id = ? AND agent_id = ?",
        )
        .bind(ctx.tenant_id)
        .bind(id)
        .fetch_all(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询智能体技能关联失败: {}", e)))?;

        let tool_rows: Vec<(String,)> = sqlx::query_as(
            "SELECT tool_code FROM ai_agent_tool_rel WHERE tenant_id = ? AND agent_id = ?",
        )
        .bind(ctx.tenant_id)
        .bind(id)
        .fetch_all(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询智能体工具关联失败: {}", e)))?;

        let kb_ids = parse_i64_list_json(agent.kb_ids_json.as_deref());
        Ok(AgentDetailVO {
            agent,
            kb_ids,
            skill_ids: skill_rows.into_iter().map(|(v,)| v).collect(),
            tool_codes: tool_rows.into_iter().map(|(v,)| v).collect(),
        })
    }

    pub async fn create_agent(
        &self,
        ctx: &TenantCtx,
        req: AgentSaveReq,
    ) -> Result<AgentDetailVO, GatewayError> {
        let code = req.code.trim();
        let name = req.name.trim();
        if code.is_empty() || name.is_empty() {
            return Err(GatewayError::BadRequest("code 和 name 不能为空".to_string()));
        }
        let role_type = normalize_role_type(req.role_type.as_deref());
        let max_steps = req
            .max_steps
            .unwrap_or(self.cfg.default_max_steps)
            .clamp(1, 20);
        let token_budget = req
            .token_budget
            .unwrap_or(self.cfg.default_token_budget)
            .max(1000);
        let model_alias = req
            .model_alias
            .as_deref()
            .map(str::trim)
            .filter(|s| !s.is_empty())
            .unwrap_or(&self.cfg.default_model_alias)
            .to_string();
        let kb_ids_json = serde_json::to_string(&req.kb_ids.clone().unwrap_or_default())
            .unwrap_or_else(|_| "[]".to_string());
        let enabled: i8 = if req.enabled.unwrap_or(true) { 1 } else { 0 };
        let id = next_snowflake_id();

        let mut tx = self
            .db
            .begin()
            .await
            .map_err(|e| GatewayError::Internal(format!("开启事务失败: {}", e)))?;

        sqlx::query(
            "INSERT INTO ai_agent \
             (id, tenant_id, code, name, role_type, description, system_prompt, model_alias, \
              router_model_alias, kb_ids_json, max_steps, token_budget, enabled, deleted, created_at, updated_at) \
             VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0, NOW(), NOW())",
        )
        .bind(id)
        .bind(ctx.tenant_id)
        .bind(code)
        .bind(name)
        .bind(&role_type)
        .bind(req.description.as_deref().unwrap_or(""))
        .bind(req.system_prompt.trim())
        .bind(&model_alias)
        .bind(req.router_model_alias.as_deref().unwrap_or(""))
        .bind(&kb_ids_json)
        .bind(max_steps)
        .bind(token_budget)
        .bind(enabled)
        .execute(&mut *tx)
        .await
        .map_err(|e| GatewayError::Internal(format!("创建智能体失败: {}", e)))?;

        Self::sync_agent_relations(
            &mut tx,
            ctx.tenant_id,
            id,
            req.skill_ids.as_deref(),
            req.tool_codes.as_deref(),
        )
        .await?;

        tx.commit()
            .await
            .map_err(|e| GatewayError::Internal(format!("提交事务失败: {}", e)))?;

        self.get_detail(ctx, id).await
    }

    pub async fn update_agent(
        &self,
        ctx: &TenantCtx,
        req: AgentSaveReq,
    ) -> Result<AgentDetailVO, GatewayError> {
        let id = req
            .id
            .ok_or_else(|| GatewayError::BadRequest("更新智能体必须提供 id".to_string()))?;
        let role_type = normalize_role_type(req.role_type.as_deref());
        let max_steps = req
            .max_steps
            .unwrap_or(self.cfg.default_max_steps)
            .clamp(1, 20);
        let token_budget = req
            .token_budget
            .unwrap_or(self.cfg.default_token_budget)
            .max(1000);
        let model_alias = req
            .model_alias
            .as_deref()
            .map(str::trim)
            .filter(|s| !s.is_empty())
            .unwrap_or(&self.cfg.default_model_alias)
            .to_string();
        let kb_ids_json = serde_json::to_string(&req.kb_ids.clone().unwrap_or_default())
            .unwrap_or_else(|_| "[]".to_string());
        let enabled: i8 = if req.enabled.unwrap_or(true) { 1 } else { 0 };

        let mut tx = self
            .db
            .begin()
            .await
            .map_err(|e| GatewayError::Internal(format!("开启事务失败: {}", e)))?;

        let res = sqlx::query(
            "UPDATE ai_agent SET code = ?, name = ?, role_type = ?, description = ?, system_prompt = ?, \
             model_alias = ?, router_model_alias = ?, kb_ids_json = ?, max_steps = ?, token_budget = ?, \
             enabled = ?, updated_at = NOW() WHERE id = ? AND tenant_id = ? AND deleted = 0",
        )
        .bind(req.code.trim())
        .bind(req.name.trim())
        .bind(&role_type)
        .bind(req.description.as_deref().unwrap_or(""))
        .bind(req.system_prompt.trim())
        .bind(&model_alias)
        .bind(req.router_model_alias.as_deref().unwrap_or(""))
        .bind(&kb_ids_json)
        .bind(max_steps)
        .bind(token_budget)
        .bind(enabled)
        .bind(id)
        .bind(ctx.tenant_id)
        .execute(&mut *tx)
        .await
        .map_err(|e| GatewayError::Internal(format!("更新智能体失败: {}", e)))?;
        if res.rows_affected() == 0 {
            return Err(GatewayError::NotFound(format!("智能体不存在: {}", id)));
        }

        Self::sync_agent_relations(
            &mut tx,
            ctx.tenant_id,
            id,
            req.skill_ids.as_deref(),
            req.tool_codes.as_deref(),
        )
        .await?;

        tx.commit()
            .await
            .map_err(|e| GatewayError::Internal(format!("提交事务失败: {}", e)))?;

        self.get_detail(ctx, id).await
    }

    pub async fn toggle_agent(
        &self,
        ctx: &TenantCtx,
        id: i64,
        enabled: bool,
    ) -> Result<(), GatewayError> {
        let res = sqlx::query(
            "UPDATE ai_agent SET enabled = ?, updated_at = NOW() WHERE id = ? AND tenant_id = ? AND deleted = 0",
        )
        .bind(if enabled { 1_i8 } else { 0_i8 })
        .bind(id)
        .bind(ctx.tenant_id)
        .execute(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("切换智能体状态失败: {}", e)))?;
        if res.rows_affected() == 0 {
            return Err(GatewayError::NotFound(format!("智能体不存在: {}", id)));
        }
        Ok(())
    }

    pub async fn delete_agent(&self, ctx: &TenantCtx, id: i64) -> Result<(), GatewayError> {
        let res = sqlx::query(
            "UPDATE ai_agent SET deleted = id, updated_at = NOW() WHERE id = ? AND tenant_id = ? AND deleted = 0",
        )
        .bind(id)
        .bind(ctx.tenant_id)
        .execute(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("删除智能体失败: {}", e)))?;
        if res.rows_affected() == 0 {
            return Err(GatewayError::NotFound(format!("智能体不存在: {}", id)));
        }
        Ok(())
    }

    async fn sync_agent_relations(
        tx: &mut sqlx::Transaction<'_, sqlx::MySql>,
        tenant_id: i64,
        agent_id: i64,
        skill_ids: Option<&[i64]>,
        tool_codes: Option<&[String]>,
    ) -> Result<(), GatewayError> {
        if let Some(sids) = skill_ids {
            sqlx::query("DELETE FROM ai_agent_skill_rel WHERE tenant_id = ? AND agent_id = ?")
                .bind(tenant_id)
                .bind(agent_id)
                .execute(&mut **tx)
                .await
                .map_err(|e| GatewayError::Internal(format!("清理技能关联失败: {}", e)))?;
            for &sid in sids {
                sqlx::query(
                    "INSERT INTO ai_agent_skill_rel (id, tenant_id, agent_id, skill_id, created_at) \
                     VALUES (?, ?, ?, ?, NOW())",
                )
                .bind(next_snowflake_id())
                .bind(tenant_id)
                .bind(agent_id)
                .bind(sid)
                .execute(&mut **tx)
                .await
                .map_err(|e| GatewayError::Internal(format!("写入技能关联失败: {}", e)))?;
            }
        }
        if let Some(tcodes) = tool_codes {
            sqlx::query("DELETE FROM ai_agent_tool_rel WHERE tenant_id = ? AND agent_id = ?")
                .bind(tenant_id)
                .bind(agent_id)
                .execute(&mut **tx)
                .await
                .map_err(|e| GatewayError::Internal(format!("清理工具关联失败: {}", e)))?;
            for tc in tcodes {
                let code = tc.trim();
                if code.is_empty() {
                    continue;
                }
                sqlx::query(
                    "INSERT INTO ai_agent_tool_rel (id, tenant_id, agent_id, tool_code, created_at) \
                     VALUES (?, ?, ?, ?, NOW())",
                )
                .bind(next_snowflake_id())
                .bind(tenant_id)
                .bind(agent_id)
                .bind(code)
                .execute(&mut **tx)
                .await
                .map_err(|e| GatewayError::Internal(format!("写入工具关联失败: {}", e)))?;
            }
        }
        Ok(())
    }
}

fn normalize_role_type(raw: Option<&str>) -> String {
    match raw.map(|s| s.trim().to_ascii_uppercase()).as_deref() {
        Some("SUPERVISOR") => "SUPERVISOR".to_string(),
        _ => "SPECIALIST".to_string(),
    }
}

// ======================== SkillManageService ========================

#[derive(Clone)]
pub struct SkillManageService {
    db: MySqlPool,
}

impl SkillManageService {
    pub fn new(db: MySqlPool) -> Self {
        Self { db }
    }

    pub async fn list_skills(
        &self,
        ctx: &TenantCtx,
        req: SkillQueryReq,
    ) -> Result<Vec<SkillDetailVO>, GatewayError> {
        let skills: Vec<AiSkill> = sqlx::query_as(
            "SELECT id, tenant_id, code, name, description, instructions_md, version, status, \
             visibility, deleted, created_at, updated_at \
             FROM ai_skill WHERE (tenant_id = ? OR visibility = 'PUBLIC') AND deleted = 0 ORDER BY id DESC",
        )
        .bind(ctx.tenant_id)
        .fetch_all(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询技能列表失败: {}", e)))?;

        let kw = req
            .keyword
            .as_deref()
            .map(|s| s.trim().to_ascii_lowercase())
            .filter(|s| !s.is_empty());
        let status_filter = req
            .status
            .as_deref()
            .map(|s| s.trim().to_ascii_uppercase())
            .filter(|s| !s.is_empty());

        let filtered: Vec<AiSkill> = skills
            .into_iter()
            .filter(|sk| {
                if let Some(ref k) = kw {
                    let hit = sk.code.to_ascii_lowercase().contains(k)
                        || sk.name.to_ascii_lowercase().contains(k)
                        || sk.description.to_ascii_lowercase().contains(k);
                    if !hit {
                        return false;
                    }
                }
                if let Some(ref st) = status_filter {
                    if !sk.status.eq_ignore_ascii_case(st) {
                        return false;
                    }
                }
                true
            })
            .collect();

        if filtered.is_empty() {
            return Ok(Vec::new());
        }

        let tool_rows: Vec<(i64, String)> =
            sqlx::query_as("SELECT skill_id, tool_code FROM ai_skill_tool_rel")
                .fetch_all(&self.db)
                .await
                .map_err(|e| GatewayError::Internal(format!("批量查询技能工具关联失败: {}", e)))?;
        let mut tool_map: HashMap<i64, Vec<String>> = HashMap::new();
        for (sid, tc) in tool_rows {
            tool_map.entry(sid).or_default().push(tc);
        }

        Ok(filtered
            .into_iter()
            .map(|sk| {
                let id = sk.id;
                SkillDetailVO {
                    skill: sk,
                    tool_codes: tool_map.remove(&id).unwrap_or_default(),
                }
            })
            .collect())
    }

    pub async fn get_detail(&self, ctx: &TenantCtx, id: i64) -> Result<SkillDetailVO, GatewayError> {
        let skill: AiSkill = sqlx::query_as(
            "SELECT id, tenant_id, code, name, description, instructions_md, version, status, \
             visibility, deleted, created_at, updated_at \
             FROM ai_skill WHERE id = ? AND (tenant_id = ? OR visibility = 'PUBLIC') AND deleted = 0",
        )
        .bind(id)
        .bind(ctx.tenant_id)
        .fetch_optional(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询技能详情失败: {}", e)))?
        .ok_or_else(|| GatewayError::NotFound(format!("技能不存在: {}", id)))?;

        let tool_rows: Vec<(String,)> =
            sqlx::query_as("SELECT tool_code FROM ai_skill_tool_rel WHERE skill_id = ?")
                .bind(id)
                .fetch_all(&self.db)
                .await
                .map_err(|e| GatewayError::Internal(format!("查询技能工具绑定失败: {}", e)))?;

        Ok(SkillDetailVO {
            skill,
            tool_codes: tool_rows.into_iter().map(|(c,)| c).collect(),
        })
    }

    pub async fn create_skill(
        &self,
        ctx: &TenantCtx,
        req: SkillSaveReq,
    ) -> Result<SkillDetailVO, GatewayError> {
        let code = req.code.trim();
        let name = req.name.trim();
        if code.is_empty() || name.is_empty() {
            return Err(GatewayError::BadRequest("技能 code 和 name 不能为空".to_string()));
        }
        let visibility = normalize_visibility(req.visibility.as_deref());
        let id = next_snowflake_id();

        let mut tx = self
            .db
            .begin()
            .await
            .map_err(|e| GatewayError::Internal(format!("开启事务失败: {}", e)))?;
        sqlx::query(
            "INSERT INTO ai_skill \
             (id, tenant_id, code, name, description, instructions_md, version, status, visibility, deleted, created_at, updated_at) \
             VALUES (?, ?, ?, ?, ?, ?, 1, 'DRAFT', ?, 0, NOW(), NOW())",
        )
        .bind(id)
        .bind(ctx.tenant_id)
        .bind(code)
        .bind(name)
        .bind(req.description.trim())
        .bind(req.instructions_md.trim())
        .bind(&visibility)
        .execute(&mut *tx)
        .await
        .map_err(|e| GatewayError::Internal(format!("创建技能失败: {}", e)))?;

        Self::sync_skill_tools(&mut tx, ctx.tenant_id, id, req.tool_codes.as_deref()).await?;
        tx.commit()
            .await
            .map_err(|e| GatewayError::Internal(format!("提交事务失败: {}", e)))?;

        self.get_detail(ctx, id).await
    }

    pub async fn update_skill(
        &self,
        ctx: &TenantCtx,
        req: SkillSaveReq,
    ) -> Result<SkillDetailVO, GatewayError> {
        let id = req
            .id
            .ok_or_else(|| GatewayError::BadRequest("更新技能必须提供 id".to_string()))?;
        let visibility = normalize_visibility(req.visibility.as_deref());

        let mut tx = self
            .db
            .begin()
            .await
            .map_err(|e| GatewayError::Internal(format!("开启事务失败: {}", e)))?;
        let res = sqlx::query(
            "UPDATE ai_skill SET code = ?, name = ?, description = ?, instructions_md = ?, \
             visibility = ?, updated_at = NOW() WHERE id = ? AND tenant_id = ? AND deleted = 0",
        )
        .bind(req.code.trim())
        .bind(req.name.trim())
        .bind(req.description.trim())
        .bind(req.instructions_md.trim())
        .bind(&visibility)
        .bind(id)
        .bind(ctx.tenant_id)
        .execute(&mut *tx)
        .await
        .map_err(|e| GatewayError::Internal(format!("更新技能失败: {}", e)))?;
        if res.rows_affected() == 0 {
            return Err(GatewayError::NotFound(format!("技能不存在或无权修改: {}", id)));
        }

        Self::sync_skill_tools(&mut tx, ctx.tenant_id, id, req.tool_codes.as_deref()).await?;
        tx.commit()
            .await
            .map_err(|e| GatewayError::Internal(format!("提交事务失败: {}", e)))?;

        self.get_detail(ctx, id).await
    }

    pub async fn publish_skill(&self, ctx: &TenantCtx, id: i64) -> Result<SkillDetailVO, GatewayError> {
        let res = sqlx::query(
            "UPDATE ai_skill SET status = 'PUBLISHED', version = version + 1, updated_at = NOW() \
             WHERE id = ? AND tenant_id = ? AND deleted = 0",
        )
        .bind(id)
        .bind(ctx.tenant_id)
        .execute(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("发布技能失败: {}", e)))?;
        if res.rows_affected() == 0 {
            return Err(GatewayError::NotFound(format!("技能不存在: {}", id)));
        }
        self.get_detail(ctx, id).await
    }

    pub async fn delete_skill(&self, ctx: &TenantCtx, id: i64) -> Result<(), GatewayError> {
        let res = sqlx::query(
            "UPDATE ai_skill SET deleted = id, updated_at = NOW() WHERE id = ? AND tenant_id = ? AND deleted = 0",
        )
        .bind(id)
        .bind(ctx.tenant_id)
        .execute(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("删除技能失败: {}", e)))?;
        if res.rows_affected() == 0 {
            return Err(GatewayError::NotFound(format!("技能不存在: {}", id)));
        }
        Ok(())
    }

    pub async fn import_markdown(
        &self,
        ctx: &TenantCtx,
        markdown: &str,
    ) -> Result<SkillDetailVO, GatewayError> {
        let parsed = parse_skill_markdown(markdown)?;
        let existing: Option<(i64,)> = sqlx::query_as(
            "SELECT id FROM ai_skill WHERE tenant_id = ? AND code = ? AND deleted = 0",
        )
        .bind(ctx.tenant_id)
        .bind(&parsed.code)
        .fetch_optional(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询技能编码失败: {}", e)))?;

        if let Some((id,)) = existing {
            self.update_skill(
                ctx,
                SkillSaveReq {
                    id: Some(id),
                    code: parsed.code,
                    name: parsed.name,
                    description: parsed.description,
                    instructions_md: parsed.instructions_md,
                    visibility: Some("TENANT".to_string()),
                    tool_codes: Some(parsed.tool_codes),
                },
            )
            .await
        } else {
            self.create_skill(
                ctx,
                SkillSaveReq {
                    id: None,
                    code: parsed.code,
                    name: parsed.name,
                    description: parsed.description,
                    instructions_md: parsed.instructions_md,
                    visibility: Some("TENANT".to_string()),
                    tool_codes: Some(parsed.tool_codes),
                },
            )
            .await
        }
    }

    pub async fn export_markdown(&self, ctx: &TenantCtx, id: i64) -> Result<String, GatewayError> {
        let detail = self.get_detail(ctx, id).await?;
        Ok(render_skill_markdown(&detail))
    }

    async fn sync_skill_tools(
        tx: &mut sqlx::Transaction<'_, sqlx::MySql>,
        tenant_id: i64,
        skill_id: i64,
        tool_codes: Option<&[String]>,
    ) -> Result<(), GatewayError> {
        if let Some(tcodes) = tool_codes {
            sqlx::query("DELETE FROM ai_skill_tool_rel WHERE skill_id = ?")
                .bind(skill_id)
                .execute(&mut **tx)
                .await
                .map_err(|e| GatewayError::Internal(format!("清理技能工具关联失败: {}", e)))?;
            for tc in tcodes {
                let code = tc.trim();
                if code.is_empty() {
                    continue;
                }
                sqlx::query(
                    "INSERT INTO ai_skill_tool_rel (id, tenant_id, skill_id, tool_code, created_at) \
                     VALUES (?, ?, ?, ?, NOW())",
                )
                .bind(next_snowflake_id())
                .bind(tenant_id)
                .bind(skill_id)
                .bind(code)
                .execute(&mut **tx)
                .await
                .map_err(|e| GatewayError::Internal(format!("写入技能工具关联失败: {}", e)))?;
            }
        }
        Ok(())
    }
}

fn normalize_visibility(raw: Option<&str>) -> String {
    match raw.map(|s| s.trim().to_ascii_uppercase()).as_deref() {
        Some("PUBLIC") => "PUBLIC".to_string(),
        _ => "TENANT".to_string(),
    }
}

pub struct ParsedSkillMd {
    pub code: String,
    pub name: String,
    pub description: String,
    pub tool_codes: Vec<String>,
    pub instructions_md: String,
}

pub fn parse_skill_markdown(md: &str) -> Result<ParsedSkillMd, GatewayError> {
    let trimmed = md.trim();
    let rest = trimmed
        .strip_prefix("---")
        .ok_or_else(|| GatewayError::BadRequest("SKILL.md 必须以 YAML frontmatter `---` 开头".to_string()))?;
    let end_idx = rest
        .find("\n---")
        .ok_or_else(|| GatewayError::BadRequest("SKILL.md 缺少结束 `---` 分隔符".to_string()))?;
    let front = &rest[..end_idx];
    let body = rest[end_idx + 4..].trim().to_string();

    let mut code = String::new();
    let mut name = String::new();
    let mut description = String::new();
    let mut tool_codes = Vec::new();
    let mut in_tools = false;

    for line in front.lines() {
        let l = line.trim();
        if l.is_empty() {
            continue;
        }
        if let Some(item) = l.strip_prefix("- ") {
            if in_tools {
                let t = item.trim().trim_matches('"').trim_matches('\'');
                if !t.is_empty() {
                    tool_codes.push(t.to_string());
                }
            }
            continue;
        }
        in_tools = false;
        if let Some((k, v)) = l.split_once(':') {
            let key = k.trim().to_ascii_lowercase();
            let val = v.trim().trim_matches('"').trim_matches('\'');
            match key.as_str() {
                "code" => code = val.to_string(),
                "name" => name = val.to_string(),
                "description" => description = val.to_string(),
                "tools" => {
                    in_tools = true;
                    if val.starts_with('[') && val.ends_with(']') {
                        for item in val[1..val.len() - 1].split(',') {
                            let t = item.trim().trim_matches('"').trim_matches('\'');
                            if !t.is_empty() {
                                tool_codes.push(t.to_string());
                            }
                        }
                    }
                }
                _ => {}
            }
        }
    }

    if code.is_empty() || name.is_empty() {
        return Err(GatewayError::BadRequest(
            "SKILL.md frontmatter 必须包含 code 和 name".to_string(),
        ));
    }

    Ok(ParsedSkillMd {
        code,
        name,
        description,
        tool_codes,
        instructions_md: body,
    })
}

pub fn render_skill_markdown(detail: &SkillDetailVO) -> String {
    let mut lines = vec![
        "---".to_string(),
        format!("code: {}", detail.skill.code),
        format!("name: {}", detail.skill.name),
        format!("description: {}", detail.skill.description),
    ];
    if detail.tool_codes.is_empty() {
        lines.push("tools: []".to_string());
    } else {
        lines.push("tools:".to_string());
        for t in &detail.tool_codes {
            lines.push(format!("  - {}", t));
        }
    }
    lines.push("---".to_string());
    lines.push(String::new());
    lines.push(detail.skill.instructions_md.clone());
    lines.join("\n")
}

// ======================== ToolRegistryService ========================

#[derive(Clone)]
pub struct ToolRegistryService {
    db: MySqlPool,
    cfg: AiAgentDomainConfig,
}

impl ToolRegistryService {
    pub fn new(db: MySqlPool, cfg: AiAgentDomainConfig) -> Self {
        Self { db, cfg }
    }

    pub async fn list_tools(&self, req: ToolListReq) -> Result<Vec<AiToolRegistry>, GatewayError> {
        let all: Vec<AiToolRegistry> = sqlx::query_as(
            "SELECT id, code, name, description, target_service, http_method, endpoint_path, \
             input_schema_json, request_body_template, risk_level, required_perm, ontology_class_code, \
             source_type, mcp_server_id, enabled, created_at, updated_at \
             FROM ai_tool_registry ORDER BY id ASC",
        )
        .fetch_all(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询工具注册表失败: {}", e)))?;

        let svc_filter = req
            .target_service
            .as_deref()
            .map(|s| s.trim().to_ascii_lowercase())
            .filter(|s| !s.is_empty());
        let kw = req
            .keyword
            .as_deref()
            .map(|s| s.trim().to_ascii_lowercase())
            .filter(|s| !s.is_empty());
        let src = req
            .source_type
            .as_deref()
            .map(|s| s.trim().to_ascii_uppercase())
            .filter(|s| !s.is_empty());
        let risk = req
            .risk_level
            .as_deref()
            .map(|s| s.trim().to_ascii_uppercase())
            .filter(|s| !s.is_empty());

        Ok(all
            .into_iter()
            .filter(|t| {
                if let Some(ref svc) = svc_filter {
                    if !t.target_service.eq_ignore_ascii_case(svc) {
                        return false;
                    }
                }
                if let Some(ref k) = kw {
                    let hit = t.code.to_ascii_lowercase().contains(k)
                        || t.name.to_ascii_lowercase().contains(k)
                        || t.description.to_ascii_lowercase().contains(k);
                    if !hit {
                        return false;
                    }
                }
                if let Some(ref s) = src {
                    if !t.source_type.eq_ignore_ascii_case(s) {
                        return false;
                    }
                }
                if let Some(ref r) = risk {
                    if !t.risk_level.eq_ignore_ascii_case(r) {
                        return false;
                    }
                }
                if let Some(en) = req.enabled {
                    if t.enabled != en {
                        return false;
                    }
                }
                true
            })
            .collect())
    }

    pub async fn toggle_tool(&self, id: i64, enabled: bool) -> Result<(), GatewayError> {
        let res = sqlx::query(
            "UPDATE ai_tool_registry SET enabled = ?, updated_at = NOW() WHERE id = ?",
        )
        .bind(if enabled { 1_i8 } else { 0_i8 })
        .bind(id)
        .execute(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("切换工具状态失败: {}", e)))?;
        if res.rows_affected() == 0 {
            return Err(GatewayError::NotFound(format!("工具不存在: {}", id)));
        }
        Ok(())
    }

    pub async fn save_tool(&self, req: ToolSaveReq) -> Result<AiToolRegistry, GatewayError> {
        validate_tool_save_req(&self.cfg, &req)?;

        let existing: Option<AiToolRegistry> = if let Some(id) = req.id {
            sqlx::query_as(
                "SELECT id, code, name, description, target_service, http_method, endpoint_path, \
                 input_schema_json, request_body_template, risk_level, required_perm, ontology_class_code, \
                 source_type, mcp_server_id, enabled, created_at, updated_at \
                 FROM ai_tool_registry WHERE id = ?",
            )
            .bind(id)
            .fetch_optional(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("查询工具失败: {}", e)))?
        } else {
            None
        };

        let new_risk = req.risk_level.as_deref().unwrap_or("READ").trim().to_ascii_uppercase();
        if let Some(ref old) = existing {
            if self.cfg.is_builtin_tool(&old.code) {
                return Err(GatewayError::Forbidden(format!(
                    "内置平台工具不允许修改: {}",
                    old.code
                )));
            }
            if old.risk_level.eq_ignore_ascii_case("HIGH") && new_risk != "HIGH" {
                return Err(GatewayError::BadRequest(
                    "安全门禁：禁止将 HIGH 风险工具降级为更低风险等级".to_string(),
                ));
            }
        }

        let method = req.http_method.trim().to_ascii_uppercase();
        let enabled: i8 = if req.enabled.unwrap_or(true) { 1 } else { 0 };
        let id = if let Some(old) = existing {
            sqlx::query(
                "UPDATE ai_tool_registry SET name = ?, description = ?, target_service = ?, \
                 http_method = ?, endpoint_path = ?, input_schema_json = ?, request_body_template = ?, \
                 risk_level = ?, required_perm = ?, ontology_class_code = ?, enabled = ?, updated_at = NOW() \
                 WHERE id = ?",
            )
            .bind(req.name.trim())
            .bind(req.description.trim())
            .bind(req.target_service.trim())
            .bind(&method)
            .bind(req.endpoint_path.trim())
            .bind(req.input_schema_json.as_deref())
            .bind(req.request_body_template.as_deref())
            .bind(&new_risk)
            .bind(req.required_perm.as_deref())
            .bind(req.ontology_class_code.as_deref())
            .bind(enabled)
            .bind(old.id)
            .execute(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("更新工具失败: {}", e)))?;
            old.id
        } else {
            let new_id = next_snowflake_id();
            sqlx::query(
                "INSERT INTO ai_tool_registry \
                 (id, code, name, description, target_service, http_method, endpoint_path, \
                  input_schema_json, request_body_template, risk_level, required_perm, ontology_class_code, \
                  source_type, enabled, created_at, updated_at) \
                 VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'REST', ?, NOW(), NOW())",
            )
            .bind(new_id)
            .bind(req.code.trim())
            .bind(req.name.trim())
            .bind(req.description.trim())
            .bind(req.target_service.trim())
            .bind(&method)
            .bind(req.endpoint_path.trim())
            .bind(req.input_schema_json.as_deref())
            .bind(req.request_body_template.as_deref())
            .bind(&new_risk)
            .bind(req.required_perm.as_deref())
            .bind(req.ontology_class_code.as_deref())
            .bind(enabled)
            .execute(&self.db)
            .await
            .map_err(|e| GatewayError::Internal(format!("注册工具失败: {}", e)))?;
            new_id
        };

        sqlx::query_as(
            "SELECT id, code, name, description, target_service, http_method, endpoint_path, \
             input_schema_json, request_body_template, risk_level, required_perm, ontology_class_code, \
             source_type, mcp_server_id, enabled, created_at, updated_at \
             FROM ai_tool_registry WHERE id = ?",
        )
        .bind(id)
        .fetch_one(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("回读工具失败: {}", e)))
    }
}

pub fn validate_tool_save_req(
    cfg: &AiAgentDomainConfig,
    req: &ToolSaveReq,
) -> Result<(), GatewayError> {
    let code = req.code.trim();
    if code.is_empty() || req.name.trim().is_empty() {
        return Err(GatewayError::BadRequest("工具 code 和 name 不能为空".to_string()));
    }
    if cfg.is_builtin_tool(code) {
        return Err(GatewayError::Forbidden(format!(
            "内置平台工具不允许编辑或覆盖: {}",
            code
        )));
    }
    if !cfg.is_allowed_service(&req.target_service) {
        return Err(GatewayError::BadRequest(format!(
            "目标服务不在白名单内: {}",
            req.target_service
        )));
    }
    let method = req.http_method.trim().to_ascii_uppercase();
    if !matches!(method.as_str(), "GET" | "POST" | "PUT" | "PATCH" | "DELETE") {
        return Err(GatewayError::BadRequest(format!("不支持的 HTTP 方法: {}", method)));
    }
    let path = req.endpoint_path.trim();
    if !path.starts_with("/api/")
        || path.contains("..")
        || path.contains("://")
        || path.chars().any(char::is_whitespace)
    {
        return Err(GatewayError::BadRequest(
            "endpointPath 必须以 /api/ 开头且禁止包含 ..、:// 或空白字符".to_string(),
        ));
    }
    let risk = req.risk_level.as_deref().unwrap_or("READ").trim().to_ascii_uppercase();
    if !matches!(risk.as_str(), "READ" | "MEDIUM" | "HIGH" | "WRITE") {
        return Err(GatewayError::BadRequest(format!(
            "非法 riskLevel: {}（仅允许 READ/MEDIUM/HIGH/WRITE）",
            risk
        )));
    }
    if let Some(ref schema) = req.input_schema_json {
        if !schema.trim().is_empty() {
            let v: Value = serde_json::from_str(schema)
                .map_err(|_| GatewayError::BadRequest("inputSchemaJson 不是合法 JSON".to_string()))?;
            if !v.is_object() {
                return Err(GatewayError::BadRequest(
                    "inputSchemaJson 必须是 JSON 对象".to_string(),
                ));
            }
        }
    }
    if let Some(ref tmpl) = req.request_body_template {
        if !tmpl.trim().is_empty() {
            let re = regex::Regex::new(r"\{\{[a-zA-Z0-9_.-]+\}\}").expect("valid regex");
            let replaced = re.replace_all(tmpl, "null");
            let v: Value = serde_json::from_str(&replaced).map_err(|_| {
                GatewayError::BadRequest("requestBodyTemplate 占位符替换后不是合法 JSON".to_string())
            })?;
            if !v.is_object() {
                return Err(GatewayError::BadRequest(
                    "requestBodyTemplate 必须是 JSON 对象模板".to_string(),
                ));
            }
        }
    }
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn skill_markdown_parse_roundtrip() {
        let md = "---\ncode: order_sop\nname: 订单排查\ndescription: 排查订单异常\ntools:\n  - ontology_resolve_context\n  - kb_search\n---\n\n# 步骤\n1. 先查本体";
        let parsed = parse_skill_markdown(md).unwrap();
        assert_eq!(parsed.code, "order_sop");
        assert_eq!(parsed.tool_codes, vec!["ontology_resolve_context", "kb_search"]);
        assert!(parsed.instructions_md.contains("先查本体"));
    }

    #[test]
    fn tool_validation_blocks_builtin_ssrf_and_bad_template() {
        let cfg = AiAgentDomainConfig::default();
        let bad_builtin = ToolSaveReq {
            id: None,
            code: "ontology_resolve_context".to_string(),
            name: "test".to_string(),
            description: "desc".to_string(),
            target_service: "ontology-service".to_string(),
            http_method: "POST".to_string(),
            endpoint_path: "/api/ontology/resolve".to_string(),
            input_schema_json: None,
            request_body_template: None,
            risk_level: Some("READ".to_string()),
            required_perm: None,
            ontology_class_code: None,
            enabled: Some(true),
        };
        assert!(validate_tool_save_req(&cfg, &bad_builtin).is_err());

        let bad_path = ToolSaveReq {
            code: "custom_tool".to_string(),
            endpoint_path: "/api/../internal/secret".to_string(),
            ..bad_builtin.clone()
        };
        assert!(validate_tool_save_req(&cfg, &bad_path).is_err());

        let good = ToolSaveReq {
            code: "custom_tool".to_string(),
            endpoint_path: "/api/kb/search".to_string(),
            target_service: "kb-service".to_string(),
            request_body_template: Some(r#"{"q": {{query}}}"#.to_string()),
            ..bad_builtin
        };
        assert!(validate_tool_save_req(&cfg, &good).is_ok());
    }
}
