---
id: SPEC-MONITORING-LOGGING
status: APPROVED
content_status: COMPLETE
version: 1.0.2
owner: devops_engineer
---

# 监控日志规范

本细则批准链见 docs/agents/approvals/ADV-12-approved.json（任务 ADV-12）；批准来源与内容摘要以记录为准。

## 1. 目的和适用范围

Actuator、Prometheus、日志和告警可操作性。触发：监控接入、部署验证或故障定位。责任单元：devops_engineer；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：实际端点、ops/prometheus配置、服务目标与预算。

输出：指标/日志/告警字典和实际验证。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。工程现状以 AGENTS.md 技术栈基线为准：多模块微服务（common、api/*、gateway/admin-gateway），前端微前端工作区（web/apps/*、web/packages/shared），Spring Boot 4.2.0。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

通用设计原则以同领域 STANDARD.md 第3节为准；本细则只保留领域特有原则，示例数值不作正式业务预算。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-MONITORING-LOGGING-01 | MUST | 指标围绕请求量、错误率、延迟、资源与外部依赖，标签低基数 | 不把userId/docId作为无限标签 |
| SPEC-MONITORING-LOGGING-02 | MUST | /actuator/prometheus实际返回指标，health与可用性边界明确 | HTTP及指标样本验证 |
| SPEC-MONITORING-LOGGING-03 | MUST | 抓取目标与环境真实一致，文件存在不证明Prometheus已抓取 | 目标状态和最近样本证据 |
| SPEC-MONITORING-LOGGING-04 | MUST | 告警含表达式、窗口、严重度、接收/处理步骤与恢复条件 | 触发/恢复演练或未测标记 |
| SPEC-MONITORING-LOGGING-05 | MUST | 日志含关联ID和必要事件结果，按异常日志规范脱敏 | 跨请求定位与敏感字段检查 |
| SPEC-MONITORING-LOGGING-06 | MUST | 监控端点按环境限制访问，不把全部Actuator公开 | exposure与网络配置审查 |
| SPEC-MONITORING-LOGGING-07 | MUST | promtool可用才称规则校验通过，缺工具记录BLOCKED | 版本和check结果 |
| SPEC-MONITORING-LOGGING-08 | MUST | 记录保留周期、采样/容量和故障时观察方法，不虚构生产SLO | 预算与观测来源 |

## 5. 实施步骤与推荐做法

1. 读取本规范对应输入及相关实现，用rg定位调用者和配置；检查版本、授权环境和本任务适用规则。
2. 核对端点、抓取配置和指标字典
3. 实际请求指标并在可用监控服务确认抓取
4. 验证告警语法/触发恢复和日志关联，标未运行项
5. 将规则ID映射到检查结果、实际文件和原始证据，交未参与实现者复核；不适用规则说明原因和依据。

## 6. 禁止事项、失败及例外

本地prometheus端点通过仅证明服务输出；无Prometheus/promtool不称告警闭环。不得删断言、降门槛或伪造批准变绿；例外与授权流程见 agents/CONTRACT.md 与 docs/quality/DECISIONS.md，未批准维持原规则。

## 7. 实施示例与反例

### 正常实例

真实jar/actuator/prometheus返回JVM指标；promtool缺失和服务抓取未测分别报告。

### 异常或反例

YAML写完即称“监控告警全部可用”，或标签含完整文档标题。

## 8. 验证、工具和交付验收

适用工具与命令ID见 agents/registry.json 与 agents/tools/MANUAL.md；版本/安装/调用/参数/输出/错误与许可证按需查阅，工具缺失标BLOCKED。无注册命令时记录人工检查步骤与原始证据，不虚构自动化。

可判定验收：端点、抓取、告警和日志分别有证据；未运行服务/工具和SLO假设明确。

证据目录：.artifacts/agent-system/<task>/；记录规则ID→AC→原始报告、工具退出码与未执行依据，统一字段见 docs/references/task-contract.md。

Workflow 与原始报告要求见 docs/workflows/ 与 agents/CONTRACT.md；首败与修复后复跑结果映射规则ID。

## 9. 版本、评审及维护

版本与批准链统一见 docs/standards/LIFECYCLE.md 与 docs/agents/approvals/ADV-12-approved.json；后续实质修改进入新的DRAFT版本。

关联领域总则：docs/standards/deployment/STANDARD.md（跨领域概念只引用对应责任规范，不重复阈值）。





