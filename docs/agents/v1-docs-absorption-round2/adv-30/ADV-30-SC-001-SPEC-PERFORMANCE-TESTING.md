---
proposal_id: ADV-30-SC-001
status: DRAFT
source_agent: ai_test_engineer
task_id: ADV-30
standard_id: SPEC-PERFORMANCE-TESTING
kind: 新增规范（performance 领域，owner ai_test_engineer）
current_version: 无（领域新增细则；STD-PERFORMANCE 总则 PERF-01~10 与 testing 域现有细则均保持不变）
source_docs: v1 docs/07-quality-security/PERFORMANCE_TEST.md（PFT-01~04 + 进行中问题清单 + 高频性能陷阱表）
problem: v2 performance 域仅有总则 PERF-01~10，覆盖负载计划、指标同录与测量纪律，但缺三组可执行规则：①性能回归触发清单（哪些代码变更必须触发压测回归）；②基线劣化的量化归因纪律（劣化超阈值必须归因并数字口径判定）；③实现侧性能红线（深分页、大字段全量返回、COUNT 截断、循环内查询、轮询放大、外部调用无超时）与大 Payload 边界显式化、重 IO 任务错峰。v1 PFT 四条强制条款中 PFT-02 指标口径已被 PERF-02 覆盖，其余三块均为 v2 空缺。
evidence: v1 PFT-01~04 逐条抽读核验（2026-11-21）；v2 对照 docs/standards/performance/STANDARD.md（PERF-01~10 全文）、docs/standards/testing/ 10 份细则逐份抽读（api-tests SPEC-API-TESTS-07、test-strategy SPEC-TEST-STRATEGY-07 为仅有的性能相关条款，均为方法论声明无口径），同日核验；增量对照全文见同目录 disposition.md。
impact: ai_test_engineer 性能回归判定新增一组可执行规则；java_developer 实现侧新增分页/字段/超时红线约束（实现义务随批准生效）；devops_engineer 资源错峰编排获得引用依据；不修改任何 APPROVED 规范正文，PERF-01~10 继续生效。
alternatives: ①不立提案，将回归触发清单与红线挂 testing 域 regression-testing.md（成本：该文件责任范围是缺陷复测回归矩阵，混入压测口径会造成领域错配，且 registry 中 performance 域写权归 ai_test_engineer，testing 文件挂 performance 规则违反路由矩阵）；②只提案 3 条（触发清单/归因/错峰），不收实现侧红线（成本：v1 问题清单与陷阱表暴露的最高频事故模式无规则承接，吸收价值减半）；本提案选 ③ 8 条完整细则并入 performance 域，与总则形成「总则管测量纪律、细则管口径与红线」的两层结构。
verification: 变更类型→触发判定走查；回归报告与基线归因记录核对；分页/字段/超时配置扫描；压测窗口与重 IO 任务排期核对；阈值变更登记核对。运行时验证按实施任务实际执行，本提案阶段 NOT_RUN。
migration: 批准后写入 docs/standards/performance/performance-testing.md，更新 catalog/index 与批准记录；performance/STANDARD.md 总则第 1 节补充细则引用行、testing/STANDARD.md 领域索引不改动（性能属 performance 域非 testing 域）；无代码迁移，无接口变更。
owner_review: 待 ai_test_engineer 复核
approval: null
---

# 候选正文：性能测试规范（DRAFT 1.0.0）

---
id: SPEC-PERFORMANCE-TESTING
status: DRAFT
content_status: COMPLETE
version: 1.0.0
owner: ai_test_engineer
---

# 性能测试规范

规划对象：AI Test；来源：v1 docs/07-quality-security/PERFORMANCE_TEST（PFT 压测方法与基线回归）及 v1 实测问题清单/陷阱表的模式提炼。v1 环境绑定（演示服务器编号、SM4 加密链路、CDC/SeaTunnel 快照、历史基线数值、具体模块任务清单）已剥离；事故背景压缩为一句话注记，只保留可迁移工程规则。

## 1. 目的和适用范围

性能回归触发、基线对比归因、实现侧性能红线与压测资源编排。触发：列表/分页或导出接口改动、大字段返回调整、缓存或连接池参数变更、加密/压缩阈值调整、新增定时任务或外部数据同步、性能回归任务与压测报告评审。责任单元：ai_test_engineer；协作：java_developer（分页/字段/超时红线实现）、solution_architect（预算与容量方案，见 STD-PERFORMANCE 总则）、devops_engineer（重 IO 任务错峰编排）。

输入：变更 diff、性能基线报告、负载计划、压测工具链、资源排期。

输出：性能回归判定、基线对比归因记录、压测报告（对齐 PERF-02 证据结构）、红线核查记录。

## 2. 适用技术栈与事实源

根 pom.xml、AGENTS.md 与 docs/quality/DECISIONS.md 是事实源。压测工具以 JMeter 为默认（registry tools 已注册），对 HTTPS 自签或应用层加密链路需先配置 truststore 或解密探针，工具链问题按 PERF-10 标 BLOCKED，不虚构结果。示例数值（劣化阈值、超时上限、Payload 预算）为推荐默认值，正式业务预算须按 STD-PERFORMANCE 总则实测登记，不得当正式 SLA。

## 3. 设计原则

性能不是测出来的而是设计出来的：实现侧红线在代码评审期拦截，压测回归在合并期拦截，基线归因在发布期拦截。所有口径可量化、可复现、可归因；禁止以平均值、最佳值或单次请求代替分布口径。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-PERFORMANCE-TESTING-01 | MUST | 列表查询默认分页且分页深度有上限；深分页（大 OFFSET）改游标/键集分页或限制最大页码；禁止前导 %LIKE% 全表扫描作为主检索路径，模糊检索走索引列前缀或搜索引擎 | 分页参数扫描与 SQL 执行计划核对 |
| SPEC-PERFORMANCE-TESTING-02 | MUST | 列表/导出接口禁止 TEXT/JSON 大字段全量返回：DTO 显式裁剪、导出走有界分批或流式；COUNT 必须返回真实总数，禁止为省查询截断上限后谎报分页总数 | 响应体大小抽样与导出实现走查 |
| SPEC-PERFORMANCE-TESTING-03 | MUST | 禁止在循环内执行单条 Mapper/HTTP 查询（N+1）：批量场景改 IN/JOIN 批量取数或本地缓存合并；高频轮询接口评估放大效应（前端定时器 × 并发用户 × 后端查询数），超过阈值改推送/长轮询/降频 | 代码走查与轮询链路 QPS 估算核对 |
| SPEC-PERFORMANCE-TESTING-04 | MUST | 重 IO 任务（大批量同步、快照、导出、物化刷新）与联机压测/高峰时段错峰编排：压测窗口避开业务使用时段并在任务排期登记；重 IO 任务互相串行或限流，不得与联机高峰并发挤占共享存储与连接池 | 压测窗口登记与任务排期核对 |
| SPEC-PERFORMANCE-TESTING-05 | MUST | 性能报告口径对齐 STD-PERFORMANCE PERF-02：p50/p95/p99、吞吐（rps）、错误率五项同录，附数据库慢查询/连接池与线程池资源证据；只给平均值、只给最好一轮或无资源证据的报告判不合格 | 报告证据结构核对 |
| SPEC-PERFORMANCE-TESTING-06 | MUST | 性能回归结果与登记基线对比：核心接口 p95 或吞吐劣化超过批准阈值（默认 20%）时，发布/合并必须附带劣化归因（SQL 变更、依赖版本、参数调整、数据分布之一）与处置结论；无归因的劣化按未通过处理 | 基线对比与归因记录核对 |
| SPEC-PERFORMANCE-TESTING-07 | MUST | 以下变更合并前必须做性能回归（对齐 PFT-04，SM4 阈值泛化）：列表/分页接口改动、大字段返回裁剪或新增、缓存增删或 TTL 调整、连接池/超时参数调整、加密/压缩阈值调整；回归口径按 PTF-05 五项同录 | 变更类型→回归记录核对 |
| SPEC-PERFORMANCE-TESTING-08 | MUST | 大响应边界显式化：网关加密/压缩、网关转发中断、浏览器解密的开销随响应体非线性增长，大 Payload 阈值显式配置并登记（禁止依赖默认值静默回落）；超限响应必须瘦身或分页，不得依赖网关单点兜底 | 阈值配置登记与响应体抽样核对 |

## 5. 实施步骤与推荐做法

1. 性能相关需求评审期：按 PTF-01~03/08 红线走查设计稿与接口契约，深分页、大字段、N+1、大 Payload 在实现前拦截。
2. 合并前：按 PTF-07 触发清单判定是否需要压测回归；需要则按 PERF-01 负载计划 + PTF-05 口径执行。
3. 发布前：按 PTF-06 对比登记基线，劣化超阈值附归因与处置结论。
4. 压测与重 IO 排期：按 PTF-04 登记窗口，避开业务高峰与互相并发。
5. 事故暴露的新陷阱按模式沉淀为规则候选，走 STANDARDS-CHANGE。

## 6. 禁止事项、失败及例外

禁止只给平均值或最佳值的性能报告；禁止无归因发布劣化；禁止触发清单内变更跳过回归；禁止循环内单条查询与无界深分页上线；禁止 COUNT 截断谎报总数；禁止重 IO 任务与压测/高峰并发挤占共享资源；禁止大 Payload 阈值依赖默认值静默回落；禁止无批准例外。例外记录规则 ID、理由、风险、补偿、期限与用户批准来源，未批准维持原规则。

## 7. 实施示例与反例

### 正常实例

日志列表接口分页裁剪大字段并限制最大页码；缓存 TTL 调整合并前按触发清单跑了 p50/p95/p99 + rps + 错误率五项回归并附资源证据；发布时 p95 劣化 23%，附 SQL 执行计划变更归因并延期发布。

### 异常或反例

分页接口只给平均耗时 180ms 就判合格（无分布口径无资源证据，PTF-05 不合格）；某次大字段裁剪上线后未做任何回归（触发清单内变更，PTF-07 违规）；导出接口 COUNT 直接截断到 1000 条返回 total=1000（PTF-02 违规）；物化刷新任务与压测窗口并发执行拖垮共享存储（PTF-04 违规）。

## 8. 验证、工具和交付验收

复用 registry 已注册 jmeter 工具链与 PERF-10 的工具核实纪律；分页/字段/超时红线用代码走查与 SQL 执行计划核对；回归触发用变更类型清单核对。

交付至少包含任务/规范版本、范围、实际文件、规则 ID→AC→原始报告（JTL、聚合结果、资源指标）、工具与退出码、未执行/不适用依据、风险与复验。运行证据写 .artifacts/agent-system/<task>/；压测报告与功能验收分别判断，本规范不替代 STD-PERFORMANCE 的测量纪律。

## 9. 版本、评审及维护

1.0.0 DRAFT 由 ADV-30 从 v1 PERFORMANCE_TEST（PFT-01~04 + 陷阱表模式）提炼产生；候选正文待域 owner（ai_test_engineer）复核与 Bean 批准后写入 docs/standards/performance/ 并更新 catalog/index；批准后实质修改按 ../LIFECYCLE.md 先立新 DRAFT。
