# 执行单元与写域矩阵

状态 APPROVED；实际写权为用户授权、注册角色、任务具体文件、目录锁及机器策略的交集。每角色可提出任意领域规范改进，正文由唯一整合者处理。

| 角色 | 默认写域上限 | 工具 | 规范领域 |
| --- | --- | --- | --- |
| main_orchestrator | docs/agents/**<br>agents/**<br>references/**<br>.agents/**<br>.codex/agents/**（单元配置，主控托管）<br>docs/standards/orchestration/**<br>docs/standards/*.json（目录级索引）<br>docs/standards/README.md<br>AGENTS.md（自做仅限QUICK，其余按SPEC-ROUTING-MATRIX派发） | repository、agent-system、jira、notion | orchestration、product、architecture、testing、documentation |
| product_manager | docs/requirements/**<br>docs/standards/product/** | repository、jira、agent-system | product |
| solution_architect | docs/architecture/**<br>docs/standards/architecture/**<br>docs/standards/database/**<br>docs/standards/api/** | repository、maven、agent-system | architecture、database、api、performance |
| ui_ux_designer | docs/design/**<br>docs/standards/ui-ux/**<br>docs/standards/design-system/**<br>docs/standards/interaction/**<br>docs/standards/responsive/** | repository、figma、playwright、agent-system | ui-ux、design-system、interaction、responsive |
| java_developer | src/main/java/**<br>src/main/resources/**<br>src/test/java/**<br>docs/standards/backend/** | repository、maven、java-runtime、agent-system | backend、api、database、security |
| vue_developer | frontend/**<br>src/**/*.vue<br>src/**/*.ts<br>src/**/*.tsx<br>src/**/*.css<br>src/**/*.scss<br>docs/standards/frontend/** | repository、npm、eslint、stylelint、playwright、figma、agent-system | frontend、design-system、interaction、responsive |
| code_reviewer | docs/reviews/**<br>docs/standards/testing/code-quality.md<br>docs/standards/testing/sonar-rules.md<br>docs/standards/testing/code-review.md<br>docs/standards/testing/quality-gates.md | repository、eslint、stylelint、maven、agent-system、sonar | testing、security、architecture |
| ai_test_engineer | quality/**<br>src/test/java/**/*IT.java<br>scripts/test/**<br>docs/testing/**<br>docs/standards/performance/**<br>docs/standards/testing/test-strategy.md<br>docs/standards/testing/test-cases.md<br>docs/standards/testing/unit-tests.md<br>docs/standards/testing/api-tests.md<br>docs/standards/testing/ui-automation.md<br>docs/standards/testing/regression-testing.md | repository、maven、playwright、newman、jmeter、agent-system | testing、performance、api、responsive |
| security_engineer | docs/security/**<br>security/**<br>docs/standards/security/** | repository、gitleaks、semgrep、snyk、trivy、maven、agent-system、sonar | security、api、database |
| devops_engineer | ops/**<br>scripts/**<br>.github/workflows/**<br>docs/deployment/**<br>docs/standards/deployment/** | repository、maven、java-runtime、docker、prometheus、agent-system、sonar | deployment、security、performance |
| tech_writer | README.md<br>docs/guides/**<br>docs/changelog/**<br>docs/notes/**<br>docs/standards/documentation/** | repository、notion、agent-system | documentation |
| acceptance | docs/agents/acceptance/**<br>docs/standards/acceptance/** | repository、agent-system、playwright、newman、figma | acceptance、testing、ui-ux、interaction、responsive |
| data_engineer | docs/architecture/data/**<br>docs/standards/data-warehouse/** | repository、maven、agent-system | data-warehouse、database、architecture |

Code Quality与Acceptance保持被验源码只读，写报告、提案和获准产物；实际修复交原实现owner。公共配置、批准索引及受保护文件另设唯一写者，不从领域拥有权推定修改权。controller / independent_acceptance仅兼容别名。数据字典由 data_engineer 统一登记（Bean 2026-11-21 指定）。

