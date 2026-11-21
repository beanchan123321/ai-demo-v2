# v1 docs 吸收评估与规范提案（ADV-12 延续）

结论先行：v1 docs 是条款化规范与事故沉淀的结合体，质量高于一般项目文档；v2 现有 59 份细则覆盖了方法论骨架，但在交互状态反馈、数据库运维、数据仓库/BI、可观测事件运维四个方向存在真实空洞。本轮产出 4 份 DRAFT 提案补洞，另有 3 个 C 级候选待决。按 Bean 2026-11-20 口径，Doris/BI/数仓是 v2 后期规划，相关 v1 资产按「待迁移」处理，优先级最高。

## 1. 迁移原则

1. 只提案不直改：v2 已批准规范由批准记录绑定内容摘要，实质修改必须走 DRAFT → REVIEW → Bean 批准；新增领域规范也走同一流程。
2. 剥离环境绑定：v1 条款中的 26/29 服务器、EasyVQD、Doris 静态 IP、具体业务表名与脚本路径不迁移；可迁移的工程规则、事故模式与红线全部保留，事故背景压缩为一句话注记。
3. 按 v2 九项结构重写：目的范围 / 事实源 / 设计原则 / 规则表（规则ID、级别、执行要求、核验方法）/ 实施步骤 / 禁止例外 / 正反例 / 验证交付 / 版本维护。
4. 领域归属按 registry 判定：数据仓库为全新领域（建议新 Agent data_engineer，见第 4 节）；数据库运维并入 database（owner solution_architect）；交互状态并入 interaction（ui_ux_designer）；可观测运维并入 deployment（devops_engineer）。

## 2. v1 分区去向判定

| v1 分区 | 价值 | 判定 | 去向 |
| --- | --- | --- | --- |
| 03-interaction（10 份） | A：STA 三态与加载分层、PRG 快慢分离与语义文案、UXP 完成反馈真实性 | 吸收 | 提案 SC-001 |
| 12-dba（4 份） | A：DBM 建模、DBT 索引与 EXPLAIN 红线、DBC 锁治理、DBH 备份恢复 | 吸收 | 提案 SC-002 |
| 06-data-ai（5 份） | A（按 Bean 口径）：DE 四层数仓与指标口径、SYN 同步幂等、DGO 分类分级与 BI 出口 | 吸收 | 提案 SC-003 |
| 04-frontend/BI_EDITOR | A（同上）：渲染、配置、查看三处同步与受控债务纪律 | 吸收 | 提案 SC-003（DW-13） |
| 03-interaction/DATA_VIZ | A：BI 筛选联动、分享边界、轮询不打扰 | 吸收 | SC-003（DW-12）与 SC-001（ISF-07） |
| 08-devops/MONITORING 与 INCIDENT | B：健康端点、审计日志、水位联动、止血到复盘、证据先行、模式库 | 吸收 | 提案 SC-004 |
| 14-sre-and-resilience（2 份） | B：静态依赖钉位、宿主机韧性、SLO 与容量；26/29 灾备部分 | 吸收通用部分 | SC-004（OB-08）；灾备挂起至 v2 多环境阶段 |
| 13-architecture-and-integration | B：分布式系统、第三方集成、迁移演进 | 待决 C 级候选 | 后续可为 architecture/api 域补提案 |
| 02-design（8 份） | C：CHART_DESIGN 有增量（图表配色、轴、图例），其余被 v2 design-system 覆盖 | 待决 C 级候选 | CHART_DESIGN 后续并入 design-system 或 SC-003 |
| 07-quality-security/PERFORMANCE_TEST | C：p50/p95/p99 加吞吐错误率口径、回归触发清单 | 待决 C 级候选 | v2 performance 仅总则无细则，建议后续补 SPEC-PERFORMANCE-TESTING |
| 17-delivery-and-enablement/SECOPS | C：威胁建模流程与模板 | 待决 C 级候选 | 后续可为 security 域补提案 |
| 16-project-and-delivery | C：发布与配置管理有增量 | 待决 C 级候选 | 后续可为 orchestration 域补提案 |
| 00-governance（5 份） | 低：变更与版本管理由 v2 orchestration 加 LIFECYCLE 覆盖，角色由 CONTRACT 覆盖 | 参考 | 不单独立项 |
| 01-product（3 份） | 低：方法论被 v2 product 4 份覆盖 | 参考 | BUSINESS_RULES 口径登记模式复核时顺手吸收 |
| 04-frontend 其余（11 份） | 低：Vue/TS/表单/响应式被 v2 frontend 6 份覆盖；MICRO_FRONTEND 与 v2 单模块规划冲突 | 参考 | 不迁移 MICRO_FRONTEND |
| 05-backend（5 份） | 低：与 v2 backend 5 份基本同源 | 参考 | 个别条款复核时对照吸收 |
| 07-quality-security 其余（6 份） | 低：被 v2 testing 10 份加 security 5 份覆盖 | 参考 | 不迁移 |
| 09-ai-development（4 份） | 低：AGENT_ROLES 红线已被 v2 CONTRACT 加 Hook 机制覆盖 | 参考 | 不迁移 |
| 10-knowledge-base | 环境绑定排障手册 | 不迁移正文 | 「故障、根因、固化」模式被 SC-004（OB-07）吸收 |
| 11-quality-platform（12 份） | v1 质量平台建设记录，与 v2 Snyk/Trivy 路线不同 | 不迁移 | 12-vue-logic-review 可作 code-reviewer 参考资料 |
| templates（12 份） | 执行资产非规范 | 不迁移正文 | PRD/TEST_CASE/BUG_REPORT/ADR 模板可经批准后搬入 docs/templates |
| security/、archive/、architecture-diagrams/ | v1 专用或已归档 | 不迁移 | v2 重绘 |

## 3. 提案索引（Bean 本会话已批准并生效，批准 ID ADV-12-APPROVAL-20261121-SPEC-EXT）

| 提案 | 目标规范 | 领域与 owner | 来源条款 | 规则数 |
| --- | --- | --- | --- | --- |
| ADV-12-SC-001 | SPEC-INTERACTION-STATE-FEEDBACK（新增） | interaction / ui_ux_designer | STA、PRG、UXP、VIX-03 | 9 |
| ADV-12-SC-002 | SPEC-DBA-OPERATIONS（新增） | database / solution_architect | DBM、DBT、DBC、DBH | 10 |
| ADV-12-SC-003 | SPEC-DATA-WAREHOUSE（新领域 data-warehouse） | data-warehouse / 待定（建议 data_engineer） | DE、SYN、DGO、DBM-04/05、BIE、VIX | 13 |
| ADV-12-SC-004 | SPEC-OBSERVABILITY-OPERATIONS（新增） | deployment / devops_engineer | MON、INC、DRP-03/04 通用部分 | 8 |

两份安全规范（SPEC-CODE-SECURITY 15 条、SPEC-PROJECT-SECURITY 16 条）与 gw 安全规范符合性对照 Excel 源文件已按 Bean 指令同步落库 v2：正文在 docs/standards/security/，资产在 docs/security/（含 359 行依赖基线 CSV 与 v1 速查版）。

正文见 proposals/ 目录；每份含 STANDARDS-CHANGE.md 规定的提案头与九项完整候选正文。

## 4. 新增 Agent 落地结果

### 已生效：data_engineer（Data Engineer / 数据与 BI 工程）

- 理由：SC-003 沉淀出 13 条领域规则，数仓四层、指标口径治理、DQC、同步幂等是成体系的岗位知识（v1 DE 文档明确四件事职责）；现有 12 单元无人覆盖，solution_architect 偏架构与建模设计，java_developer 偏业务功能实现；Bean 已确认 Doris/BI/数仓是 v2 后期核心，该角色在规划期即可承接数据集、物化、同步的设计与验收。
- 已实施：`.codex/agents/data-engineer.toml`、`agents/runbooks/data-engineer.md`、`docs/agents/plans/13-data-engineer.md`；registry 写域 `docs/standards/data-warehouse/**`、`docs/architecture/data/**`，规范挂 data-warehouse，工具 repository、maven、agent-system，Skills 三件套（task-packet、context-check、standards-change）；planning_order 13。数据字典归 data_engineer 管辖（Bean 指定），字典登记规则为 SPEC-DATA-WAREHOUSE-14。
- 过渡方案：若不新增 Agent，SC-003 owner 暂挂 solution_architect，规则随 architecture-design workflow 执行；代价是 BI/数仓专项审查深度不足。

### 不建议现在新增

- sre-engineer：SC-004 的 8 条并入 devops_engineer 已够用；v2 进入生产运营阶段（SLO、容量、灾备演练常态化）时再评估拆分。
- dba 独立单元：SC-002 归 solution_architect 符合现有 registry（database 域 owner 已是它）；MySQL 运维在 v2 当前规模不值得单列单元。
- BI 前端专项单元：BI 编辑器与图表规则已拆入 SC-003（数据域）与 SC-001（交互域），vue_developer 与 ui_ux_designer 联合执行即可。

## 5. 边界与后续

1. 本轮全部产物在主控写域 docs/agents/**，未触碰已批准规范正文、catalog/index、agents 配置与其他角色目录；工作区中他人进行中的模块化改动（api/、common/、gateway/、src 删除）未触碰。
2. 19 个 _probe-*.md 排查探针已于 2026-11-21 经 Bean 确认后删除（逐个显式路径 Remove-Item，未递归未强制，符合 Hook 人工确认通道）；此类垃圾文件不纳入批准资产与提交。
3. 提案批准执行路径已完成：Bean 本会话批准 → 主控写入 docs/standards/ 并更新 catalog/index/批准记录；data_engineer 单元同步落地并纳入校验基线。
4. 3 个 C 级候选（性能测试细则、威胁建模、发布管理）本轮不立提案，待后续按需提出。
