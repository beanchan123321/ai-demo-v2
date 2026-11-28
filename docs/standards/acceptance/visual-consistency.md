---
id: SPEC-VISUAL-CONSISTENCY
status: APPROVED
content_status: COMPLETE
version: 1.0.0
owner: acceptance
---

# 视觉一致性规范

规划对象：Acceptance；任务：ADV-12。细则已获Bean明确批准，自本批配置落盘起生效；批准来源与本文件内容摘要见 docs/agents/approvals/ADV-12-approved.json。既有技术栈与正式质量决策继续适用。

## 1. 目的和适用范围

实际界面与官方Figma/令牌的一致性比较。触发：视觉交付、设计变更或回归。责任单元：acceptance；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：官方节点及模式、页面版本、字体/内容/视口。

输出：成对截图、差异清单和判定。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。当前JDK25、多模块Spring Boot4.2.0/Spring AI2.1.0、原生MyBatis，MySQL等中间件尚未业务接入；Vue页面尚未建立。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

规则必须能对应实际输入、实现行为和失败证据；先复用现有能力，再处理任务缺口。未知业务约束显式记录，不能将示例数值当正式业务预算。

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

设计节点或页面不可用标BLOCKED；无依据不能声称像素一致。不能通过删断言、降门槛、忽略规则、伪造批准或替换目标使结果变绿。例外记录规则ID、理由、风险、替代控制、负责人、期限和用户批准来源；无批准维持原规则。Git 写操作须有用户明确授权；主控记录用户原话、仓库、会话、HEAD、有效期及精确文件摘要后执行。2026-11-22 Bean 已授权主控与项目的常态 add/commit/push/merge（工作收尾必须提交并推送 GitHub），不重复索要已有授权。机器拒绝时保留证据并处理具体原因，不绕过。删除文件、生产发布/生产数据变更仍需单独明确授权。

## 7. 实施示例与反例

### 正常实例

同宽同主题下比较表格列宽和错误提示，图标抗锯齿差异单独解释，按钮缺失判功能/视觉缺陷。

### 异常或反例

用不同内容和宽度截图比较，再裁掉错误区域降低差异。

## 8. 验证、工具和交付验收

适用工具：repository、agent-system、playwright、newman、figma。版本/安装/调用/参数/输出/错误与许可证见agents/tools/registry.json和docs/references/commands.md。先probe，工具缺失标BLOCKED；命令ID：system-verify。没有注册命令或相应脚本的人工检查要记录检查步骤和原始证据，不虚构自动化。

可判定验收：成对截图条件一致、关键差异闭环、容差可解释且令牌/语义另有证据。

证据目录：.artifacts/agent-system/<task>/visual-consistency/。至少记录任务/规范版本、实际执行者、输入摘要、命令和退出码/人工步骤、期望与实际、失败复现、复验与未覆盖。只有命令通过不能批准整个任务。

Workflow：docs/workflows/responsive-check.md。原始报告保留首次失败和修复后复跑，最终结果映射到规则ID。

## 9. 版本、评审及维护

1.0.0 · 2026-11-20 · APPROVED · Bean明确批准本批完整细则；批准记录与SHA256见 docs/agents/approvals/ADV-12-approved.json。后续实质修改进入新的DRAFT版本，不能静默沿用本次批准。

关联领域总则：docs/standards/README.md。跨领域重复概念只引用对应责任规范，不能产生相反阈值。





