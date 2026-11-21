# ADV-30 处置判定：v1 07-quality-security/PERFORMANCE_TEST

- 日期：2026-11-21；执行单元：/root/adv30_perf_testing；execution_mode：STANDARD。
- 输入源：v1 仓库 docs/07-quality-security/PERFORMANCE_TEST.md（严格只读；任务描述写目录，实际为单文件 PFT v1.0）。
- 判定基线：docs/agents/v1-docs-absorption/README.md 第 2 节（第一轮分区级判定为 C 级候选）；v2 testing 域 10 份细则 + STANDARD.md、performance/STANDARD.md 同日逐份抽读核验。

## 1. 逐条判定

| v1 条款/内容块 | 内容概要 | 判定 | 理由 | 去向 |
| --- | --- | --- | --- | --- |
| PFT-01 工具与环境（强制） | JMeter 工具链；truststore 配置提示；26/29 演示环境避开使用时段；CDC/SeaTunnel 快照期重 IO 错峰 | 部分吸收 | 工具链与压测窗口纪律可迁移；环境绑定剥离 | 错峰纪律 → 提案 PTF-04；工具链要求已被 performance/STANDARD.md PERF-05/10 覆盖（注记） |
| PFT-02 指标口径（强制） | 报告必须含 p50/p95/p99、吞吐（rps）、错误率，附数据库慢查询/连接池与线程池资源证据；只给平均值不合格 | 吸收 | 证据结构可迁移；指标项本身已被 PERF-02 覆盖，本提案不重复定义，引用对齐 | 引用对齐 → 提案 PTF-05 |
| PFT-03 基线参照（强制） | 1.29 biadmin 历史基线数值（20.6rps p50=39ms；50 并发日志分页曾崩、401 峰值抖动）；新压测与基线对比，劣化超 20% 必须归因 | 部分吸收 | 「劣化超阈值必须归因」可迁移；具体基线数值是环境绑定不迁移 | 归因纪律 → 提案 PTF-06 |
| PFT-04 回归触发（强制） | 列表/分页接口改动、大字段返回裁剪、缓存增删、连接池/超时参数调整、SM4 阈值调整触发性能回归 | 吸收 | 清单完全可迁移，去掉 SM4 项后泛化为加密/压缩阈值调整 | 清单 → 提案 PTF-07 |
| 进行中问题清单（源自 v1 AGENTS.md §13.1） | admin-log 分页大字段/深分页/COUNT 截断/导出分批；外部数据源显式超时；dataset/sync/panel 循环内查询消除；monitor-service 复合索引/TEXT 限制/unread 轮询放大 | 不迁移正文，模式提炼 | 属 v1 进行中修复任务执行资产，非规范条款；暴露的工程模式有迁移价值 | 深分页/大字段/COUNT/超时 → 提案 PTF-01/02；循环内查询/轮询放大 → 提案 PTF-03 |
| 高频性能陷阱表（实测） | SM4 大响应网关加解密开销；chunked 大响应被网关中断；CDC 快照窗口压 MySQL；概览页拉全量；Doris 物化查询尖刺 | 不迁移正文，模式提炼 | 每行都是 v1 具体事故记录，环境绑定强；背后的模式（大 Payload 边界显式化、重 IO 错峰、全量拉取红线、外部引擎尖刺治理）可迁移 | 大 Payload 边界 → 提案 PTF-08；错峰 → PTF-04；全量拉取 → PTF-01 |

## 2. 与 v2 testing 域现有细则的重叠/增量对照

v2 testing 域 10 份细则 + STANDARD.md 逐份抽读结果：无一份细则包含性能压测的方法、指标口径、基线回归判定或回归触发清单。

| v2 文件 | 交叠点 | 结论 |
| --- | --- | --- |
| api-tests.md | SPEC-API-TESTS-07：性能断言标明条件，单次<2000ms 不代表容量 SLA | 方法论声明，无口径与回归纪律；与提案 PTF-05/06 互补无冲突 |
| test-strategy.md | SPEC-TEST-STRATEGY-07：性能预算和安全范围先定，v1 脚本不可直接当 v2 有效负载 | 方法论声明，无口径与回归纪律；与提案互补无冲突 |
| regression-testing.md | 工具清单含 jmeter；无性能回归触发规则 | 无交叠 |
| 其余 7 份（code-quality/code-review/quality-gates/sonar-rules/test-cases/ui-automation/unit-tests） | code-quality 有「按性能定级」的缺陷分级、unit-tests 有回归用例纪律；均无压测口径 | 无交叠 |
| testing/STANDARD.md | 总则引用表含测试域 6 份细则，无性能细则 | 空缺确认 |

## 3. 与 v2 performance 域总则（PERF-01~10）的重叠/增量对照

performance/STANDARD.md 已覆盖：负载计划要素（PERF-01）、指标五项同录（PERF-02）、端点映射（PERF-03）、负载边界与生产禁压（PERF-04）、压测机瓶颈与版本记录（PERF-05）、容量 SLA 误判（PERF-06）、同条件对比与波动报告（PERF-07）、资源定位真实指标（PERF-08）、资源预算与失败堆积（PERF-09）、工具缺失 BLOCKED（PERF-10）。

| v1 条款 | v2 总则交叠 | v2 空缺（增量） |
| --- | --- | --- |
| PFT-01 | PERF-05（压测机瓶颈）、PERF-10（工具/目标核实） | 重 IO 任务与压测错峰无对应规则 |
| PFT-02 | PERF-02（指标五项同录） | 无增量，提案引用对齐不重复定义 |
| PFT-03 | PERF-07（同条件对比、报告波动） | 「劣化超阈值必须归因 + 数字口径」无对应规则 |
| PFT-04 | 无对应规则 | 回归触发清单整体空缺 |
| 问题清单/陷阱表模式 | PERF-08/09 部分覆盖（真实指标定位、资源预算） | 深分页/大字段/COUNT/循环内查询/轮询放大等实现侧红线无细则；大 Payload 边界显式化无细则 |

增量结论：v1 PFT 的可迁移增量集中在三块——① 回归触发清单（PFT-04 全量）；② 劣化归因纪律（PFT-03 剥离数值后）；③ 重 IO 错峰与大 Payload/查询红线（PFT-01 + 陷阱表模式提炼）。以上在 v2 总则 PERF-01~10 与 testing 10 份细则中均无对应规则，增量成立，建议立项 SPEC-PERFORMANCE-TESTING。

## 4. 自测记录

### verify_agents.py 自测

- 命令：`py -3 .agents/tools/verify_agents.py`（工作目录仓库根，只读校验）。
- 退出码：0。
- 输出：`{"status": "PASS", "checks": 1583, "failed": 0, "report": ".artifacts/agent-system/design-validation.json", "failures": []}`。
- 说明：本单新增 3 份文件均在写域 docs/agents/v1-docs-absorption-round2/adv-30/ 内，校验通过。
