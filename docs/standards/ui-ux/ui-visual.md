---
id: SPEC-UI-VISUAL
status: APPROVED
content_status: COMPLETE
version: 1.0.0
owner: ui_ux_designer
---

# UI 视觉规范

规划对象：Design；任务：ADV-12。细则已获Bean明确批准，自本批配置落盘起生效；批准来源与本文件内容摘要见 docs/agents/approvals/ADV-12-approved.json。既有技术栈与正式质量决策继续适用。

## 1. 目的和适用范围

界面布局、色彩、排版、图标与视觉状态。触发：新增页面或视觉调整。责任单元：ui_ux_designer；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：REQ、官方Figma节点、现有令牌和组件。

输出：页面状态设计、视觉说明和检查记录。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。当前JDK25、多模块Spring Boot4.2.0/Spring AI2.1.0、原生MyBatis，MySQL等中间件尚未业务接入；Vue页面尚未建立。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

规则必须能对应实际输入、实现行为和失败证据；先复用现有能力，再处理任务缺口。未知业务约束显式记录，不能将示例数值当正式业务预算。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-UI-VISUAL-01 | MUST | 以HMQcM06vmEIs2vjctF2Hjo为唯一设计文件，引用具体页面/节点与版本 | 设计来源可打开且节点匹配任务 |
| SPEC-UI-VISUAL-02 | MUST | 色彩、间距、字号、圆角、阴影引用语义令牌，未知值先登记缺口 | 节点变量绑定与代码变量映射 |
| SPEC-UI-VISUAL-03 | MUST | 文本层级和内容密度清晰，标题、正文、辅助和错误有明确用途 | 真实内容长短样本检查 |
| SPEC-UI-VISUAL-04 | MUST | 正文对比度目标4.5:1，大字3:1，控件/焦点3:1；阈值作为待审准则 | 记录前景/背景颜色和计算结果 |
| SPEC-UI-VISUAL-05 | MUST | 状态不能仅靠颜色表达，提供文字/图标/形状 | 色觉差异与灰度走查 |
| SPEC-UI-VISUAL-06 | MUST | 图标含义统一，纯图标操作有可访问名称，装饰图不重复朗读 | 可访问树和提示检查 |
| SPEC-UI-VISUAL-07 | MUST | 长文本、中文、英文、数字与空数据不破坏布局 | 极长名称和缩放200%截图 |
| SPEC-UI-VISUAL-08 | MUST | loading/empty/error/disabled/focus/selected完整且不闪动布局 | 状态矩阵逐个设计与标注 |

## 5. 实施步骤与推荐做法

1. 读取本规范对应输入及相关实现，用rg定位调用者和配置；检查版本、授权环境和本任务适用规则。
2. 读取官方节点和现有组件/令牌，确认真实内容
3. 构建布局层级及全部视觉状态，计算关键对比度
4. 按指定视口和长内容检查并记录需修复节点
5. 将规则ID映射到检查结果、实际文件和原始证据，交未参与实现者复核；不适用规则说明原因和依据。

## 6. 禁止事项、失败及例外

设计源缺失先报告缺口并形成明确待审方案；不得将临时截图当已批准Figma设计。不能通过删断言、降门槛、忽略规则、伪造批准或替换目标使结果变绿。例外记录规则ID、理由、风险、替代控制、负责人、期限和用户批准来源；无批准维持原规则。Git 写操作须有用户明确授权；主控记录用户原话、仓库、会话、HEAD、有效期及精确文件摘要后执行。2026-11-22 Bean 已授权主控与项目的常态 add/commit/push/merge（工作收尾必须提交并推送 GitHub），不重复索要已有授权。机器拒绝时保留证据并处理具体原因，不绕过。删除文件、生产发布/生产数据变更仍需单独明确授权。

## 7. 实施示例与反例

### 正常实例

危险删除按钮保留文字“删除”，错误状态同时有图标和说明；正文使用语义text-primary和surface-default，并记录对比度。

### 异常或反例

用红色边框独自表示错误、未提供文本原因，或直接写随机十六进制色值。

## 8. 验证、工具和交付验收

适用工具：repository、figma、playwright、agent-system。版本/安装/调用/参数/输出/错误与许可证见agents/tools/registry.json和references/commands.md。先probe，工具缺失标BLOCKED；命令ID：system-verify。没有注册命令或相应脚本的人工检查要记录检查步骤和原始证据，不虚构自动化。

可判定验收：全部页面状态、令牌和关键对比度可查，真实内容与200%缩放无功能丢失；本仓库无页面时不得报告已UI验收。

证据目录：.artifacts/agent-system/<task>/ui-visual/。至少记录任务/规范版本、实际执行者、输入摘要、命令和退出码/人工步骤、期望与实际、失败复现、复验与未覆盖。只有命令通过不能批准整个任务。

Workflow：docs/workflows/ui-design.md。原始报告保留首次失败和修复后复跑，最终结果映射到规则ID。

## 9. 版本、评审及维护

1.0.0 · 2026-11-20 · APPROVED · Bean明确批准本批完整细则；批准记录与SHA256见 docs/agents/approvals/ADV-12-approved.json。后续实质修改进入新的DRAFT版本，不能静默沿用本次批准。

关联领域总则：docs/standards/ui-ux/STANDARD.md。跨领域重复概念只引用对应责任规范，不能产生相反阈值。





