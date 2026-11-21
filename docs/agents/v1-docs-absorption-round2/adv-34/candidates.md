# ADV-34 迁移候选包（待 Bean 批准）

状态：DRAFT 候选清单；本文件仅为评估结论，docs/templates/ 未创建、未写入任何内容。

## 批准后动作

1. 创建 docs/templates/ 目录并迁入下表「改写后入库」模板（唯一写者执行，逐份留 SHA256）；
2. 每份模板头部「模板适用」引用换 v2 生效规范；配套规范未批准前，对应模板暂缓入库（第一批顺序随规范批准走）；
3. 与 ADV-32 未决点 ① 归并：PM_RELEASE_CHECKLIST 随 ADV-32-SC-001 批准路径走。

## 候选清单

| 优先级 | 模板 | 落地形态 | 配套规范 | 备注 |
| --- | --- | --- | --- | --- |
| 1 | THREAT-MODELING-TEMPLATE.md | 重写后入库 | ADV-31-SC-001（SGO-01） | 采纳 ADV-31 建议与本地化要点 |
| 1 | PM-RELEASE-CHECKLIST-TEMPLATE.md | 本地化改写 | ADV-32-SC-001（RCM-04 门禁） | 与 ADV-32 未决点归并 |
| 1 | DBA-CHANGE-REVIEW-TEMPLATE.md | 本地化改写 | 已生效 SPEC-DBA-OPERATIONS | 剥离表名/IP，条款号对齐 DBA 规则 |
| 1 | ADR-TEMPLATE.md | 本地化改写 | ADV-28-SC-001（批准后） | 引用换 v2 架构规范 |
| 2 | DELIVERY-TEMPLATE.md | 本地化改写 | SPEC-DELIVERY-ACCEPTANCE | 23 项清单按 v2 门禁重排，工作量最大 |
| 2 | BUG-REPORT-TEMPLATE.md | 本地化改写 | SPEC-OBSERVABILITY-OPERATIONS（OB-07 事故模式） | 环境枚举换 v2 |
| 2 | TEST-CASE-TEMPLATE.md | 本地化改写 | testing 域细则组 | 三视角/API 造数纪律保留 |
| 2 | PRD-TEMPLATE.md | 本地化改写 | product 域规范组 | BIZ 引用随 C1 候选落地 |
| 2 | DESIGN-TEMPLATE.md | 本地化改写 | architecture/backend 域规范组 | 全部条款引用换 v2 |
| 2 | BA-REQUIREMENT-SPEC-TEMPLATE.md | 本地化改写 | product 域（C1 候选关联） | 泳道/词典/状态机结构保留 |
| — | PRIVATE-DELIVERY-HANDOVER-TEMPLATE.md | 不迁移 | — | v2 无私有化交付阶段 |
| — | UX-DESIGN-REVIEW-TEMPLATE.md | 不迁移（Bean 可改判） | SPEC-INTERACTION-STATE-FEEDBACK | 如需走查单建议按 ISF 规则重写 |

## 关联登记

- 10 份未覆盖文件补判任务：建议挂 ADV-27 建新任务（见 disposition.md 第 5 节），批准候选包时一并决策。
