# PRD 模板（产品需求文档）

> **模板适用**：新功能需求先落本文档再开发（对齐 SPEC-PRODUCT-REQUIREMENTS-01~08 与 SPEC-USER-STORIES-01~08）。

---

# <功能名称> 需求文档

| 项 | 内容 |
|---|---|
| 需求编号 | <域-YYYYMMDD-序号> |
| 提出人 / 日期 | |
| 所属功能域 | <功能域> |
| 优先级 | P0/P1/P2（结合价值、风险、依赖与最小交付范围，不以页面数量排期；SPEC-PRODUCT-REQUIREMENTS-07） |
| 关联文档 | <技术设计/契约/上游需求> |

## 1. 背景与目标

<业务问题、目标用户、触发条件与可观察结果；区分事实/假设/待确认（SPEC-PRODUCT-REQUIREMENTS-01）>

## 2. 用户故事

<作为<角色>，我希望<能力>，以便<价值>。逐条列出；采用角色、场景、动作、价值四要素，价值必须可观察，技术子任务归属故事，不写纯实现列表（SPEC-USER-STORIES-01/02）>

## 3. 功能范围

### 3.1 本期包含

| # | 功能点 | 说明 |
|---|---|---|

### 3.2 明确不做（Out of Scope）

<显式排除项，防范围蔓延；范围含纳入/不纳入与上下游影响，未明确的业务规则列为待决项（SPEC-PRODUCT-REQUIREMENTS-02）>

## 4. 业务规则

<逐条口径级规则；每条含唯一规则 ID、口径与适用边界；新增规则写明后须同步业务规则登记载体>

> TODO(ADV-34)：业务规则登记规范（v1 BIZ-*/C1 候选）未批准生效；生效前规则登记载体以「待对齐」描述，不伪造条款号。

## 5. 界面与交互要求

<页面/入口/权限码/关键交互；取数视图加载、空、异常三态与写请求反馈对齐 SPEC-INTERACTION-STATE-FEEDBACK-01/03/05/08；状态映射以后端为权威（SPEC-INTERACTION-STATE-FEEDBACK-06）；只写差异，复用既有约定>

## 6. 数据与接口影响

<新表/改表（SQL 正向 + 回滚，SPEC-DBA-OPERATIONS-07/09）；新端点（契约字段、鉴权与授权边界，SPEC-API-DESIGN-02/05）；MQ topic；共库影响>

## 7. 验收标准

<逐条可验证：AC 用稳定 ID + Given/When/Then，正常与异常分开编号（SPEC-ACCEPTANCE-CRITERIA-01/02）；权限覆盖未登录/无权/跨租户/对象归属（SPEC-ACCEPTANCE-CRITERIA-04）；性能阈值附单位、样本、时段、环境与数据来源（SPEC-ACCEPTANCE-CRITERIA-03），非功能指标不编造 SLA（SPEC-PRODUCT-REQUIREMENTS-06）>

## 8. 风险与依赖

<技术风险/外部依赖/需用户拍板的歧义；依赖用任务 ID 和条件表达，不只写"等后端"（SPEC-USER-STORIES-05）>

## 9. 变更记录

| 日期 | 版本 | 变更 | 作者 |
|---|---|---|---|

> 需求变更保留版本、差异、影响 AC、责任人和批准来源，不为现有失败反向降低 AC（SPEC-PRODUCT-REQUIREMENTS-08、SPEC-ACCEPTANCE-CRITERIA-08）。

