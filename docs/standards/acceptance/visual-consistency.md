---
id: SPEC-VISUAL-CONSISTENCY
status: APPROVED
content_status: COMPLETE
version: 1.0.2
owner: acceptance
---

# 视觉一致性规范

本细则批准链见 docs/agents/approvals/ADV-12-approved.json（任务 ADV-12）；批准来源与内容摘要以记录为准。

## 1. 目的和适用范围

实际界面与官方Figma/令牌的一致性比较。触发：视觉交付、设计变更或回归。责任单元：acceptance；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：官方节点及模式、页面版本、字体/内容/视口。

输出：成对截图、差异清单和判定。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。工程现状以 AGENTS.md 技术栈基线为准：多模块微服务（common、api/*、gateway/admin-gateway），前端微前端工作区（web/apps/*、web/packages/shared），Spring Boot 4.2.0。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

通用设计原则以同领域 STANDARD.md 第3节为准；本细则只保留领域特有原则，示例数值不作正式业务预算。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-VISUAL-CONSISTENCY-01 | MUST | 先对齐视口、缩放、字体、数据、主题和状态再比较 | 差异条件记录完整 |
| SPEC-VISUAL-CONSISTENCY-02 | MUST | 使用同一官方Figma节点及版本，不用过期导出当依据 | 设计来源与截图可追踪 |
| SPEC-VISUAL-CONSISTENCY-03 | MUST | 检查布局层级、尺寸、间距、排版、颜色、图标和组件变体 | 每差异定位节点/元素 |
| SPEC-VISUAL-CONSISTENCY-04 | MUST | 容差由任务约定和渲染差异解释，不能临时放宽使通过 | 容差有依据和批准状态 |
| SPEC-VISUAL-CONSISTENCY-05 | MUST | 令牌绑定一致性与截图分别检查，像素近似不能掩盖硬编码 | 变量映射与实际样式证据 |
| SPEC-VISUAL-CONSISTENCY-06 | MUST | 动态内容/动画冻结或限定遮罩，遮罩不得覆盖关键功能 | 遮罩范围和理由可审 |
| SPEC-VISUAL-CONSISTENCY-07 | MUST | 截图差异是辅助证据，语义/可访问/交互仍独立核对 | 不会只凭diff比例判全部完成 |
| SPEC-VISUAL-CONSISTENCY-08 | MUST | 修复后重取实际截图，不能编辑截图冒充应用结果 | 原始截图和版本摘要保留 |

## 5. 实施步骤与推荐做法

1. 读取本规范对应输入及相关实现，用rg定位调用者和配置；检查版本、授权环境和本任务适用规则。
2. 对齐设计与页面环境并取成对原始截图
3. 逐项核对布局/令牌/字体及差异
4. 解释渲染容差，记录真实缺陷并复验
5. 将规则ID映射到检查结果、实际文件和原始证据，交未参与实现者复核；不适用规则说明原因和依据。

## 6. 禁止事项、失败及例外

设计节点或页面不可用标BLOCKED；无依据不能声称像素一致。不得删断言、降门槛或伪造批准变绿；例外与授权流程见 agents/CONTRACT.md 与 docs/quality/DECISIONS.md，未批准维持原规则。

## 7. 实施示例与反例

### 正常实例

同宽同主题下比较表格列宽和错误提示，图标抗锯齿差异单独解释，按钮缺失判功能/视觉缺陷。

### 异常或反例

用不同内容和宽度截图比较，再裁掉错误区域降低差异。

## 8. 验证、工具和交付验收

适用工具与命令ID见 agents/registry.json 与 agents/tools/MANUAL.md；版本/安装/调用/参数/输出/错误与许可证按需查阅，工具缺失标BLOCKED。无注册命令时记录人工检查步骤与原始证据，不虚构自动化。

可判定验收：成对截图条件一致、关键差异闭环、容差可解释且令牌/语义另有证据。

证据目录：.artifacts/agent-system/<task>/；记录规则ID→AC→原始报告、工具退出码与未执行依据，统一字段见 docs/references/task-contract.md。

Workflow 与原始报告要求见 docs/workflows/ 与 agents/CONTRACT.md；首败与修复后复跑结果映射规则ID。

## 9. 版本、评审及维护

版本与批准链统一见 docs/standards/LIFECYCLE.md 与 docs/agents/approvals/ADV-12-approved.json；后续实质修改进入新的DRAFT版本。

关联领域总则：docs/standards/README.md。跨领域重复概念只引用对应责任规范，不能产生相反阈值。





