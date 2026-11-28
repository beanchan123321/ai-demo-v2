---
id: SPEC-CSS
status: APPROVED
content_status: COMPLETE
version: 1.0.0
owner: vue_developer
---

# CSS 规范

规划对象：Frontend；任务：ADV-12。细则已获Bean明确批准，自本批配置落盘起生效；批准来源与本文件内容摘要见 docs/agents/approvals/ADV-12-approved.json。既有技术栈与正式质量决策继续适用。

## 1. 目的和适用范围

Vue/CSS/SCSS样式与设计令牌。触发：样式修改或布局缺陷。责任单元：vue_developer；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：Figma、TOK-01、Stylelint配置及现有样式。

输出：受控样式变更、lint与视觉检查。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。当前JDK25、多模块Spring Boot4.2.0/Spring AI2.1.0、原生MyBatis，MySQL等中间件尚未业务接入；Vue页面尚未建立。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

规则必须能对应实际输入、实现行为和失败证据；先复用现有能力，再处理任务缺口。未知业务约束显式记录，不能将示例数值当正式业务预算。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-CSS-01 | MUST | 颜色/间距/字号等设计值使用批准令牌，例外记录来源 | TOK-01映射与硬编码审查 |
| SPEC-CSS-02 | MUST | Stylelint使用现有配置，不恢复已决定关闭的误报规则 | docs/quality/DECISIONS逐条核对 |
| SPEC-CSS-03 | MUST | 优先Flex/Grid和自然流布局，避免固定宽高遮挡真实内容 | 长内容/小屏溢出检查 |
| SPEC-CSS-04 | MUST | 选择器局部且低耦合，避免随意!important和深层Element覆盖 | 层叠影响和覆盖范围说明 |
| SPEC-CSS-05 | MUST | 响应式用内容断点和已有约定，不按单一截图写死 | 断点前后和缩放检查 |
| SPEC-CSS-06 | MUST | 焦点样式可见，禁用/错误等状态不只依赖颜色 | 键盘/对比度检查 |
| SPEC-CSS-07 | MUST | 动画优先transform/opacity并尊重reduced-motion | 布局抖动与动效设置检查 |
| SPEC-CSS-08 | MUST | lint-css允许空输入须报告无源文件，不能推断样式质量通过 | 记录匹配文件数量与命令结果 |

## 5. 实施步骤与推荐做法

1. 读取本规范对应输入及相关实现，用rg定位调用者和配置；检查版本、授权环境和本任务适用规则。
2. 定位样式源、令牌和已有布局
3. 做最小局部修改并检查全部状态
4. 运行lint-css加令牌/视觉检查，列明覆盖文件
5. 将规则ID映射到检查结果、实际文件和原始证据，交未参与实现者复核；不适用规则说明原因和依据。

## 6. 禁止事项、失败及例外

不改规则使失败消失；视觉变化无法运行需保留未验收状态。不能通过删断言、降门槛、忽略规则、伪造批准或替换目标使结果变绿。例外记录规则ID、理由、风险、替代控制、负责人、期限和用户批准来源；无批准维持原规则。Git 写操作须有用户明确授权；主控记录用户原话、仓库、会话、HEAD、有效期及精确文件摘要后执行。2026-11-22 Bean 已授权主控与项目的常态 add/commit/push/merge（工作收尾必须提交并推送 GitHub），不重复索要已有授权。机器拒绝时保留证据并处理具体原因，不绕过。删除文件、生产发布/生产数据变更仍需单独明确授权。

## 7. 实施示例与反例

### 正常实例

卡片gap引用--space-4，min-width:0允许标题换行，focus-visible保留清晰轮廓。

### 异常或反例

页面width:1440px配overflow:hidden把手机内容剪掉，或删focus outline无替代。

## 8. 验证、工具和交付验收

适用工具：repository、npm、eslint、stylelint、playwright、figma、agent-system。版本/安装/调用/参数/输出/错误与许可证见agents/tools/registry.json和docs/references/commands.md。先probe，工具缺失标BLOCKED；命令ID：lint-css。没有注册命令或相应脚本的人工检查要记录检查步骤和原始证据，不虚构自动化。

可判定验收：实际匹配样式lint通过、令牌引用合规且长内容/缩放/窄屏无非预期遮挡。

证据目录：.artifacts/agent-system/<task>/css/。至少记录任务/规范版本、实际执行者、输入摘要、命令和退出码/人工步骤、期望与实际、失败复现、复验与未覆盖。只有命令通过不能批准整个任务。

Workflow：docs/workflows/feature-development.md。原始报告保留首次失败和修复后复跑，最终结果映射到规则ID。

## 9. 版本、评审及维护

1.0.0 · 2026-11-20 · APPROVED · Bean明确批准本批完整细则；批准记录与SHA256见 docs/agents/approvals/ADV-12-approved.json。后续实质修改进入新的DRAFT版本，不能静默沿用本次批准。

关联领域总则：docs/standards/frontend/STANDARD.md。跨领域重复概念只引用对应责任规范，不能产生相反阈值。





