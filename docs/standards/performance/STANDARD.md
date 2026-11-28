---
id: STD-PERFORMANCE
status: APPROVED
content_status: COMPLETE
version: 1.0.4
owner: ai_test_engineer
---

# 性能领域总则

## 1. 目的和适用范围

预算、负载、耗时、容量和回归。此总则提供跨条款应用顺序，具体执行以同领域独立规范为准；本版已由Bean明确批准并生效，批准记录见 docs/agents/approvals/ADV-12-approved.json；既有正式规则继续适用。

### 细则速查路由表

| 适用场景 | 必读细则路径 | 核心关注点 |
| --- | --- | --- |
| 性能测试 | `docs/standards/performance/performance-testing.md` | 分页N+1大字段与放大效应 |

## 2. 适用技术栈与事实源

根pom.xml、package.json、AGENTS.md与docs/quality/DECISIONS.md是当前唯一技术栈基线入口；工程现状以 AGENTS.md 技术栈基线为准（多模块微服务 + web/apps/* 前端工作区，Spring Boot 4.2.0）。外部来源本轮无法访问的事实注明未核验，见../SOURCES.md。

## 3. 设计原则

按风险选择适用规则；通用执行流程见 agents/CONTRACT.md；规范拥有权不自动授予业务写权。

## 4. 强制执行细则

| 规则 | 要求 | 复核 |
| --- | --- | --- |
| PERF-01 | 明确业务负载、数据分布、并发、预热/稳态时长、到达模型与环境资源。 | 负载计划与实际目标端点核对 |
| PERF-02 | P50/P95/P99、吞吐、错误率和资源占用同时记录；阈值由业务批准。 | 保留JTL、聚合结果与CPU/内存/GC证据 |
| PERF-03 | JMeter已有计划含v1 /api/admin端点，必须映射到v2已存在接口；本轮未做负载验证。 | 端点存在/授权后才运行 |
| PERF-04 | 限制线程数、速率、时长及停止条件；不得对生产/未授权目标发压。 | 命令参数和实际目标/最大负载一致 |
| PERF-05 | 避免GUI或监听器使压测机成为瓶颈，记录压测机资源与JMeter/JDK版本。 | 有效样本数、客户端错误和机器指标 |
| PERF-06 | 不把200健康响应、单次<2000ms或工具-v通过当容量SLA。 | 功能与性能结果分开 |
| PERF-07 | 比较前后同环境/同数据/同负载，报告波动和异常样本而非只选最佳值。 | 基线/复跑条件及原始数据 |
| PERF-08 | SQL慢查询、连接池、线程、AI token/费用、检索耗时定位须有真实指标。 | 分析能回到观测点和请求关联ID |
| PERF-09 | 大文件、长上下文和高并发设置资源预算与超时，失败不能持续堆积。 | 压力边界和恢复测试 |
| PERF-10 | 缺JMeter/目标/预算标BLOCKED；现有脚本参数先核实，不复制历史环境。 | Get-Content scripts/run-jmeter.ps1与probe结果 |

## 5. 推荐实施顺序与依赖

任务包读取与执行流程见 agents/CONTRACT.md 与 docs/references/task-contract.md；开工前固定范围、版本、环境、责任和AC。

本领域由AI Test负责负载实施、Architecture负责预算/容量方案，Backend/DevOps负责定位与恢复；相关规范见../testing/test-strategy.md、../architecture/system-architecture.md、../deployment/monitoring-logging.md。

## 6. 禁止事项与例外

质量红线与例外登记以 AGENTS.md 与 docs/quality/DECISIONS.md 为准；不得以空输入、零用例或配置存在替代业务完成，不降正式门槛。

## 7. 实施示例与失败例

正常：先核实scripts/run-jmeter.ps1的JmeterHome与真实v2端点，在授权本地环境用小负载计划记录JTL/资源/错误率；没有批准预算只报告测量值，不声称SLA达标。

反例：运行含不存在/api/admin端点的旧计划，看到请求完成就判性能通过；忽略404会使整份负载结论无效。

## 8. 工具、验证和证据

复用 scripts/run-jmeter.ps1 与 quality/jmeter，工具/目标可用才执行。。调用方法、版本探测、许可证和失败语义见../../../agents/tools/README.md及../../../docs/references/commands.md；工具不可用标BLOCKED，不虚构命令。

交付证据字段统一见 docs/references/task-contract.md；规则ID→AC→原始报告、工具退出码与未执行依据不可缺。

## 9. 版本和变更记录

总则版本历史见 docs/standards/LIFECYCLE.md；本节只保留当前生效版本与批准链入口。


