# ADV-28 逐份判定：v1 docs/13-architecture-and-integration

- 日期：2026-11-21；执行单元：/root/adv28_arch_integration；execution_mode：STANDARD；输入 4 份源文件全部逐份抽读，条款清点 19 条。

## 1. 逐份判定汇总

| 判定 | 份数 | 文件 |
| --- | --- | --- |
| 吸收（提案 SC） | 4 | DISTRIBUTED_SYSTEMS.md、MIGRATION_AND_EVOLUTION.md、THIRD_PARTY_INTEGRATION.md、NETWORK_AND_MEDIA_PROTOCOLS.md（NET 仅通用口径，其余环境绑定不迁移） |
| 仍参考 | 0 | — |
| 不迁移（整份正文） | 0 | —（不迁移部分以条款级标注） |

汇总口径：4/4 份进入 DRAFT 提案 ADV-28-SC-001（docs/agents/v1-docs-absorption-round2/adv-28/ADV-28-SC-001-architecture-integration-governance.md）；条款级 13 条吸收、3 条部分吸收（NET-01/INT-03/MIG-04 的通用口径）、3 条不迁移（NET-02/03/04 环境绑定）。

## 2. 逐份判定明细

### DISTRIBUTED_SYSTEMS.md（DST-01~06，6 条）

判定：吸收 → 提案 SPEC-ARCH-INTEGRATION-GOVERNANCE-01~06。理由：v1 全分区密度最高的一份，构成最终一致性、任务防重、超时预算与隔离降级的完整工程闭环；v2 仅在 SPEC-SYSTEM-ARCHITECTURE-05 有「定义一致性与失败边界」的原则性要求、SPEC-TRANSACTIONS-04~07 有实现侧红线，缺架构设计层的投递模式（afterCommit/Outbox）、对账闭环与级联超时规则，属真实增量。

| 来源条款 | 内容要点 | 去向 |
| --- | --- | --- |
| DST-01 | 事务外发消息、afterCommit 与本地消息表 | 吸收 → AIG-01（环境绑定 EasyVQD/表名剥离） |
| DST-02 | 消费者幂等、可重试区分与死信治理 | 吸收 → AIG-02 |
| DST-03 | 跨存储四步对账闭环与差异计数 | 吸收 → AIG-03 |
| DST-04 | 定时任务集群锁、CAS 抢占、显式超时 | 吸收 → AIG-04（实现侧红线标注 SPEC-CODE-SECURITY-11/12 引用） |
| DST-05 | 级联超时预算、lb:// 服务发现 | 吸收 → AIG-05 |
| DST-06 | 舱壁隔离与降级兜底 | 吸收 → AIG-06 |

### MIGRATION_AND_EVOLUTION.md（MIG-01~04，4 条）

判定：吸收 → 提案 SPEC-ARCH-INTEGRATION-GOVERNANCE-07~10。理由：ADR 触发条件与结构、四阶段无停机迁移、架构债偿还纪律、服务下线十步清场均为 v2 完全空白（SPEC-SYSTEM-ARCHITECTURE-04 仅要求「有 ADR 和用户明确批准」，无结构定义；v1 AGENTS.md §17 架构债台账机制无 v2 对应物）；迁移与下线条款已剥离 v1 具体库/服务/路径名，保留范式与清单。

| 来源条款 | 内容要点 | 去向 |
| --- | --- | --- |
| MIG-01 | 重大决策必须落 ADR 及触发条件 | 吸收 → AIG-07 |
| MIG-02 | 四阶段无停机迁移范式 | 吸收 → AIG-08（openGauss/data_bi 等示例剥离） |
| MIG-03 | 架构债登记与偿还纪律 | 吸收 → AIG-09（v1 台账文件路径剥离，改为活跃清单） |
| MIG-04 | 服务下线十步清场 | 部分吸收 → AIG-10（v1 种子目录/现库清理表述改为通用「前端与菜单清理断言孤儿引用为 0」） |

### THIRD_PARTY_INTEGRATION.md（INT-01~05，5 条）

判定：吸收 → 提案 SPEC-ARCH-INTEGRATION-GOVERNANCE-11~14（INT-03 通用门控原则并入 12/15）。理由：防腐层隔离、回调多层防护、外部资源生命周期联动与契约冒烟是集成治理的结构性规则；v2 仅在 SPEC-CODE-SECURITY-04/06/09 有出站 URL、fail-closed 与凭据出参红线，缺集成架构层约束，属真实增量。环境绑定（EasyVQD、terminal-gateway、具体 IP/字段名）已剥离。

| 来源条款 | 内容要点 | 去向 |
| --- | --- | --- |
| INT-01 | 防腐层、Payload 形状单测锁定、契约确认 | 吸收 → AIG-11（事故背景一句话注记保留在提案 §7） |
| INT-02 | 外呼凭据加密与回调多层防护 | 部分吸收 → AIG-12（凭据加密红线归 SPEC-CODE-SECURITY-01，不重复立条；回调防护保留） |
| INT-03 | 中转网关三重门控 | 部分吸收 → 并入 AIG-12/AIG-15（设备凭据收敛演进方向随 EasyVQD/terminal 环境绑定不迁移） |
| INT-04 | 外部资源双向同步与清理 | 吸收 → AIG-13 |
| INT-05 | 独立探活开关与契约冒烟 | 吸收 → AIG-14 |

### NETWORK_AND_MEDIA_PROTOCOLS.md（NET-01~04，4 条）

判定：部分吸收（NET-01 通用口径）→ 提案 SPEC-ARCH-INTEGRATION-GOVERNANCE-15；NET-02~04 不迁移。理由：NET 分区整体环境绑定最强（terminal-monitoring/gateway、EasyVQD、RTSP、Doris 静态段）；可迁移的只有网络分段与最小暴露的通用红线。NET-03 终端防抖与指数退避是通用模式但依赖 v2 尚不存在的设备接入域，挂起为未决点（见 context.md）。注记：CPU 打满事故背景压缩为提案 §7 一句话。

| 来源条款 | 内容要点 | 去向 |
| --- | --- | --- |
| NET-01 | 三域分段与生产最小端口收敛 | 部分吸收 → AIG-15（26/29 特批、容器网段/端口剥离，保留「联调特批限期限留痕」） |
| NET-02 | RTSP 协议白名单与并发路数上限 | 不迁移（EasyVQD/RTSP 绑定） |
| NET-03 | 终端防抖与指数退避 | 不迁移（挂起：v2 设备接入域建立时再评估） |
| NET-04 | 隧道校验与五层排障 | 不迁移（terminal-gateway 绑定；隧道门控通用原则已并入 AIG-15） |

## 3. 领域归属判定

- 建议 architecture 域（owner solution_architect）：提案 15 条围绕集成架构、迁移演进与暴露面治理，与 SPEC-SYSTEM-ARCHITECTURE/TECHNOLOGY-SELECTION 同责。
- 不建议 api 域：对外自有 API 兼容演进已由 SPEC-API-DESIGN-08 覆盖，无真实增量；外部系统契约纪律天然属于集成架构视角，单独立 api 提案会造成跨域重复。
- v1 上游关联条款（ARC-08/09/10、DEV-*、DK8-03、DBC-03、DGO-05）属 v1 05-backend/08-devops/12-dba 分区，分别由 v2 backend/deployment/database 域或第一轮提案覆盖，本单不重复吸收。

## 4. 自测记录

- 命令：py -3 .agents/tools/verify_agents.py（只读校验）。
- 结果：status FAIL，checks 1578，failed 6，报告 .artifacts/agent-system/design-validation.json；退出码 1。
- 失败项 6 条全部为他人进行中改动文件的批准内容校验（.agents/tools/git_authorization.mjs、git_authorization.test.mjs、validate_design.py、AGENTS.md、docs/standards/README.md、docs/standards/catalog.json，详见 design-validation.json failures），无一指向本单写域。
- 本单 3 个新增文件：approved content 无条目（均不在批准摘要基线内，符合预期）；local links 校验 3 条全部 PASS（design-validation.json 行 7327~7340 附近）。
- 结论：本单交付物校验通过；全局 FAIL 与本单无关，由主控侧待收敛的批准内容摘要处理。

## 5. 未决点

1. 提案编号 ADV-28-SC-001 为本单暂定编号，最终登记由主控统一去重。
2. AIG-15 的端口收敛规则与 SPEC-DOCKER-06/07（运行边界与镜像扫描）、SPEC-CODE-SECURITY-04（出站 URL 白名单）存在交叉，正文已按「以更严者为准」标注；批准后建议在 STANDARD.md 关联行固化。
3. NET-02~04 挂起，待 v2 设备/终端接入域建立时再评估。
