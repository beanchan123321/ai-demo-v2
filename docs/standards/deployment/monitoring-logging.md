---
id: SPEC-MONITORING-LOGGING
status: APPROVED
content_status: COMPLETE
version: 1.0.0
owner: devops_engineer
---

# 监控日志规范

规划对象：DevOps；任务：ADV-12。细则已获Bean明确批准，自本批配置落盘起生效；批准来源与本文件内容摘要见 docs/agents/approvals/ADV-12-approved.json。既有技术栈与正式质量决策继续适用。

## 1. 目的和适用范围

Actuator、Prometheus、日志和告警可操作性。触发：监控接入、部署验证或故障定位。责任单元：devops_engineer；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：实际端点、ops/prometheus配置、服务目标与预算。

输出：指标/日志/告警字典和实际验证。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。当前JDK25、多模块Spring Boot4.2.0/Spring AI2.1.0、原生MyBatis，MySQL等中间件尚未业务接入；Vue页面尚未建立。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

规则必须能对应实际输入、实现行为和失败证据；先复用现有能力，再处理任务缺口。未知业务约束显式记录，不能将示例数值当正式业务预算。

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

本地prometheus端点通过仅证明服务输出；无Prometheus/promtool不称告警闭环。不能通过删断言、降门槛、忽略规则、伪造批准或替换目标使结果变绿。例外记录规则ID、理由、风险、替代控制、负责人、期限和用户批准来源；无批准维持原规则。Git 写操作须有用户明确授权；主控记录用户原话、仓库、会话、HEAD、有效期及精确文件摘要后执行。2026-11-22 Bean 已授权主控与项目的常态 add/commit/push/merge（工作收尾必须提交并推送 GitHub），不重复索要已有授权。机器拒绝时保留证据并处理具体原因，不绕过。删除文件、生产发布/生产数据变更仍需单独明确授权。

## 7. 实施示例与反例

### 正常实例

真实jar/actuator/prometheus返回JVM指标；promtool缺失和服务抓取未测分别报告。

### 异常或反例

YAML写完即称“监控告警全部可用”，或标签含完整文档标题。

## 8. 验证、工具和交付验收

适用工具：repository、maven、java-runtime、docker、prometheus、agent-system。版本/安装/调用/参数/输出/错误与许可证见agents/tools/registry.json和docs/references/commands.md。先probe，工具缺失标BLOCKED；命令ID：tool-probe。没有注册命令或相应脚本的人工检查要记录检查步骤和原始证据，不虚构自动化。

可判定验收：端点、抓取、告警和日志分别有证据；未运行服务/工具和SLO假设明确。

证据目录：.artifacts/agent-system/<task>/monitoring-logging/。至少记录任务/规范版本、实际执行者、输入摘要、命令和退出码/人工步骤、期望与实际、失败复现、复验与未覆盖。只有命令通过不能批准整个任务。

Workflow：docs/workflows/deployment-verification.md。原始报告保留首次失败和修复后复跑，最终结果映射到规则ID。

## 9. 版本、评审及维护

1.0.0 · 2026-11-20 · APPROVED · Bean明确批准本批完整细则；批准记录与SHA256见 docs/agents/approvals/ADV-12-approved.json。后续实质修改进入新的DRAFT版本，不能静默沿用本次批准。

关联领域总则：docs/standards/deployment/STANDARD.md。跨领域重复概念只引用对应责任规范，不能产生相反阈值。





