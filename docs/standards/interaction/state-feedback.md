---
id: SPEC-INTERACTION-STATE-FEEDBACK
status: APPROVED
content_status: COMPLETE
version: 1.1.0
owner: ui_ux_designer
---

# 交互状态与反馈规范

规划对象：Design；来源：v1 03-interaction（STA 三态/PRG 反馈进度/UXP 完成反馈/VIX-03 轮询交互），经 Bean 明确批准并入 v2（批准记录 ADV-12-APPROVAL-20261121-SPEC-EXT）。SPEC-INTERACTION-DESIGN 保持不变（管动作与焦点），本规范管数据状态与反馈机制。

## 1. 目的和适用范围

数据加载三态、进行中反馈、状态机呈现与轮询类交互。触发：新增页面/组件、取数视图、写请求、轮询或状态展示、实时告警弹出与降噪。责任单元：ui_ux_designer；实现与验收涉及 vue_developer、acceptance。

输入：页面流程、接口清单、状态枚举、组件清单。

输出：三态设计说明、加载分层选择、豁免登记清单、状态映射表、反馈文案表。

## 2. 适用技术栈与事实源

Element Plus 2.13.x 的 loading/skeleton/empty 能力优先复用，不为规范引入新反馈组件库；v1 的具体实现文件不迁移，机制按 v2 实际请求层落实。

## 3. 设计原则

反馈必须与真实数据状态一致；先复用组件库能力再补机制；每个规则可对应设计走查项或实现验收项。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-INTERACTION-STATE-FEEDBACK-01 | MUST | 取数视图完整处理加载、空、异常三态，区分请求失败与成功为空，禁止异常吞成空列表 | 三态走查：断网、空结果、慢响应各一例 |
| SPEC-INTERACTION-STATE-FEEDBACK-02 | MUST | 加载体验分层：首屏结构已知用骨架屏，局部刷新用组件 loading，全局遮罩仅兜底；骨架块数与真实布局对应 | 每个取数视图标注分层选择与理由 |
| SPEC-INTERACTION-STATE-FEEDBACK-03 | MUST | 写请求反馈快慢分离：短时完成的请求不弹全局反馈，慢请求必有反馈；并发请求共享单一反馈实例 | 短时与超时请求对照验证 |
| SPEC-INTERACTION-STATE-FEEDBACK-04 | MUST | 周期轮询与自动触发的写请求必须登记反馈豁免清单并注明理由，漏登记视为实现缺陷 | 豁免清单与轮询端点清单比对 |
| SPEC-INTERACTION-STATE-FEEDBACK-05 | MUST | 进行中文案说明具体操作（删除中、导出中、同步中等），新增可感知慢操作域同步补文案映射与单测，禁止统一文案 | 文案映射表与操作域清单核对 |
| SPEC-INTERACTION-STATE-FEEDBACK-06 | MUST | 状态到文案、颜色、图标的映射每业务域一份收敛表，组件不得散落硬编码；状态机流转以后端为权威，前端只读展示 | 映射表唯一性与组件引用检查 |
| SPEC-INTERACTION-STATE-FEEDBACK-07 | MUST | 自动刷新页面展示上次更新时间与暂停开关；用户操作中刷新不得重置用户状态；页面后台隐藏暂停轮询，切回补刷一次 | 后台标签页切换与操作中刷新实测 |
| SPEC-INTERACTION-STATE-FEEDBACK-08 | MUST | 完成反馈可验证且与数据状态一致，中间态如实告知；禁止失败后显示成功或关闭表单 | 成功、失败、超时三路径反馈核验 |
| SPEC-INTERACTION-STATE-FEEDBACK-09 | MUST | 运行态与终态视觉区分，运行态带活性标识；前端发现长期运行中状态提供刷新或反馈入口，不静默 | 状态活性标识与防御入口检查 |
| SPEC-INTERACTION-STATE-FEEDBACK-10 | MUST | 实时告警按严重程度分层响应：严重/紧急告警用右下角固定告警卡片，同屏堆叠上限 3 条、超出折叠为计数提示，提供静音/暂停开关，绝不遮挡页面顶部与右侧操作按钮；一般/提示告警仅更新未读角标与告警列表，不弹窗打断操作；告警媒体快照支持大图预览（带告警框与类型说明），加载失败显示统一占位与可读提示，禁止破图图标 | 告警弹层走查（堆叠、折叠、静音、遮挡）；一般告警路径实测；媒体预览与失败占位检查 |

## 5. 实施步骤与推荐做法

1. 设计阶段列取数视图与写请求清单，标注三态与加载分层；轮询类先登记豁免。
2. 状态枚举落收敛映射表，组件只引用表。
3. 实现按反馈机制约定接入请求层，组件不手动管理反馈实例。
4. 验收按三态、快慢、并发、后台切换、失败注入路径走查，规则 ID 映射证据。

## 6. 禁止事项、失败及例外

禁止把异常渲染为空列表；禁止给快请求叠加全局反馈；禁止未登记豁免的轮询；禁止以轻提示作为长期错误唯一载体；禁止前端伪造状态流转。例外记录规则 ID、理由、风险、替代控制、负责人、期限与用户批准来源。

## 7. 实施示例与反例

正常：列表查询失败显示错误占位加重试；导出点击后按钮 loading，超时弹「导出中，请稍候」，完成提示含结果去向。

反例：接口异常时列表显示「暂无数据」；周期轮询触发全屏遮罩闪断；所有按钮反馈均为「处理中，请稍候」。

## 8. 验证、工具和交付验收

适用工具：repository、playwright、agent-system。设计走查证据入 .artifacts/agent-system/<task>/interaction-state-feedback/；自动化测试按 SPEC-UI-AUTOMATION 执行，无法自动化的人工步骤记录原始证据。可判定验收：三态、分层、快慢、豁免、文案、映射、轮询、完成反馈、运行终态、实时告警十项均有证据。

Workflow：docs/workflows/ui-design.md。命令 ID：system-verify。

## 9. 版本、评审及维护

1.1.0 · 2026-11-21 · APPROVED · ADV-29 增补 ISF-10（实时告警分级降噪），批准 ADV-12-APPROVAL-20261121-R2；批准记录见 docs/agents/approvals/ADV-12-approved.json。
1.0.0 · 2026-11-21 · APPROVED · Bean 批准 v1 文档吸收并入 v2（本会话明确指示）；批准记录见 docs/agents/approvals/ADV-12-approved.json。关联领域总则：docs/standards/interaction/STANDARD.md；BI 可视化侧轮询与筛选交互见 SPEC-DATA-WAREHOUSE-12。
