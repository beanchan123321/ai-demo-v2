---
id: SPEC-CSS
status: APPROVED
content_status: COMPLETE
version: 1.0.2
owner: vue_developer
---

# CSS 规范

本细则批准链见 docs/agents/approvals/ADV-12-approved.json（任务 ADV-12）；批准来源与内容摘要以记录为准。

## 1. 目的和适用范围

Vue/CSS/SCSS样式与设计令牌。触发：样式修改或布局缺陷。责任单元：vue_developer；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：Figma、TOK-01、Stylelint配置及现有样式。

输出：受控样式变更、lint与视觉检查。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。工程现状以 AGENTS.md 技术栈基线为准：多模块微服务（common、api/*、gateway/admin-gateway），前端微前端工作区（web/apps/*、web/packages/shared），Spring Boot 4.2.0。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

通用设计原则以同领域 STANDARD.md 第3节为准；本细则只保留领域特有原则，示例数值不作正式业务预算。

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

不改规则使失败消失；视觉变化无法运行需保留未验收状态。不得删断言、降门槛或伪造批准变绿；例外与授权流程见 agents/CONTRACT.md 与 docs/quality/DECISIONS.md，未批准维持原规则。

## 7. 实施示例与反例

### 正常实例

卡片gap引用--space-4，min-width:0允许标题换行，focus-visible保留清晰轮廓。

### 异常或反例

页面width:1440px配overflow:hidden把手机内容剪掉，或删focus outline无替代。

## 8. 验证、工具和交付验收

适用工具与命令ID见 agents/registry.json 与 agents/tools/MANUAL.md；版本/安装/调用/参数/输出/错误与许可证按需查阅，工具缺失标BLOCKED。无注册命令时记录人工检查步骤与原始证据，不虚构自动化。

可判定验收：实际匹配样式lint通过、令牌引用合规且长内容/缩放/窄屏无非预期遮挡。

证据目录：.artifacts/agent-system/<task>/；记录规则ID→AC→原始报告、工具退出码与未执行依据，统一字段见 docs/references/task-contract.md。

Workflow 与原始报告要求见 docs/workflows/ 与 agents/CONTRACT.md；首败与修复后复跑结果映射规则ID。

## 9. 版本、评审及维护

版本与批准链统一见 docs/standards/LIFECYCLE.md 与 docs/agents/approvals/ADV-12-approved.json；后续实质修改进入新的DRAFT版本。

关联领域总则：docs/standards/frontend/STANDARD.md（跨领域概念只引用对应责任规范，不重复阈值）。





