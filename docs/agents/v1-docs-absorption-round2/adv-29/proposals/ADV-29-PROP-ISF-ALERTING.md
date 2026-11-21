---
proposal_id: ADV-29-PROP-ISF-ALERTING（正式编号由主控登记）
status: DRAFT
source_agent: tech_writer
task_id: ADV-29
standard_id: SPEC-INTERACTION-STATE-FEEDBACK
kind: 既有规范增补（interaction 领域，owner ui_ux_designer）
current_version: 1.0.0
source_docs: v1 docs/03-interaction/DATA_VIZ_INTERACTION.md（VIX-04 全条，上轮 SC-001 未吸收）、docs/03-interaction/INTERACTION_STANDARDS.md UXP-10（降噪原则来源佐证）
problem: 已生效 SPEC-INTERACTION-STATE-FEEDBACK 九条覆盖数据三态、加载分层、轮询防打扰与状态映射收敛，但实时告警的分型号响应约束缺位：严重告警的卡片形态、堆叠上限与折叠计数、静音开关、不得遮挡操作区，一般告警仅更新角标不打断操作，以及告警媒体快照的预览与占位降级。v2 视频画面与实时告警属规划范围，实时告警组件一旦进入开发即无降噪与遮挡红线可依。
evidence: v1 VIX-04 原文条款与 UXP-10 提醒分层原则（2026-11-21 全文核验）；v2 对照：ISF-06 管状态映射不管提醒形态与降噪，SPEC-UI-VISUAL-08 管组件状态矩阵不管媒体占位特化；SC-001 提案头明确只吸收 VIX-03，VIX-04 为整条级残留，详见 disposition.md。
impact: ui_ux_designer 告警交互设计与 vue_developer 实时组件实现新增可判定验收项；SPEC-INTERACTION-STATE-FEEDBACK 规则数 9 → 10；不改动既有九条文本。
verification: 告警弹层走查：严重告警堆叠计数与折叠、静音开关、不遮挡顶部与右侧操作区；一般告警不弹窗仅角标；媒体快照大图预览、加载失败占位与「图片已清理或加载失败」类文案检查。
migration: 批准后更新 docs/standards/interaction/state-feedback.md 规则表（新增第 10 条），catalog/index 同步；按 LIFECYCLE 以新 DRAFT 版本评审，旧版本保留。
owner_review: 待 ui_ux_designer 复核
approval: null
---

# 候选增补正文：SPEC-INTERACTION-STATE-FEEDBACK 1.1.0（DRAFT，仅增补条款）

---
id: SPEC-INTERACTION-STATE-FEEDBACK
status: DRAFT
content_status: INCREMENT
version: 1.1.0
owner: ui_ux_designer
---

# 实时告警降噪增补（相对已生效 1.0.0 仅新增第 4 节一条规则）

以下一条拟追加至 SPEC-INTERACTION-STATE-FEEDBACK 第 4 节规则表末尾；既有九条与第 1～3、5～9 节文本不变，第 1 节适用范围补「实时告警弹出与降噪」触发词。

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-INTERACTION-STATE-FEEDBACK-10 | MUST | 实时告警按严重程度分层响应：严重/紧急告警用右下角固定告警卡片，同屏堆叠上限 3 条、超出折叠为计数提示，提供静音/暂停开关，绝不遮挡页面顶部与右侧操作按钮；一般/提示告警仅更新未读角标与告警列表，不弹窗打断操作；告警媒体快照支持大图预览（带告警框与类型说明），加载失败显示统一占位与可读提示，禁止破图图标 | 告警弹层走查（堆叠、折叠、静音、遮挡）；一般告警路径实测；媒体预览与失败占位检查 |

## 增补说明

- 来源剥离：v1 具体组件名（铃铛、告警弹窗组件）、MQ 事件名、跳转路径不迁移；规则按 v2 实际消息与告警通道落实。
- 与既有条款关系：ISF-06（状态映射收敛表）管告警等级色与文案映射，本条管弹出形态与降噪；ISF-04（轮询豁免清单）管自动刷新，不重叠。
- 与 UXP-10 来源一致：v1 UXP-10 的「不得遮挡当前操作、堆叠限 3 条、消失≠丢失」原则经 VIX-04 特化为可判定条款；「消失≠丢失留痕」的服务端留痕义务属消息域，不在本增补范围。

## 版本说明

1.1.0 DRAFT · 增补来源 v1 VIX-04 迁移（环境绑定已剥离）。批准后以 1.1.0 替代 1.0.0 并更新批准记录；替代生效前 1.0.0 继续有效。
