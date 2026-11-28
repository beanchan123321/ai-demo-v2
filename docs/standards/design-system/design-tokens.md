---
id: SPEC-DESIGN-TOKENS
status: APPROVED
content_status: COMPLETE
version: 1.0.2
owner: ui_ux_designer
---

# Design Tokens

本细则批准链见 docs/agents/approvals/ADV-12-approved.json（任务 ADV-12）；批准来源与内容摘要以记录为准。

## 1. 目的和适用范围

设计变量与代码变量的命名、层级、主题和治理。触发：新视觉值、主题或令牌变化。责任单元：ui_ux_designer；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：现有Figma变量、CSS变量、TOK-01和组件需求。

输出：令牌字典、Figma/代码映射和迁移说明。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。工程现状以 AGENTS.md 技术栈基线为准：多模块微服务（common、api/*、gateway/admin-gateway），前端微前端工作区（web/apps/*、web/packages/shared），Spring Boot 4.2.0。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

通用设计原则以同领域 STANDARD.md 第3节为准；本细则只保留领域特有原则，示例数值不作正式业务预算。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-DESIGN-TOKENS-01 | MUST | 区分原始值、语义值和组件值，业务代码优先语义令牌 | 查无绕过语义层的新增硬编码 |
| SPEC-DESIGN-TOKENS-02 | MUST | 命名表达用途和状态如color.text.error，不绑定具体页面或色相 | 同用途跨页面复用 |
| SPEC-DESIGN-TOKENS-03 | MUST | 记录类型、单位、默认、主题、来源、用途和废弃替代 | 字典字段完整且引用可解析 |
| SPEC-DESIGN-TOKENS-04 | MUST | Figma变量与CSS变量一一映射，主题切换同时覆盖前景和背景 | 主题组合对比度检查 |
| SPEC-DESIGN-TOKENS-05 | MUST | 间距/排版/圆角采用项目批准尺度，不自行引入新尺度 | 新值有理由和批准状态 |
| SPEC-DESIGN-TOKENS-06 | MUST | 令牌变更列出受影响组件、对比度与迁移，旧名废弃保兼容期 | 引用查找无悬空名称 |
| SPEC-DESIGN-TOKENS-07 | MUST | TOK-01检查设计合规，Stylelint检查语法，两者分别记录 | Stylelint通过不代替令牌审查 |
| SPEC-DESIGN-TOKENS-08 | MUST | 没有令牌自动门禁脚本时明确人工映射检查，不虚构检测命令 | 报告写明检查文件和步骤 |

## 5. 实施步骤与推荐做法

1. 读取本规范对应输入及相关实现，用rg定位调用者和配置；检查版本、授权环境和本任务适用规则。
2. 盘点实际变量和硬编码，建立来源映射
3. 补齐语义和状态，提出需新增的值及影响
4. 检查主题、对比度、引用和迁移，提交设计系统评审
5. 将规则ID映射到检查结果、实际文件和原始证据，交未参与实现者复核；不适用规则说明原因和依据。

## 6. 禁止事项、失败及例外

不可访问设计变量标未核验；无批准不得将建议色板批量覆盖现有设计。不得删断言、降门槛或伪造批准变绿；例外与授权流程见 agents/CONTRACT.md 与 docs/quality/DECISIONS.md，未批准维持原规则。

## 7. 实施示例与反例

### 正常实例

color.text.error映射CSS --color-text-error，组件仅引用该变量；主题模式分别提供颜色并验算背景组合。

### 异常或反例

把每页颜色分别定义成page1-red/page2-red，或用Stylelint无错误宣称TOK-01已通过。

## 8. 验证、工具和交付验收

适用工具与命令ID见 agents/registry.json 与 agents/tools/MANUAL.md；版本/安装/调用/参数/输出/错误与许可证按需查阅，工具缺失标BLOCKED。无注册命令时记录人工检查步骤与原始证据，不虚构自动化。

可判定验收：新增令牌有类型/用途/映射/主题/状态，引用闭合且变更影响和正反例可复验。

证据目录：.artifacts/agent-system/<task>/；记录规则ID→AC→原始报告、工具退出码与未执行依据，统一字段见 docs/references/task-contract.md。

Workflow 与原始报告要求见 docs/workflows/ 与 agents/CONTRACT.md；首败与修复后复跑结果映射规则ID。

## 9. 版本、评审及维护

版本与批准链统一见 docs/standards/LIFECYCLE.md 与 docs/agents/approvals/ADV-12-approved.json；后续实质修改进入新的DRAFT版本。

关联领域总则：docs/standards/design-system/STANDARD.md（跨领域概念只引用对应责任规范，不重复阈值）。





