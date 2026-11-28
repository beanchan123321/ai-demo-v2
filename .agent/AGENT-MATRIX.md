# 执行单元与写域矩阵

状态 APPROVED；实际写权为用户授权、注册角色、任务具体文件、目录锁及机器策略的交集。每角色可提出任意领域规范改进，正文由唯一整合者处理。

| 角色 | 默认写域上限 | 工具 | 规范领域 |
| --- | --- | --- | --- |
| main_orchestrator | .agents/**<br>docs/agents/**<br>agents/**<br>docs/references/**<br>.agent/**<br>.codex/agents/**（单元配置，主控托管）<br>docs/standards/orchestration/**<br>docs/standards/*.json（目录级索引）<br>docs/standards/README.md<br>AGENTS.md | repository、agent-system、ones | orchestration、product、architecture、testing、documentation |
| product_manager | docs/prd/**<br>docs/product/**<br>docs/requirements/**（兼容）<br>docs/standards/product/** | repository、ones、agent-system | product |
| solution_architect | docs/architecture/**<br>docs/standards/architecture/**<br>docs/standards/database/**<br>docs/standards/api/** | repository、maven、agent-system | architecture、database、api、performance |
| ui_ux_designer | docs/design/**<br>docs/standards/ui-ux/**<br>docs/standards/design-system/**<br>docs/standards/interaction/**<br>docs/standards/responsive/** | repository、figma、playwright、agent-system | ui-ux、design-system、interaction、responsive |
| java_developer | api/**<br>common/**<br>gateway/**<br>pom.xml<br>docs/standards/backend/** | repository、maven、java-runtime、agent-system | backend、api、database、security |
| vue_developer | web/**<br>docs/standards/frontend/** | repository、npm、eslint、stylelint、playwright、figma、agent-system | frontend、design-system、interaction、responsive |
| code_reviewer | docs/review/**<br>docs/standards/testing/code-quality.md<br>docs/standards/testing/sonar-rules.md<br>docs/standards/testing/code-review.md<br>docs/standards/testing/quality-gates.md | repository、eslint、stylelint、maven、agent-system、sonar | testing、security、architecture |
| ai_test_engineer | quality/**<br>**/src/test/java/**/*IT.java<br>scripts/test/**<br>docs/testing/**<br>docs/standards/performance/**<br>docs/standards/testing/test-strategy.md<br>docs/standards/testing/test-cases.md<br>docs/standards/testing/unit-tests.md<br>docs/standards/testing/api-tests.md<br>docs/standards/testing/ui-automation.md<br>docs/standards/testing/regression-testing.md | repository、maven、playwright、newman、jmeter、agent-system | testing、performance、api、responsive |
| security_engineer | docs/security/**<br>security/**<br>docs/standards/security/** | repository、gitleaks、semgrep、snyk、trivy、maven、agent-system、sonar | security、api、database |
| devops_engineer | ops/docker/**<br>ops/grafana/**<br>ops/nginx/**<br>ops/prometheus/**<br>ops/seatunnel/**<br>ops/docker-compose.yml<br>ops/README.md<br>ops/.env.example<br>ops/.env<br>scripts/**<br>.github/workflows/**<br>docs/deployment/**<br>docs/standards/deployment/** | repository、maven、java-runtime、docker、prometheus、agent-system、sonar | deployment、security、performance |
| tech_writer | README.md<br>docs/guides/**<br>docs/changelog/**<br>docs/notes/**<br>docs/standards/documentation/** | repository、ones、agent-system | documentation |
| acceptance | docs/agents/acceptance/**<br>docs/standards/acceptance/** | repository、agent-system、playwright、newman、figma | acceptance、testing、ui-ux、interaction、responsive |
| data_engineer | docs/architecture/data/**<br>docs/standards/data-warehouse/**<br>docs/data/**<br>ops/mysql/**<br>ops/doris/**<br>docs/diagrams/** | repository、maven、agent-system | data-warehouse、database、architecture |

Code Quality与Acceptance保持被验源码只读，写报告、提案和获准产物；实际修复交原实现owner。公共配置、批准索引及受保护文件另设唯一写者，不从领域拥有权推定修改权。controller / independent_acceptance仅兼容别名。数据字典由 data_engineer 统一登记（Bean 2026-11-21 指定）。

