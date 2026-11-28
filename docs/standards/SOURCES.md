# 规范来源与项目适配

第一事实源是当前 AGENTS.md、根 POM、package.json 和正式质量决策。本批领域条款已获Bean明确批准，批准来源见本地记录；行业引用仅用于解释来源，不代表外部认证或条款符合性。

| 来源 | 用于 | 本轮核实情况 |
| --- | --- | --- |
| [Codex Subagents](https://learn.chatgpt.com/docs/agent-configuration/subagents.md) | 配置 schema、加载、委派与能力边界 | 官方手册 helper 报 current，已读 schema；name/description/developer_instructions 有效 |
| [Codex Hooks](https://learn.chatgpt.com/docs/agent-configuration/hooks.md) | 生命周期守卫与审批边界 | 官方本地手册已读；本项目实际阻断及用户白名单修改另有证据 |
| [WCAG 2.2](https://www.w3.org/TR/WCAG22/) | UI/响应式/键盘/可访问性草案参考 | 本轮 web 工具返回503，外部条文未重新核实，需正式评审前补核 |
| [OWASP ASVS](https://owasp.org/www-project-application-security-verification-standard/) | 安全检查领域覆盖 | 本轮外部条文未核实，不声称达到认证或特定级别 |
| [OpenAPI](https://spec.openapis.org/oas/latest.html) | API 契约组织参考 | 本轮外部条文未核实，不新增工具或公开文档路由 |

本地适配：健康接口严格200/UP；Java 多模块微服务/MyBatis；前端微前端工作区（web/apps/*）build/typecheck 以实际脚本为准；Snyk 门 PR 依赖、Trivy 门镜像；性能预算由具体需求批准。


