# 测试用例模板

> **模板适用**：功能测试用例（人工执行）与自动化测试设计共用（对齐 SPEC-TEST-CASES-01~08、SPEC-TEST-STRATEGY 与 SPEC-ACCEPTANCE-CRITERIA）。

---

# <功能名称> 测试用例

| 项 | 内容 |
|---|---|
| 用例集编号 | <TC-域-YYYYMMDD> |
| 关联 PRD/设计 | |
| 覆盖模块 | <后端模块/前端页面> |
| 执行环境 | <本地 / <目标环境> / CI> |

## 1. 前置条件

<账号（三视角：超管/域角色/无权限，SPEC-AUTHORIZATION-01/03）；数据准备（API 造数，禁止 DB 直插；数据无生产敏感内容，SPEC-TEST-CASES-04）；环境状态>

## 2. 用例表

| # | 分类 | 用例名 | 前置 | 步骤 | 预期 | 优先级 | 结果 |
|---|---|---|---|---|---|---|---|

分类建议（按序覆盖）：

- **正常路径**：主流程每条；
- **边界**：分页边界、长度上限（前端与 DDL 对齐 SPEC-PRODUCT-REQUIREMENTS-05）、空值/留空语义（SPEC-API-DESIGN-02）；
- **异常**：必填校验、服务端错误三态（SPEC-INTERACTION-STATE-FEEDBACK-01）、网络失败重试（SPEC-INTERACTION-STATE-FEEDBACK-08）；
- **权限**：三视角渲染与接口双重验证（SPEC-AUTHORIZATION-03/07 + SPEC-API-DESIGN-05）；
- **并发/状态**：双击提交幂等、状态机流转与并发收敛（SPEC-BUSINESS-PROCESS-04/07）；
- **回归**：受影响既有功能（SPEC-REGRESSION-TESTING-02）。

## 3. 自动化映射

| 用例# | 自动化类型 | 落点 | 状态 |
|---|---|---|---|
| | JUnit（Maven verify）/ Vitest / Playwright | <测试类/文件路径> | |

## 4. GUI 验证注意事项（如适用）

<按 SPEC-UI-AUTOMATION 选择器与等待纪律核对：弹窗遮罩、确认框等待、状态断言；状态到文案/颜色映射对齐 SPEC-INTERACTION-STATE-FEEDBACK-06>

## 5. 执行记录

| 日期 | 环境 | 执行人 | 通过/失败 | 缺陷单 |
|---|---|---|---|---|

> 执行要求：用例互相独立、可并行重跑（SPEC-TEST-CASES-05）；断言覆盖状态码、结构、关键值与副作用（SPEC-TEST-CASES-03）；自动化失败保留期望/实际、日志/trace 与输入，敏感值脱敏（SPEC-TEST-CASES-07）。

