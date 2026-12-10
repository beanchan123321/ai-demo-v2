//! 工具治理一致性检查与自动对齐服务（等价于 Java `ToolGovernanceConsistencyService`）。
//! 在 `ai-core` 进程内直接读取 `ontology-hub::OntBindingService::list_actions`，零网络跳数完成对齐。

use crate::config::AiAgentDomainConfig;
use crate::models::{
    AiSkill, AiToolRegistry, GovernanceAlignResultVO, GovernanceIssue, GovernanceReportVO,
};
use admin_infra::next_snowflake_id;
use gateway_kernel::GatewayError;
use ontology_hub::auth::TenantCtx;
use ontology_hub::OntologyHubState;
use sqlx::MySqlPool;
use std::collections::{HashMap, HashSet};

#[derive(Clone)]
pub struct ToolGovernanceConsistencyService {
    db: MySqlPool,
    cfg: AiAgentDomainConfig,
    ontology: OntologyHubState,
}

impl ToolGovernanceConsistencyService {
    pub fn new(db: MySqlPool, cfg: AiAgentDomainConfig, ontology: OntologyHubState) -> Self {
        Self { db, cfg, ontology }
    }

    pub async fn report(&self, ctx: &TenantCtx) -> Result<GovernanceReportVO, GatewayError> {
        let actions = self.ontology.binding.list_actions(ctx, None).await?;
        let tools: Vec<AiToolRegistry> = sqlx::query_as(
            "SELECT id, code, name, description, target_service, http_method, endpoint_path, \
             input_schema_json, request_body_template, risk_level, required_perm, ontology_class_code, \
             source_type, mcp_server_id, enabled, created_at, updated_at FROM ai_tool_registry",
        )
        .fetch_all(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询工具注册表失败: {}", e)))?;
        let tool_map: HashMap<String, AiToolRegistry> =
            tools.into_iter().map(|t| (t.code.clone(), t)).collect();

        let skills: Vec<AiSkill> = sqlx::query_as(
            "SELECT id, tenant_id, code, name, description, instructions_md, version, status, \
             visibility, deleted, created_at, updated_at \
             FROM ai_skill WHERE (tenant_id = ? OR visibility = 'PUBLIC') AND deleted = 0",
        )
        .bind(ctx.tenant_id)
        .fetch_all(&self.db)
        .await
        .map_err(|e| GatewayError::Internal(format!("查询技能列表失败: {}", e)))?;
        let skill_map: HashMap<String, AiSkill> =
            skills.into_iter().map(|s| (s.code.clone(), s)).collect();

        let skill_tool_rows: Vec<(i64, String)> =
            sqlx::query_as("SELECT skill_id, tool_code FROM ai_skill_tool_rel")
                .fetch_all(&self.db)
                .await
                .map_err(|e| GatewayError::Internal(format!("查询技能工具绑定失败: {}", e)))?;
        let mut skill_tools: HashMap<i64, HashSet<String>> = HashMap::new();
        for (sid, tc) in skill_tool_rows {
            skill_tools.entry(sid).or_default().insert(tc);
        }

        let mut issues = Vec::new();
        let mut consistent_count = 0usize;

        for action in &actions {
            if action.enabled.unwrap_or(1) != 1 {
                continue;
            }
            let target_type = if action.target_type.trim().is_empty() {
                "TOOL".to_string()
            } else {
                action.target_type.trim().to_ascii_uppercase()
            };
            let target_code = action.target_code.trim();
            let mut action_has_issue = false;

            if target_type == "TOOL" {
                match tool_map.get(target_code) {
                    None => {
                        action_has_issue = true;
                        issues.push(GovernanceIssue {
                            action_code: action.action_code.clone(),
                            target_type: target_type.clone(),
                            target_code: target_code.to_string(),
                            issue_type: "MISSING_TOOL".to_string(),
                            message: format!("本体动作绑定的工具 `{}` 未在 ai_tool_registry 注册", target_code),
                            expected: Some(target_code.to_string()),
                            actual: None,
                        });
                    }
                    Some(tool) => {
                        let expected_risk = normalize_ontology_risk(action.risk_level.as_deref());
                        let actual_risk = tool.risk_level.trim().to_ascii_uppercase();
                        if !risk_equivalent(&expected_risk, &actual_risk) {
                            action_has_issue = true;
                            issues.push(GovernanceIssue {
                                action_code: action.action_code.clone(),
                                target_type: target_type.clone(),
                                target_code: target_code.to_string(),
                                issue_type: "RISK_MISMATCH".to_string(),
                                message: format!(
                                    "工具 `{}` 风险等级不一致（本体={}, 工具={}）",
                                    target_code, expected_risk, actual_risk
                                ),
                                expected: Some(expected_risk),
                                actual: Some(actual_risk),
                            });
                        }
                        let exp_perm = action
                            .required_perm_code
                            .as_deref()
                            .map(str::trim)
                            .unwrap_or("");
                        let act_perm = tool.required_perm.as_deref().map(str::trim).unwrap_or("");
                        if !exp_perm.is_empty() && exp_perm != act_perm {
                            action_has_issue = true;
                            issues.push(GovernanceIssue {
                                action_code: action.action_code.clone(),
                                target_type: target_type.clone(),
                                target_code: target_code.to_string(),
                                issue_type: "PERM_MISMATCH".to_string(),
                                message: format!(
                                    "工具 `{}` 权限码不一致（本体={}, 工具={}）",
                                    target_code, exp_perm, act_perm
                                ),
                                expected: Some(exp_perm.to_string()),
                                actual: Some(act_perm.to_string()),
                            });
                        }
                    }
                }
            } else if target_type == "SKILL" {
                match skill_map.get(target_code) {
                    None => {
                        action_has_issue = true;
                        issues.push(GovernanceIssue {
                            action_code: action.action_code.clone(),
                            target_type: target_type.clone(),
                            target_code: target_code.to_string(),
                            issue_type: "MISSING_SKILL".to_string(),
                            message: format!("本体动作绑定的技能 `{}` 不存在", target_code),
                            expected: Some(target_code.to_string()),
                            actual: None,
                        });
                    }
                    Some(skill) => {
                        if !skill.status.eq_ignore_ascii_case("PUBLISHED") {
                            action_has_issue = true;
                            issues.push(GovernanceIssue {
                                action_code: action.action_code.clone(),
                                target_type: target_type.clone(),
                                target_code: target_code.to_string(),
                                issue_type: "SKILL_NOT_PUBLISHED".to_string(),
                                message: format!("技能 `{}` 当前状态为 {}，未发布", target_code, skill.status),
                                expected: Some("PUBLISHED".to_string()),
                                actual: Some(skill.status.clone()),
                            });
                        }
                        let bound = skill_tools
                            .get(&skill.id)
                            .map(|s| s.contains(&self.cfg.skill_dispatch_tool_code))
                            .unwrap_or(false);
                        if !bound {
                            action_has_issue = true;
                            issues.push(GovernanceIssue {
                                action_code: action.action_code.clone(),
                                target_type: target_type.clone(),
                                target_code: target_code.to_string(),
                                issue_type: "SKILL_MISSING_DISPATCH_TOOL".to_string(),
                                message: format!(
                                    "技能 `{}` 未绑定标准派发工具 `{}`",
                                    target_code, self.cfg.skill_dispatch_tool_code
                                ),
                                expected: Some(self.cfg.skill_dispatch_tool_code.clone()),
                                actual: None,
                            });
                        }
                    }
                }
            }

            if !action_has_issue {
                consistent_count += 1;
            }
        }

        Ok(GovernanceReportVO {
            total_actions: actions.len(),
            consistent_count,
            issue_count: issues.len(),
            issues,
        })
    }

    /// 自动对齐 `TOOL` 类差异：同步 `risk_level`/`required_perm`，并为缺失工具写入禁用占位记录。
    pub async fn align(&self, ctx: &TenantCtx) -> Result<GovernanceAlignResultVO, GatewayError> {
        let actions = self.ontology.binding.list_actions(ctx, None).await?;
        let mut updated_tools = 0usize;
        let mut created_placeholders = 0usize;
        let mut skipped_issues = 0usize;
        let mut details = Vec::new();

        let mut tx = self
            .db
            .begin()
            .await
            .map_err(|e| GatewayError::Internal(format!("开启对齐事务失败: {}", e)))?;

        for action in actions {
            if action.enabled.unwrap_or(1) != 1 {
                continue;
            }
            let target_type = if action.target_type.trim().is_empty() {
                "TOOL".to_string()
            } else {
                action.target_type.trim().to_ascii_uppercase()
            };
            if target_type != "TOOL" {
                skipped_issues += 1;
                continue;
            }
            let target_code = action.target_code.trim();
            if target_code.is_empty() {
                skipped_issues += 1;
                continue;
            }
            let expected_risk = normalize_ontology_risk(action.risk_level.as_deref());
            let expected_perm = action
                .required_perm_code
                .as_deref()
                .map(str::trim)
                .filter(|s| !s.is_empty());

            let existing: Option<(i64, String, Option<String>)> = sqlx::query_as(
                "SELECT id, risk_level, required_perm FROM ai_tool_registry WHERE code = ?",
            )
            .bind(target_code)
            .fetch_optional(&mut *tx)
            .await
            .map_err(|e| GatewayError::Internal(format!("查询工具失败: {}", e)))?;

            if let Some((tid, cur_risk, cur_perm)) = existing {
                let need_risk = !risk_equivalent(&expected_risk, &cur_risk);
                let need_perm = expected_perm.is_some()
                    && expected_perm != cur_perm.as_deref().map(str::trim);
                if need_risk || need_perm {
                    sqlx::query(
                        "UPDATE ai_tool_registry SET risk_level = ?, required_perm = COALESCE(?, required_perm), \
                         updated_at = NOW() WHERE id = ?",
                    )
                    .bind(&expected_risk)
                    .bind(expected_perm)
                    .bind(tid)
                    .execute(&mut *tx)
                    .await
                    .map_err(|e| GatewayError::Internal(format!("对齐工具元数据失败: {}", e)))?;
                    updated_tools += 1;
                    details.push(format!("已对齐工具 `{}` 风险与权限", target_code));
                }
            } else {
                let svc = action
                    .target_service
                    .as_deref()
                    .unwrap_or("ontology-service")
                    .trim();
                let method = action.http_method.as_deref().unwrap_or("POST").trim();
                let path = action
                    .endpoint_path
                    .as_deref()
                    .unwrap_or("/api/ontology/actions/dispatch")
                    .trim();
                sqlx::query(
                    "INSERT INTO ai_tool_registry \
                     (id, code, name, description, target_service, http_method, endpoint_path, \
                      risk_level, required_perm, source_type, enabled, created_at, updated_at) \
                     VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, 'REST', 0, NOW(), NOW())",
                )
                .bind(next_snowflake_id())
                .bind(target_code)
                .bind(&action.action_name)
                .bind(action.description.as_deref().unwrap_or(&action.action_name))
                .bind(svc)
                .bind(method)
                .bind(path)
                .bind(&expected_risk)
                .bind(expected_perm)
                .execute(&mut *tx)
                .await
                .map_err(|e| GatewayError::Internal(format!("写入占位工具失败: {}", e)))?;
                created_placeholders += 1;
                details.push(format!("已为缺失工具 `{}` 创建禁用占位项", target_code));
            }
        }

        tx.commit()
            .await
            .map_err(|e| GatewayError::Internal(format!("提交对齐事务失败: {}", e)))?;

        Ok(GovernanceAlignResultVO {
            updated_tools,
            created_placeholders,
            skipped_issues,
            details,
        })
    }
}

pub fn normalize_ontology_risk(raw: Option<&str>) -> String {
    match raw.map(|s| s.trim().to_ascii_uppercase()).as_deref() {
        Some("LOW") | Some("READ") => "READ".to_string(),
        Some("MEDIUM") => "MEDIUM".to_string(),
        Some("HIGH") => "HIGH".to_string(),
        Some("WRITE") => "WRITE".to_string(),
        _ => "READ".to_string(),
    }
}

pub fn risk_equivalent(expected: &str, actual: &str) -> bool {
    let e = normalize_ontology_risk(Some(expected));
    let a = normalize_ontology_risk(Some(actual));
    e == a
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn risk_equivalence_treats_low_as_read() {
        assert!(risk_equivalent("LOW", "READ"));
        assert!(risk_equivalent("READ", "LOW"));
        assert!(!risk_equivalent("HIGH", "READ"));
    }
}
