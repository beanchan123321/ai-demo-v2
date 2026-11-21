---
proposal_id: ADV-28-SC-001
status: DRAFT
source_agent: main_orchestrator
task_id: ADV-28
standard_id: SPEC-ARCH-INTEGRATION-GOVERNANCE
kind: 新增规范（architecture 领域，owner solution_architect）
current_version: 无（领域新增细则；SPEC-SYSTEM-ARCHITECTURE、SPEC-TECHNOLOGY-SELECTION、SPEC-API-DESIGN 均保持不变）
source_docs: v1 docs/13-architecture-and-integration 全部 4 份：DISTRIBUTED_SYSTEMS.md（DST-01~06）、MIGRATION_AND_EVOLUTION.md（MIG-01~04）、THIRD_PARTY_INTEGRATION.md（INT-01/02/04/05，INT-03 通用门控原则）、NETWORK_AND_MEDIA_PROTOCOLS.md（NET-01 通用口径）
problem: v2 architecture 域现有两份细则覆盖单模块边界与技术选型，对外部依赖仅 SPEC-SYSTEM-ARCHITECTURE-05 要求「定义一致性与失败边界」，但缺三组可执行规则：①异步副作用与跨存储写入的最终一致性工程闭环（可靠投递、消费幂等/死信、对账、任务防重、级联超时、舱壁隔离与降级）；②迁移演进治理（ADR 结构、无停机迁移范式、架构债偿还纪律、服务下线清场）；③第三方集成治理（防腐层、无令牌回调防护、外部资源生命周期联动、契约冒烟）。api 域不立新提案：自有 API 兼容演进已由 SPEC-API-DESIGN-08 覆盖，外部系统契约纪律归 architecture 域。
evidence: v1 DST-01~06、MIG-01~04、NET-01~04、INT-01~05 逐份抽读核验（2026-11-21）；v2 交叠对照 docs/standards/backend/transactions.md（04/05/06/07）、security/code-security.md（01/04/06/09/11/12）、deployment/docker.md、deployment/observability-operations.md（04/05/06）同日核验。
impact: solution_architect 架构评审、ADR 与集成设计新增一组可判定规则；java_developer 实现侧继续受 SPEC-TRANSACTIONS 与 SPEC-CODE-SECURITY 约束，无新增实现义务；不修改任何 APPROVED 规范正文。
alternatives: ①不立提案，仅作为 architecture 评审 checklist 参考（成本：规则无正式效力，复核无抓手）；②拆为三份细则（一致性/演进/集成）（成本：15 条规模适中，单细则更利于跨条款应用顺序，拆分徒增目录碎片）；本提案选 ③单份细则并入 architecture 域。
verification: 事务内副作用扫描与投递补偿记录核对；幂等约束与死信处置记录核对；对账任务差异计数核对；超时/锁/降级配置扫描；ADR 与迁移计划核对；适配层走查与契约冒烟记录核对；端口暴露清单核对。运行时验证按实施任务实际执行，本提案阶段 NOT_RUN。
migration: 批准后写入 docs/standards/architecture/architecture-integration-governance.md，更新 catalog/index 与批准记录；architecture/STANDARD.md 增加引用行与预期规范数同步；无代码迁移，无接口变更。
owner_review: 待 solution_architect 复核
approval: null
---

# 候选正文：架构集成与演进治理规范（DRAFT 1.0.0）

---
id: SPEC-ARCH-INTEGRATION-GOVERNANCE
status: DRAFT
content_status: COMPLETE
version: 1.0.0
owner: solution_architect
---

# 架构集成与演进治理规范

规划对象：Architecture；来源：v1 docs/13-architecture-and-integration（DST 分布式一致性与韧性、MIG 迁移演进与 ADR、INT 第三方集成、NET 网络边界通用口径）。v1 环境绑定（节点地址、闭源引擎、静态 IP、业务表名、任务类名、脚本路径）已剥离；事故背景压缩为一句话注记，只保留可迁移工程规则。

## 1. 目的和适用范围

分布式一致性副作用、外部系统集成防腐层、迁移演进与架构债治理、网络分段与最小暴露。触发：新增异步副作用或跨存储写入、新增或变更外部系统集成、跨库/跨服务迁移或服务下线、新增出站外部端点、调整网络暴露面。责任单元：solution_architect；协作：java_developer（消息、幂等与迁移实现）、devops_engineer（部署、回退与暴露面）、security_engineer（外部端点与凭据红线）。

输入：业务一致性需求、外部系统契约、迁移范围、链路拓扑、部署形态。

输出：一致性方案、集成适配层设计、ADR、迁移与回退计划、暴露面清单。

## 2. 适用技术栈与事实源

根 pom.xml、AGENTS.md 与 docs/quality/DECISIONS.md 是事实源。按 AGENTS.md 技术栈基线，RocketMQ/MySQL/Redis/Milvus/ES 为既定选型，业务接入状态以 SPEC-SYSTEM-ARCHITECTURE-01 的现状记录为准，本规范按接入时生效执行。示例数值（超时、阈值）均为推荐默认值，正式业务预算须按 SPEC-SYSTEM-ARCHITECTURE-07 实测登记，不得当正式 SLA。

## 3. 设计原则

副作用必须有状态留痕与补偿路径；外部系统靠防腐层与契约冒烟隔离，不靠猜测语义；迁移演进靠阶段化与对账，不靠停服一刀切；架构决策留痕可回退；暴露面默认最小。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-ARCH-INTEGRATION-GOVERNANCE-01 | MUST | 数据库事务内禁止同步发送 MQ 消息或调用外部 HTTP；一般最终一致性场景用事务提交后回调（afterCommit）触发，失败不回滚主事务但必须落失败状态与重试记录并告警；强可靠投递（审计留痕、不可丢业务事件）用本地消息表（Outbox）同事务落库，由补偿任务异步投递并标记终态 | 事务内副作用扫描与投递补偿记录核对 |
| SPEC-ARCH-INTEGRATION-GOVERNANCE-02 | MUST | 所有 MQ 消费者基于业务唯一键实现幂等去重（唯一索引或幂等键）；消费异常区分可重试故障与不可重试故障，不可重试直接落死信并告警，禁止无限重试阻塞消费 | 幂等约束与死信处置记录核对 |
| SPEC-ARCH-INTEGRATION-GOVERNANCE-03 | MUST | 跨存储写入按「主存储落库 → 后置同步 → 失败留痕/反向清理 → 定时对账」四步闭环；对账任务输出差异计数并支持幂等修复，禁止人工肉眼排查数据漂移 | 对账任务与差异计数记录核对 |
| SPEC-ARCH-INTEGRATION-GOVERNANCE-04 | MUST | 定时任务按多实例并发模型设计：加集群锁或 Redis 分布式锁，长周期/状态驱动任务辅以数据库 CAS 抢占；锁获取、阻塞等待与线程池提交一律显式超时并有界队列拒绝策略（实现侧红线见 SPEC-CODE-SECURITY-11/12，本条为架构设计约束） | 任务锁与超时配置审查 |
| SPEC-ARCH-INTEGRATION-GOVERNANCE-05 | MUST | 链路超时由外向内逐层递减：网关 > 上游服务调用 > 下游查询；服务间与外部 HTTP 客户端显式配置 connect/read 超时；服务间调用用注册中心服务名（lb://），禁止硬编码容器主机名与端口 | 超时配置扫描与调用链核对 |
| SPEC-ARCH-INTEGRATION-GOVERNANCE-06 | MUST | 慢 IO 依赖（外部数据采集、大规模查询、文件导出等）使用独立隔离线程池，不与核心联机请求共享公共池；非核心依赖失败必须快速失败与优雅降级（停用开关、降级响应），不得拖垮主流程 | 线程池隔离与降级开关审查 |
| SPEC-ARCH-INTEGRATION-GOVERNANCE-07 | MUST | 重大架构决策实施前必须落 ADR，触发条件：新增或下线可部署服务/中间件/独立编排栈、引入新持久化引擎/序列化框架/通信协议、调整核心安全边界或端口暴露口径、具长期技术债影响的架构妥协；ADR 结构：背景与约束 → 备选方案对比 → 最终决策 → 后果与退出/回滚路径；禁止口头拍板无留痕 | ADR 记录与决策事项核对 |
| SPEC-ARCH-INTEGRATION-GOVERNANCE-08 | MUST | 跨库合并、核心表拆分或旧服务替换按四阶段推进：① Expand 双写准备（新库接入同步，双写开关以旧为主，失败记差异不阻断主流程）→ ② Backfill 分批回填并对账（记录数 + 关键字段摘要，连续观察期差异为 0）→ ③ Switch 先灰度切读再切写（保留反向同步回退窗）→ ④ Contract 移除旧写逻辑并清理归档；严禁一刀切停服搬库 | 迁移计划与阶段产物核对 |
| SPEC-ARCH-INTEGRATION-GOVERNANCE-09 | MUST | 架构债统一登记活跃清单（现象、影响、修复代价）；禁止在日常功能需求中顺手重构无关存量债；偿还单独立项或明确子任务并具备独立回归验收；债项清零标注解决日期与提交线索 | 债清单与偿还记录核对 |
| SPEC-ARCH-INTEGRATION-GOVERNANCE-10 | MUST | 服务下线按十步清场全周期收口：源码与部署清单备份 → 构建摘除 → 路由与安全收口 → 下游调用停机 → 配置清理 → 前端与菜单清理（断言孤儿引用为 0）→ 运行态任务收尾 → 遗留库标记禁复用 → 空库全新安装链回归 → 权威文档同步；缺项须登记理由 | 下线清单与回归证据核对 |
| SPEC-ARCH-INTEGRATION-GOVERNANCE-11 | MUST | 第三方/闭源系统调用封装在独立适配层（client/provider），外部 DTO、错误码与协议字段不得渗透核心 Service 与数据实体；外部 Payload 形状差异在适配层显式转换并用单元测试锁死；外部契约变更前与外部方确认，禁止猜测字段语义 | 适配层走查与转换单测核对 |
| SPEC-ARCH-INTEGRATION-GOVERNANCE-12 | MUST | 外部系统回调入口无内部令牌时必须多层补偿防护：来源钉位或白名单、载荷校验与异常全量留痕、仅命中策略白名单与去重窗口才转正式业务记录（凭据与出站加密红线见 SPEC-CODE-SECURITY-01/04/09） | 回调入口防护配置与留痕核对 |
| SPEC-ARCH-INTEGRATION-GOVERNANCE-13 | MUST | 本系统实体与外部资源 1:1 映射时：本侧删除、停用、到期必须同步清理外部资源，防外部引擎空转；外部资源重建前先经 API 停用在线资源，重建后核对映射一致性；系统默认只读的外部资源在同步层显式跳过，禁止覆写外部内置默认配置 | 映射清理与对账记录核对 |
| SPEC-ARCH-INTEGRATION-GOVERNANCE-14 | MUST | 每个外部集成适配层提供独立探活与可配置总开关，外部故障时可秒级降级关闭而不阻断主业务；升级外部引擎镜像或接口版本前运行契约冒烟（登录 → 列表 → 关键写接口 → 回调校验）通过方可放行 | 探活开关配置与冒烟记录核对 |
| SPEC-ARCH-INTEGRATION-GOVERNANCE-15 | MUST | 网络分段与最小暴露：接入面、服务面、设备面分域规划；中转/代理组件仅负责转发与探测不解析业务参数，内部令牌 fail-closed，目标网段白名单为空默认全拒；任何交付生产环境执行最小端口收敛，仅开放业务入口并关闭中间件公网/办公网暴露；联调特批口径限期限并留痕 | 端口暴露清单、网关门控配置与环境核对 |

## 5. 实施步骤与推荐做法

1. 新增副作用或集成前先画链路：写路径、幂等键、失败留痕、对账口径与降级开关。
2. 适配层设计随接口契约评审，外部字段形状差异用单测固化。
3. 迁移类需求先出四阶段计划与回退窗，再申请 ADR 批准。
4. 下线需求按十步清场清单立项，逐项留证据。
5. 事件或事故暴露的集成缺陷按模式沉淀为规则候选，走 STANDARDS-CHANGE。

## 6. 禁止事项、失败及例外

禁止事务内同步外呼；禁止无界重试与无超时阻塞；禁止硬编码容器主机名与端口；禁止口头架构决策无 ADR；禁止一刀切停服搬库；禁止外部字段渗透核心实体；禁止猜测外部契约语义；禁止生产环境中间件公网/办公网暴露；禁止无批准例外。例外记录规则 ID、理由、风险、补偿、期限与用户批准来源，未批准维持原规则。

## 7. 实施示例与反例

### 正常实例

站内信投递走 afterCommit + 失败留痕告警；强可靠审计事件走 Outbox 补偿终态；外部引擎通道随任务删除同步停用；库拆分按双写 → 对账 → 切读 → 切写 → 清理推进并有 ADR。

### 异常或反例

@Transactional 内发 MQ 且无失败记录；消费者无限重试打满队列；迁移直接停服导库；外部引擎通道任务结束不清理导致空转（v1 事故一句话注记：外部通道未随任务清理，引擎空转 CPU 打满）；闭源引擎 Payload 裸值直传返回 400（注记：适配层未锁形状差异）。

## 8. 验证、工具和交付验收

适用工具：repository、maven、agent-system。超时/锁/降级配置扫描、幂等与对账代码走查、ADR 与迁移计划核对、契约冒烟记录、端口暴露清单入 .artifacts/agent-system/<task>/architecture-integration/。可判定验收：15 条规则逐条有设计产物、代码证据或说明不适用依据；外部集成变更附契约冒烟结果；架构决策附 ADR 与批准来源。

Workflow：docs/workflows/architecture-design.md。命令 ID：java-compile、java-verify、system-verify。

## 9. 版本、评审及维护

1.0.0 DRAFT · 2026-11-21 · 来源 v1 13-architecture-and-integration DST-01~06、MIG-01~04、INT-01/02/04/05（INT-03 通用门控原则并入 12/15）、NET-01（NET-02~04 环境绑定不迁移）。关联：SPEC-SYSTEM-ARCHITECTURE-04/05（ADR 与外部依赖失败边界）、SPEC-TRANSACTIONS-04/05/06/07（事务内副作用、幂等与锁实现红线）、SPEC-CODE-SECURITY-01/04/06/09/11/12（凭据、出站 URL、授权 fail-closed、凭据出参、资源上限与任务锁）、SPEC-DOCKER（容器运行边界）、SPEC-OBSERVABILITY-OPERATIONS-04/05/06（告警节流、事件处置与证据保全）。跨域冲突以更严者为准。
