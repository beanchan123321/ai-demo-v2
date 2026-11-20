---
id: SPEC-OBSERVABILITY-OPERATIONS
status: APPROVED
content_status: COMPLETE
version: 1.0.0
owner: devops_engineer
---

# 可观测与事件运维规范

规划对象：DevOps；来源：v1 08-devops（MON 监控可观测/INC 事件管理）与 14-sre 通用条款（静态依赖钉位、宿主机韧性基线），经 Bean 明确批准并入 v2（批准记录 ADV-12-APPROVAL-20261121-SPEC-EXT）。v1 环境绑定（节点地址、组件版本）已剥离；灾备切换 SOP 挂起至 v2 多环境阶段另行提案。

## 1. 目的和适用范围

监控指标、健康端点、审计日志、日志噪音治理、水位联动与事件管理流程。触发：接入新服务、调整监控告警、事件处置与复盘。责任单元：devops_engineer；协作：java_developer（埋点）、security_engineer（审计）。

输入：服务清单、指标需求、告警通道、事件记录。

输出：指标清单、告警规则、事件复盘报告、模式库条目。

## 2. 适用技术栈与事实源

Spring Boot Actuator 加 micrometer-registry-prometheus（AGENTS.md 可观测性基线，抓取路径 /actuator/prometheus），ops/prometheus/ 为抓取与告警配置。链路追踪与看板按 v2 实际选型接入时更新本规范。

## 3. 设计原则

排障先查结构化数据再查应用日志；同一根因不再重复发生是复盘的唯一成功标准；证据先于结论。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-OBSERVABILITY-OPERATIONS-01 | MUST | 健康端点不暴露内部细节；探活用容器内直连或 TCP 探针，HTTP 探针必须校验业务信封而非仅连接状态 | 探针配置与信封校验逻辑核对 |
| SPEC-OBSERVABILITY-OPERATIONS-02 | MUST | 写操作覆盖操作审计日志；鉴权失败与越权走访问审计；操作、异常、访问三类日志以请求标识贯通 | 审计日志覆盖检查与请求标识贯通验证 |
| SPEC-OBSERVABILITY-OPERATIONS-03 | MUST | 排障先查审计与指标数据，防应用日志噪音淹没真因；调试级日志生产默认关闭并轮转 | 排障流程执行与日志级别配置核对 |
| SPEC-OBSERVABILITY-OPERATIONS-04 | MUST | 同源告警节流防风暴；队列与磁盘水位设告警联动（水位超限触发清理或暂停写入类任务） | 告警节流配置与水位联动演练 |
| SPEC-OBSERVABILITY-OPERATIONS-05 | MUST | 事件处置顺序：止血（回滚、降级、隔离）到根因定位到修复验证到复盘固化；优先恢复服务再找根因；事故窗口禁止无关变更 | 事件复盘报告流程完整性 |
| SPEC-OBSERVABILITY-OPERATIONS-06 | MUST | 事件证据先行：容器状态与重启计数、网络配置、日志尾部、队列与磁盘水位、配置快照在定位前保全 | 复盘报告证据清单核对 |
| SPEC-OBSERVABILITY-OPERATIONS-07 | MUST | 重大事件沉淀可复用处置模式入库（模式、固化措施、通则），排障材料保持环境细节与可迁移规则分离 | 模式库条目与复盘关联 |
| SPEC-OBSERVABILITY-OPERATIONS-08 | MUST | 被上游白名单或静态配置依赖的容器显式静态地址钉位并隔离子网，防动态分配冲突；宿主机重装或新增前恢复韧性基线（内核写回、交换分区、句柄上限、防火墙与容器网络联动） | 部署配置审查与基线清单核对 |

## 5. 实施步骤与推荐做法

1. 服务接入时同步登记指标与告警规则；审计埋点与请求标识贯通纳入联调清单。
2. 水位告警在数据接入阶段配置并演练一次联动。
3. 事件处置按五段顺序执行，复盘按证据清单保全后归档模式库。
4. 部署配置变更时核静态依赖钉位与宿主机基线。

## 6. 禁止事项、失败及例外

禁止用连接成功掩盖业务失败当探活通过；禁止事故窗口顺手变更；禁止无证据下结论；禁止以关机重启收场；禁止模式库只记现象不记固化措施。例外记录规则 ID、理由、风险、补偿、期限与用户批准来源。

## 7. 实施示例与反例

正常：接口异常先查审计表定位真实参数；队列积压告警触发同源节流与消费限流；事件复盘产出模式库条目并落地固化脚本。

反例：探活只看进程存活；告警风暴打满队列；复盘只写「已恢复」无证据无固化。

## 8. 验证、工具和交付验收

适用工具：repository、agent-system。指标清单、告警配置、复盘报告入 .artifacts/agent-system/<task>/observability-operations/。可判定验收：8 条规则逐条有配置或执行证据；复盘报告含模式库条目或说明不适用。

Workflow：docs/workflows/deployment-verification.md。命令 ID：tool-probe、docker-config、system-verify。

## 9. 版本、评审及维护

1.0.0 · 2026-11-21 · APPROVED · Bean 批准 v1 文档吸收并入 v2（本会话明确指示）；批准记录见 docs/agents/approvals/ADV-12-approved.json。关联领域总则：docs/standards/deployment/STANDARD.md 与 SPEC-MONITORING-LOGGING（部署视角监控日志配置）、SPEC-BACKUP-RESTORE（备份恢复）；数据库侧运维见 SPEC-DBA-OPERATIONS。
