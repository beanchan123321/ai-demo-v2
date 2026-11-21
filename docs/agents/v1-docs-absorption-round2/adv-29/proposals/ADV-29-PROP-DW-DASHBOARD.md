---
proposal_id: ADV-29-PROP-DW-DASHBOARD（正式编号由主控登记）
status: DRAFT
source_agent: tech_writer
task_id: ADV-29
standard_id: SPEC-DATA-WAREHOUSE
kind: 既有规范增补（data-warehouse 领域，owner data_engineer）
current_version: 1.0.0
source_docs: v1 docs/03-interaction/DATA_VIZ_INTERACTION.md（VIX-02 只读态前端边界子句、VIX-05 看板故障隔离子句）
problem: 已生效 SPEC-DATA-WAREHOUSE-11/12 覆盖了 BI 分享的服务端权限义务与筛选器联动交互，但看板健壮性的两条前端边界缺位：多卡片看板的故障隔离（单卡片接口异常不得拖垮整个看板）与只读查看态的视觉边界（隐藏编辑手柄、全屏退出入口）。v1 该两条为事故沉淀级约束，缺位导致 BI 看板在后期接入时无验收依据。
evidence: v1 VIX-02/05 原文条款（2026-11-21 全文核验）；v2 对照：SPEC-DATA-WAREHOUSE-11/12 与 SPEC-INTERACTION-STATE-FEEDBACK-01 均未覆盖看板卡片级故障隔离与只读态前端边界，详见 disposition.md。
impact: data_engineer 与 vue_developer 在 BI 看板接入时新增两条可判定验收项；SPEC-DATA-WAREHOUSE 规则数 14 → 16；不改动既有 14 条文本。
verification: 走查注入单卡片接口超时/异常，验证隔离与局部重试；只读态检查编辑手柄隐藏、全屏退出入口与键盘退出路径；分享密码态重试提示检查。
migration: 批准后更新 docs/standards/data-warehouse/data-warehouse.md 规则表（新增第 15、16 条）与第 1 节范围描述，catalog/index 同步；按 LIFECYCLE 以新 DRAFT 版本评审，旧版本保留。
owner_review: 待 data_engineer 复核
approval: null
---

# 候选增补正文：SPEC-DATA-WAREHOUSE 1.1.0（DRAFT，仅增补条款）

---
id: SPEC-DATA-WAREHOUSE
status: DRAFT
content_status: INCREMENT
version: 1.1.0
owner: data_engineer
---

# BI 看板健壮性增补（相对已生效 1.0.0 仅新增第 4 节两条规则）

以下两条拟追加至 SPEC-DATA-WAREHOUSE 第 4 节规则表末尾；既有 14 条与第 1～3、5～9 节文本不变，第 1 节适用范围补一句「BI 看板多卡片健壮性与只读态边界」。

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-DATA-WAREHOUSE-15 | MUST | BI 看板只读查看态与编辑态有明确视觉边界：查看态隐藏全部编辑、拖拽、删除手柄；全屏模式提供悬浮退出入口并支持键盘退出；分享页密码校验失败给出友好重试提示，不裸抛异常 | 只读态手柄隐藏走查；全屏退出与键盘退出实测；密码失败重试提示检查 |
| SPEC-DATA-WAREHOUSE-16 | MUST | 多卡片看板卡片级故障隔离：单个图表卡片接口超时或异常仅在该卡片内展示局部错误与重试动作，严禁单卡片失败导致整个看板崩溃或白屏 | 注入单卡片超时/异常，验证其余卡片正常渲染且失败卡片可重试 |

## 增补说明

- 来源剥离：v1 的 /bi/view/:linkId 路径、具体组件与事件绑定不迁移，规则按 v2 实际路由与组件结构落实。
- 与既有条款关系：DW-15 与 DW-11（服务端出口权限）互补，管前端边界；DW-16 与 DW-12（卡片级加载态）同属看板卡片健壮性，一并走查。
- 通用取数三态义务仍按 SPEC-INTERACTION-STATE-FEEDBACK-01 执行；本增补不与其重叠，只约束多卡片看板的隔离边界与只读态特化约束。

## 版本说明

1.1.0 DRAFT · 增补来源 v1 VIX-02/05 残留子句迁移（环境绑定已剥离）。批准后以 1.1.0 替代 1.0.0 并更新批准记录；替代生效前 1.0.0 继续有效。
