---
id: STD-PERFORMANCE
status: APPROVED
content_status: COMPLETE
version: 1.0.0
owner: ai_test_engineer
---

# 性能领域总则

## 1. 目的和适用范围

预算、负载、耗时、容量和回归。此总则提供跨条款应用顺序，具体执行以同领域独立规范为准；本版已由Bean明确批准并生效，批准记录见 docs/agents/approvals/ADV-12-approved.json；既有正式规则继续适用。

## 2. 适用技术栈与事实源

根pom.xml、package.json、AGENTS.md与docs/quality/DECISIONS.md是当前事实源。JDK25/Boot4.2.0/AI2.1/原生MyBatis多模块；不因规范更换栈、拆模块或引入框架。外部来源本轮无法访问的事实注明未核验，见../SOURCES.md。

## 3. 设计原则

按风险和任务选择适用规则；只读现状→确定输入输出→实施最小变化→运行验证→独立判定。规范拥有权不自动授予源码或生产写权；权限取任务包与角色写域交集。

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

先读取任务包、现有实现、领域细则与正式质量决策；固定范围、版本、环境、责任和AC。核对工具安装/认证/目标后执行最小变化。失败保留原始结果，按源码、用例、工具或环境原因处理。规范缺失先DRAFT再REVIEW，正式状态改变需审批。

本领域由AI Test负责负载实施、Architecture负责预算/容量方案，Backend/DevOps负责定位与恢复；相关规范见../testing/test-strategy.md、../architecture/system-architecture.md、../deployment/monitoring-logging.md。

## 6. 禁止事项与例外

不以空输入、零用例、仅工具安装、配置文件存在或命令子集通过替代业务完成。不绕过Hook、不降正式门槛；Git写、删除、生产发布需用户明确授权并满足机器限制。例外记录规则ID、理由、风险、补偿、责任、期限和用户批准来源，未批准保持原规则。

## 7. 实施示例与失败例

正常：先核实scripts/run-jmeter.ps1的JmeterHome与真实v2端点，在授权本地环境用小负载计划记录JTL/资源/错误率；没有批准预算只报告测量值，不声称SLA达标。

反例：运行含不存在/api/admin端点的旧计划，看到请求完成就判性能通过；忽略404会使整份负载结论无效。

## 8. 工具、验证和证据

复用 scripts/run-jmeter.ps1 与 quality/jmeter，工具/目标可用才执行。。调用方法、版本探测、许可证和失败语义见../../../agents/tools/README.md及../../../docs/references/commands.md；工具不可用标BLOCKED，不虚构命令。

交付至少包含任务/规范版本、范围、实际文件、规则ID→AC→原始报告、工具与退出码、未执行/不适用依据、风险与复验。运行证据写.artifacts/agent-system/<task>/；测试/功能验收与结构校验分别判断。

## 9. 版本和变更记录

0.1.0 DRAFT为原始总则；1.0.0于2026-11-20完成细则并获Bean明确批准，状态APPROVED。批准记录与SHA256见 docs/agents/approvals/ADV-12-approved.json；后续变更遵循../LIFECYCLE.md。


