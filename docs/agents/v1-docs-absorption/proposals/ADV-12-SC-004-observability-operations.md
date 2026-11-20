---
proposal_id: ADV-12-SC-004
status: DRAFT
source_agent: main_orchestrator
task_id: ADV-12
standard_id: SPEC-OBSERVABILITY-OPERATIONS
kind: 新增规范（deployment 领域，owner devops_engineer）
current_version: 无（领域新增细则；总则 SPEC-MONITORING-LOGGING 保持不变）
source_docs: v1 docs/08-devops/MONITORING.md（MON）、INCIDENT_MANAGEMENT.md（INC）、14-sre-and-resilience/RESILIENCE_AND_DR.md（DRP-03/04 通用部分）
problem: v2 deployment 域 5 份细则缺监控指标体系与事件运维视角：健康端点口径、审计日志覆盖、日志噪音治理、MQ 与磁盘水位、止血到复盘流程、事件证据保全与模式库均无细则；可观测性在 AGENTS.md 有组件基线但无可执行规则。
evidence: v1 MON-01/02/03/04、INC-01/02、事件模式库 2.1/2.2、DRP-03/04 通用条款（2026-11-20 抽读核验）。
impact: devops_engineer 运维评审与事件处置各增一组可判定规则；不改变 v2 已批准规范正文。
verification: 健康端点配置核对；审计日志覆盖检查；水位告警配置；事件复盘记录完整性。
migration: 批准后写入 docs/standards/deployment/observability-operations.md，更新 catalog/index 与批准记录；deployment/STANDARD.md 增加引用行；无代码迁移。
owner_review: 待 devops_engineer 复核
approval: null
---

# 候选正文：可观测与事件运维规范（DRAFT 1.0.0）

---
id: SPEC-OBSERVABILITY-OPERATIONS
status: DRAFT
content_status: COMPLETE
version: 1.0.0
owner: devops_engineer
---

# 可观测与事件运维规范

## 1. 目的和适用范围

监控指标、健康端点、审计日志、日志噪音治理、水位联动与事件管理流程。触发：接入新服务、调整监控告警、事件处置与复盘。责任单元：devops_engineer；协作：java_developer（埋点）、security_engineer（审计）。

输入：服务清单、指标需求、告警通道、事件记录。

输出：指标清单、告警规则、事件复盘报告、模式库条目。

## 2. 适用技术栈与事实源

Spring Boot Actuator 与 micrometer-registry-prometheus（AGENTS.md 可观测性基线，抓取路径 /actuator/prometheus），ops/prometheus/ 为抓取与告警配置。v1 的 Zipkin/Grafana 版本与 26/29 环境细节不迁移，链路追踪与看板按 v2 实际选型接入时更新。

## 3. 设计原则

排障先查结构化数据再查应用日志；同一根因不再重复发生是复盘的唯一成功标准；证据先于结论。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-OBSERVABILITY-OPERATIONS-01 | MUST | 健康端点不暴露内部细节（show-details 关闭）；探活用容器内直连或 tcpSocket，HTTP 探针必须校验业务信封而非仅 HTTP 200 | 探针配置与信封校验逻辑核对 |
| SPEC-OBSERVABILITY-OPERATIONS-02 | MUST | 写操作覆盖操作审计日志；鉴权失败与越权走访问审计；三表（操作/异常/访问）以 requestId 贯通 | 审计日志覆盖检查与 requestId 贯通验证 |
| SPEC-OBSERVABILITY-OPERATIONS-03 | MUST | 排障先查审计与指标数据，防应用日志噪音淹没真因；DEBUG 级生产默认关闭并轮转 | 排障流程执行与日志级别配置核对 |
| SPEC-OBSERVABILITY-OPERATIONS-04 | MUST | 同源告警节流防风暴；MQ 与磁盘水位设告警联动（水位超限自动触发清理或暂停写入类任务） | 告警节流配置与水位联动演练 |
| SPEC-OBSERVABILITY-OPERATIONS-05 | MUST | 事件处置顺序：止血（回滚/降级/隔离）→ 根因定位 → 修复验证 → 复盘固化；优先恢复服务再找根因；事故窗口禁止无关变更 | 事件复盘报告流程完整性 |
| SPEC-OBSERVABILITY-OPERATIONS-06 | MUST | 事件证据先行：容器状态与重启计数、网络配置、日志尾部、队列与磁盘水位、配置快照在定位前保全 | 复盘报告证据清单核对 |
| SPEC-OBSERVABILITY-OPERATIONS-07 | MUST | 重大事件沉淀可复用处置模式入库（模式、固化措施、通则），排障手册保持环境细节与可迁移规则分离 | 模式库条目与复盘关联 |
| SPEC-OBSERVABILITY-OPERATIONS-08 | MUST | 被上游白名单或静态配置依赖的容器显式静态 IP 钉位并隔离子网，防动态分配冲突；宿主机重装/新增前恢复韧性基线（内核写回、Swap、句柄、防火墙与容器网络联动） | 部署配置审查与基线清单核对 |

## 5. 实施步骤与推荐做法

1. 服务接入时同步登记指标与告警规则；审计埋点与 requestId 贯通纳入联调清单。
2. 水位告警在数据接入阶段配置并演练一次联动。
3. 事件处置按五段顺序执行，复盘按证据清单保全后归档模式库。
4. 部署配置变更时核静态依赖钉位与宿主机基线。

## 6. 禁止事项、失败及例外

禁止用 HTTP 200 掩盖业务失败当探活通过；禁止事故窗口顺手变更；禁止无证据下结论；禁止以关机重启收场（与红线一致）；禁止模式库只记现象不记固化措施。例外记录规则ID、理由、风险、补偿、期限与用户批准来源。

## 7. 实施示例与反例

正常：接口异常先查审计表定位真实参数；MQ 积压告警触发同源节流与消费限流；事件复盘产出模式库条目并落地固化脚本。

反例：探活只看 HTTP 200；告警风暴打满队列；复盘只写「已恢复」无证据无固化。

## 8. 验证、工具和交付验收

适用工具：repository、agent-system。指标清单、告警配置、复盘报告入 .artifacts/agent-system/observability-operations/。可判定验收：8 条规则逐条有配置或执行证据；复盘报告含模式库条目或说明不适用。

## 9. 版本、评审及维护

1.0.0 DRAFT · 来源 v1 MON/INC/DRP 条款迁移（环境绑定剥离）。关联：SPEC-MONITORING-LOGGING（部署视角监控日志配置）、SPEC-BACKUP-RESTORE（备份恢复，SC-002 数据库侧互补）。
