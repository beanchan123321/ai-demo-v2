# 交付报告模板（9 节 + 23 项清单）

> **模板适用**：AI 代理与执行单元每次任务交付（对齐 SPEC-DELIVERY-ACCEPTANCE-01~08 与 SPEC-QUALITY-GATES-05~07）。**无证据不勾选；未全勾不得报"开发完成"（SPEC-DELIVERY-ACCEPTANCE-06/07）。**

---

**任务状态：** <开发完成，等待人工提交 / 部分完成，存在明确遗留事项 / 开发阻塞，需要用户决策>（命令状态、任务状态、审批状态三者分开记录，SPEC-DELIVERY-ACCEPTANCE-03）

**任务名称：** <名称>　**日期：** YYYY-MM-DD　**执行者：** <代理/人>

## 1. 需求完成情况

| 需求项 | 状态 | 说明 |
|---|---|---|

## 2. 文件变更清单

| 类型 | 文件 | 原因 |
|---|---|---|
| 新增/修改/删除 | <路径> | （分别记录 modified/new 与实际原因，含未跟踪文件；SPEC-DELIVERY-ACCEPTANCE-02） |

## 3. 技术实现说明

<核心逻辑/接口/数据结构；关键决策及理由（含用户拍板项）；引用设计文档>

## 4. 测试结果

| 命令（实际执行） | 结果 | 失败项及原因 | 覆盖率 |
|---|---|---|---|

## 5. 质量及安全结果

| 检查 | 结论 | 证据（日志/报告路径） |
|---|---|---|
| SonarQube / Stylelint / ESLint / Snyk 依赖 / Trivy 镜像 / 安全编码 | | |

## 6. 文档更新情况

<更新的文档+SQL 清单；按 SPEC-DOCUMENTATION-SYNC-01 识别受影响文档并记录同步结论；未同步项显式披露>

## 7. 遗留问题

<现有问题 / 本次引入 / 环境缺口与下一步（SPEC-DELIVERY-ACCEPTANCE-07）；未执行项不得制造完成保证>

## 8. Git 状态

git status 摘要：<变更/未跟踪清单>；git diff --check：<结论>；无关文件/密钥检查：<结论>；未执行 Git 提交/推送时明确声明（SPEC-DELIVERY-ACCEPTANCE-08）

## 9. 人工提交说明

- [ ] 代码未自动 Commit/Push，全部变更保留工作区等待人工提交（有授权的 Git 写操作按仓库授权记录执行并在此注明）
- <待人工执行项：SQL、Nacos 变更发布、发版步骤、口令轮换等>

---

## 附：23 项强制检查清单（进度 N/23）

> 每项三态必选：已完成 / 不适用（说明） / 未完成（说明）；必须附证据（命令+关键输出）。工具缺失或未执行记为未完成或 N/A 并说明，不得计入通过（SPEC-QUALITY-GATES-05）。

**1 需求与设计**
- [ ] 1.1 需求分析及验收标准完成（AC 用稳定 ID、三要素、正常/异常分开编号，SPEC-ACCEPTANCE-CRITERIA-01/02）
- [ ] 1.2 修改影响范围分析完成（读 diff 与调用方、含风险结论，SPEC-CODE-QUALITY-01）
- [ ] 1.3 影响分析证据完成（影响图或文本检索复核记录，UNKNOWN 项已复核）
- [ ] 1.4 技术方案及修改清单完成

**2 开发实现**
- [ ] 2.1 后端业务逻辑全部实现（分层与事务边界对齐 SPEC-SPRING-BOOT-DEVELOPMENT / SPEC-TRANSACTIONS）
- [ ] 2.2 前端页面及交互全部实现（取数视图加载/空/异常三态，SPEC-INTERACTION-STATE-FEEDBACK-01）
- [ ] 2.3 数据库及配置变更完成（SQL 正向+回滚 + 配置项说明，SPEC-DBA-OPERATIONS-07/09 与 SPEC-ENVIRONMENT-CONFIG-02）
- [ ] 2.4 异常处理、权限和日志完成（SPEC-EXCEPTIONS-AND-LOGGING、SPEC-AUTHORIZATION-01、SPEC-OBSERVABILITY-OPERATIONS-02）
- [ ] 2.5 无占位代码、无虚假 Mock（全文检索 TODO/占位/固定返回值自证）

**3 测试验证**
- [ ] 3.1 Java 编译及单元测试通过（Maven verify：Surefire 发现数 + JaCoCo 报告 + SBOM 产物，SPEC-QUALITY-GATES-02；覆盖率下限 1%）
- [ ] 3.2 前端类型/静态检查及构建通过（ESLint 零警告 + npm run lint:css + build，SPEC-QUALITY-GATES-03、SPEC-CSS-02）
- [ ] 3.3 前后端集成测试完成（接口实际调用或集成测试结果，SPEC-API-TESTS）
- [ ] 3.4 必要的回归测试完成（范围来自影响图与共享依赖，SPEC-REGRESSION-TESTING-02）
- [ ] 3.5 JaCoCo 覆盖率报告生成（门禁阈值 1%，实际值与结果记录）

**4 质量与安全**
- [ ] 4.1 SonarQube 检查完成（模块路径扫描结论，SPEC-CODE-QUALITY-03）
- [ ] 4.2 Snyk 依赖扫描完成（PR 阈值 high，新增高危漏洞处置，SPEC-DEPENDENCY-SECURITY-02）
- [ ] 4.3 Trivy 镜像扫描完成（CRITICAL,HIGH，ignore-unfixed）+ CycloneDX SBOM 真实产物（SPEC-DEPENDENCY-SECURITY-02/03）
- [ ] 4.4 发现的问题已修复或明确披露（逐条：已修 / 不修原因与风险，SPEC-CODE-QUALITY-08）

**5 交付与人工提交**
- [ ] 5.1 API、数据库及技术文档更新（含规范/索引影响判断，SPEC-DOCUMENTATION-SYNC-01/07）
- [ ] 5.2 变更清单更新（本报告第 2/6 节替代 CHANGELOG 并说明）
- [ ] 5.3 Git Diff 和工作区检查完成（status / diff / diff --check / 未跟踪 / 无密钥）
- [ ] 5.4 最终交付报告生成（9 节结构，逐 AC 映射证据，SPEC-DELIVERY-ACCEPTANCE-01）
- [ ] 5.5 未获授权不做 Commit/Push，等待人工提交或按授权记录执行

