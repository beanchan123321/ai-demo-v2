# 规范资产总目录

按用户明确清单交付13个规划对象、79项独立完整规范，共660条可核验规则（ADV-12 原批 59 项/472 条 + 2026-11-21 扩展 6 项/72 条 + 数据字典治理 1 项/8 条 + 设计缺口收编 3 项/20 条 + 路由矩阵治理 1 项/4 条 + 任务管理受托人 1 条 + 全员任务追踪（Jira / Notion-first）1 条 + v1 吸收第二轮 9 项/57 条 + DW/ISF 增补 3 条 + 建单先检查 1 条 + 全流程Jira / Notion监管 2 条 + 系统管理页面视觉修正 7 条 + 日志管理整页骨架 1 条 + Figma 设计规范对齐 6 条 + Phase 0 硬门禁 1 条 + Phase 0 层级绑定 1 条）。每项有9节、输入输出、步骤、正反例、失败/例外、工具、验证与证据。79项细则与18份领域总则均为APPROVED，已由Bean明确批准并要求立即生效；批准来源与具体内容SHA256见[批准记录](../agents/approvals/ADV-12-approved.json)。根技术配置与既有正式质量决策继续适用。

## 01 Main Orchestrator（6项）

- [Agent 调度规范](orchestration/agent-dispatch.md) · SPEC-AGENT-DISPATCH
- [路由矩阵规范](orchestration/routing-matrix.md) · SPEC-ROUTING-MATRIX
- [任务管理规范](orchestration/task-management.md) · SPEC-TASK-MANAGEMENT
- [工作流规范](orchestration/workflow-management.md) · SPEC-WORKFLOW-MANAGEMENT
- [交付验收规范](orchestration/delivery-acceptance.md) · SPEC-DELIVERY-ACCEPTANCE
- [发布与配置管理规范](orchestration/release-config-management.md) · SPEC-RELEASE-CONFIG-MANAGEMENT

## 02 Requirements（6项）

- [产品需求规范](product/product-requirements.md) · SPEC-PRODUCT-REQUIREMENTS
- [业务流程规范](product/business-process.md) · SPEC-BUSINESS-PROCESS
- [用户故事规范](product/user-stories.md) · SPEC-USER-STORIES
- [验收标准规范](product/acceptance-criteria.md) · SPEC-ACCEPTANCE-CRITERIA
- [业务分析规范](product/business-analysis.md) · SPEC-BUSINESS-ANALYSIS
- [领域建模规范](product/domain-modeling.md) · SPEC-DOMAIN-MODELING

## 03 Architecture（6项）

- [系统架构规范](architecture/system-architecture.md) · SPEC-SYSTEM-ARCHITECTURE
- [技术选型规范](architecture/technology-selection.md) · SPEC-TECHNOLOGY-SELECTION
- [API 设计规范](api/api-design.md) · SPEC-API-DESIGN
- [数据库规范](database/database-design.md) · SPEC-DATABASE-DESIGN

- [数据库运维规范](database/dba-operations.md) · SPEC-DBA-OPERATIONS
- [架构集成与演进治理规范](architecture/arch-integration-governance.md) · SPEC-ARCH-INTEGRATION-GOVERNANCE

## 04 Design（12项）
- [UI 视觉规范](ui-ux/ui-visual.md) · SPEC-UI-VISUAL
- [UX 设计规范](ui-ux/ux-design.md) · SPEC-UX-DESIGN
- [Figma 交付规范](ui-ux/figma-delivery.md) · SPEC-FIGMA-DELIVERY
- [Design Tokens](design-system/design-tokens.md) · SPEC-DESIGN-TOKENS
- [组件库规范](design-system/component-library.md) · SPEC-COMPONENT-LIBRARY
- [交互规范](interaction/interaction-design.md) · SPEC-INTERACTION-DESIGN
- [响应式规范](responsive/responsive-design.md) · SPEC-RESPONSIVE-DESIGN
- [交互状态与反馈规范](interaction/state-feedback.md) · SPEC-INTERACTION-STATE-FEEDBACK
- [页面布局模式规范](ui-ux/page-patterns.md) · SPEC-UI-PAGE-PATTERNS
- [数据表格规范](ui-ux/table.md) · SPEC-UI-TABLE
- [可访问性底线规范](ui-ux/accessibility.md) · SPEC-UI-ACCESSIBILITY
- [图表设计规范](design-system/design-charting.md) · SPEC-DESIGN-CHARTING

## 05 Backend（5项）

- [Java 编码规范](backend/java-coding.md) · SPEC-JAVA-CODING
- [Spring Boot 开发规范](backend/spring-boot-development.md) · SPEC-SPRING-BOOT-DEVELOPMENT
- [数据访问规范](backend/data-access.md) · SPEC-DATA-ACCESS
- [事务规范](backend/transactions.md) · SPEC-TRANSACTIONS
- [异常和日志规范](backend/exceptions-and-logging.md) · SPEC-EXCEPTIONS-AND-LOGGING

## 06 Frontend（6项）

- [Vue 开发规范](frontend/vue-development.md) · SPEC-VUE-DEVELOPMENT
- [TypeScript 规范](frontend/typescript.md) · SPEC-TYPESCRIPT
- [组件规范](frontend/frontend-components.md) · SPEC-FRONTEND-COMPONENTS
- [CSS 规范](frontend/css.md) · SPEC-CSS
- [API 请求规范](frontend/api-requests.md) · SPEC-API-REQUESTS
- [移动端开发规范](frontend/mobile-development.md) · SPEC-MOBILE-DEVELOPMENT

## 07 Code Quality（4项）

- [代码质量规范](testing/code-quality.md) · SPEC-CODE-QUALITY
- [Sonar 规则规范](testing/sonar-rules.md) · SPEC-SONAR-RULES
- [Code Review 规范](testing/code-review.md) · SPEC-CODE-REVIEW
- [质量门禁规范](testing/quality-gates.md) · SPEC-QUALITY-GATES

## 08 AI Test（7项）

- [测试策略规范](testing/test-strategy.md) · SPEC-TEST-STRATEGY
- [测试用例规范](testing/test-cases.md) · SPEC-TEST-CASES
- [单元测试规范](testing/unit-tests.md) · SPEC-UNIT-TESTS
- [API 测试规范](testing/api-tests.md) · SPEC-API-TESTS
- [UI 自动化规范](testing/ui-automation.md) · SPEC-UI-AUTOMATION
- [回归测试规范](testing/regression-testing.md) · SPEC-REGRESSION-TESTING
- [性能测试规范](performance/performance-testing.md) · SPEC-PERFORMANCE-TESTING

## 09 Security（9项）

- [安全开发规范](security/secure-development.md) · SPEC-SECURE-DEVELOPMENT
- [权限规范](security/authorization.md) · SPEC-AUTHORIZATION
- [数据安全规范](security/data-security.md) · SPEC-DATA-SECURITY
- [依赖安全规范](security/dependency-security.md) · SPEC-DEPENDENCY-SECURITY
- [安全测试规范](security/security-testing.md) · SPEC-SECURITY-TESTING
- [代码开发安全规范](security/code-security.md) · SPEC-CODE-SECURITY
- [项目安全规范](security/project-security.md) · SPEC-PROJECT-SECURITY
- [安全治理规范](security/security-governance.md) · SPEC-SECURITY-GOVERNANCE
- [权限工程规范](security/rbac-engineering.md) · SPEC-RBAC-ENGINEERING

## 10 DevOps（6项）

- [Docker 规范](deployment/docker.md) · SPEC-DOCKER
- [部署规范](deployment/deployment.md) · SPEC-DEPLOYMENT
- [环境配置规范](deployment/environment-config.md) · SPEC-ENVIRONMENT-CONFIG
- [监控日志规范](deployment/monitoring-logging.md) · SPEC-MONITORING-LOGGING
- [备份恢复规范](deployment/backup-restore.md) · SPEC-BACKUP-RESTORE
- [可观测与事件运维规范](deployment/observability-operations.md) · SPEC-OBSERVABILITY-OPERATIONS

## 11 Documentation（5项）

- [文档结构规范](documentation/documentation-structure.md) · SPEC-DOCUMENTATION-STRUCTURE
- [文档编写规范](documentation/documentation-writing.md) · SPEC-DOCUMENTATION-WRITING
- [文档版本规范](documentation/documentation-versioning.md) · SPEC-DOCUMENTATION-VERSIONING
- [文档同步规范](documentation/documentation-sync.md) · SPEC-DOCUMENTATION-SYNC
- [接口文档与发布说明规范](documentation/api-doc-release-notes.md) · SPEC-API-DOC-RELEASE-NOTES

## 12 Acceptance（5项）

- [UI 验收规范](acceptance/ui-acceptance.md) · SPEC-UI-ACCEPTANCE
- [视觉一致性规范](acceptance/visual-consistency.md) · SPEC-VISUAL-CONSISTENCY
- [交互验收规范](acceptance/interaction-acceptance.md) · SPEC-INTERACTION-ACCEPTANCE
- [响应式验收规范](acceptance/responsive-acceptance.md) · SPEC-RESPONSIVE-ACCEPTANCE
- [缺陷复测规范](acceptance/defect-retest.md) · SPEC-DEFECT-RETEST

## 13 Data Engineer（2项）

- [数据仓库与 BI 规范](data-warehouse/data-warehouse.md) · SPEC-DATA-WAREHOUSE
- [数据字典登记规范](data-warehouse/data-dictionary.md) · SPEC-DATA-DICTIONARY

## 领域总则及执行入口

原定15领域全部保留，另补主控调度与独立验收目录；性能为独立领域总则，不计入细则重复凑数；2026-11-21 新增 data-warehouse 领域（Data Engineer）。

- [产品与需求总则](product/STANDARD.md)
- [系统架构总则](architecture/STANDARD.md)
- [Java 后端总则](backend/STANDARD.md)
- [Vue 前端总则](frontend/STANDARD.md)
- [数据库总则](database/STANDARD.md)
- [接口总则](api/STANDARD.md)
- [UI/UX总则](ui-ux/STANDARD.md)
- [设计系统总则](design-system/STANDARD.md)
- [交互总则](interaction/STANDARD.md)
- [响应式总则](responsive/STANDARD.md)
- [测试总则](testing/STANDARD.md)
- [安全总则](security/STANDARD.md)
- [性能总则](performance/STANDARD.md)
- [部署运维总则](deployment/STANDARD.md)
- [文档总则](documentation/STANDARD.md)
- [主控调度总则](orchestration/STANDARD.md)
- [独立验收总则](acceptance/STANDARD.md)

[机器明细catalog.json](catalog.json) / [领域索引index.json](index.json) / [生命周期](LIFECYCLE.md) / [来源与核验限制](SOURCES.md) / [Agent手册](../../agents/README.md) / [12项Workflow](../workflows/README.md)。

校验：py -3 .agent/tools/verify_agents.py。本次批准已到位；结构/引用校验仅证明设计文件一致，不代表业务、UI、安全或性能实测通过。


每份规范包括：目的与适用范围、适用技术栈、设计原则、强制要求、推荐做法、禁止事项、实施正反例、工具检查与验收标准、版本记录。规则ID可追踪，所有角色可提出跨域改进，批准流程见生命周期。

