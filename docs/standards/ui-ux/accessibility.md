---
id: SPEC-UI-ACCESSIBILITY
status: APPROVED
content_status: COMPLETE
version: 1.0.0
owner: ui_ux_designer
---

# 可访问性底线规范

规划对象：Design；来源：v1 03-interaction/ACCESSIBILITY.md（A11Y v1.0）；定位为内部管理平台的新增代码强制底线，本规范与既有无障碍主题规则显式分工，不重复定义。

2026-11-21 Bean 会话内确认领域 owner 复核通过并批准生效，批准记录见 docs/agents/approvals/ADV-12-approved.json（扩展留档 docs/agents/approvals/ADV-12-APPROVAL-20261121-DSG.json）。

## 1. 目的和适用范围

新增页面与组件的无障碍最低底线。适用：新增代码强制；不追溯存量改造；Element Plus 等第三方组件内部行为不在整改范围；本项目不承诺 WCAG 全量合规，后续若启动系统化改造以本规范为起点升版。责任单元：ui_ux_designer；实现与验收涉及 vue_developer、acceptance。

分工声明（去重红线）：对比度阈值与计算核验以 SPEC-UI-VISUAL-04 为权威；状态非纯颜色表达以 SPEC-UI-VISUAL-05 为权威；图标可访问名称以 SPEC-UI-VISUAL-06 为权威；组件级键盘操作与焦点恢复契约以 SPEC-COMPONENT-LIBRARY-05 为权威；触控目标尺寸以 SPEC-RESPONSIVE-DESIGN-04 为权威。本规范不重述上述阈值，只补页面层增量。

输入：页面主流程定义、错误文案清单、时间字段清单。

输出：键盘主流程说明、文案规范核对记录、无障碍聚合验收清单勾选结果。

## 2. 适用技术栈与事实源

Element Plus 2.13.x 原生可访问性行为优先复用；token 体系保证对比度基线。外部参考 W3C WCAG 2.2 仅作升版时的对照基线，本轮不作为合规目标。

## 3. 设计原则

底线思维：不求全量合规，但新增内容不引入新的不可达/不可读；可访问性核验聚合到一份清单执行，避免散查漏项。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-UI-ACCESSIBILITY-01 | MUST | 页面主流程键盘可达：新页面主流程（查询/翻页/打开表单/提交）不依赖鼠标可完成；表单提交支持回车；弹窗 ESC 关闭；焦点在弹窗打开时进入、关闭时归还触发元素（组件级细节按 SPEC-COMPONENT-LIBRARY-05 契约） | Tab 路径实测主流程；弹窗焦点归还核查 |
| SPEC-UI-ACCESSIBILITY-02 | MUST | 文案直白：错误提示说明「发生了什么+怎么办」，避免纯代码错误；相对时间展示（如「3 分钟前」）附带绝对时间 tooltip；时间格式按 SPEC-UI-TABLE-02 口径 | 错误文案样本核对结构；相对时间 tooltip 实测 |
| SPEC-UI-ACCESSIBILITY-03 | MUST | 无障碍聚合验收：页面验收按聚合清单逐项核验——SPEC-UI-VISUAL-04（对比度）、05（双编码）、06（图标名称）、SPEC-COMPONENT-LIBRARY-05（键盘/焦点）、SPEC-RESPONSIVE-DESIGN-04（触控目标）、本规范 01/02；清单随任务包交付，不散查 | 清单勾选完整且每项可回溯证据 |

## 5. 实施步骤与推荐做法

1. 设计阶段列页面主流程清单并标注键盘路径；表单与弹层先定焦点行为再画状态。
2. 错误文案按「发生了什么+怎么办」模板写，联调时按真实错误码补充映射。
3. 验收前把聚合清单并入任务包 AC，逐项留证据。

## 6. 禁止事项、失败及例外

禁止把主流程做成仅鼠标可达；禁止纯代码或纯英文错误文案直出用户界面；禁止相对时间无绝对时间提示；禁止跳过聚合清单仅抽查个别项宣称无障碍通过；禁止借本规范追溯改造存量页面（升版另行批准）。例外须记录规则 ID、理由、风险、补偿、责任、期限和批准来源。

## 7. 实施示例与反例

正常：告警列表查询/翻页全程 Tab 可达；删除失败提示「删除失败：该设备有进行中任务，请先停止任务后重试」；列表时间列 hover 显示完整时间戳。

反例：筛选区仅点击可触发、键盘无法提交；错误提示只有「Error 500」；列表显示「3 分钟前」但无绝对时间提示。

## 8. 验证、工具和交付验收

设计交付含键盘主流程说明与文案核对记录；实现验收以 Tab 路径实测为主，读屏核验按需标注边界。工具：repository（代码核对）、playwright（键盘路径实测）。运行证据写 .artifacts/agent-system/<task>/。交付至少包含任务/规范版本、范围、规则 ID→AC→原始证据、未执行依据、风险与复验。

## 9. 版本、评审及维护

1.0.0 DRAFT：由 v1 A11Y v1.0 转写并按去重红线裁剪为 3 条真增量；2026-11-21 Bean 会话内确认领域 owner 复核通过并批准生效，批准记录见 docs/agents/approvals/ADV-12-approved.json（扩展留档 docs/agents/approvals/ADV-12-APPROVAL-20261121-DSG.json）。后续变更遵循 ../LIFECYCLE.md。
