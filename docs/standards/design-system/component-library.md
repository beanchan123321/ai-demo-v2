---
id: SPEC-COMPONENT-LIBRARY
status: APPROVED
content_status: COMPLETE
version: 1.1.0
owner: ui_ux_designer
---

# 组件库规范

规划对象：Design；任务：ADV-12。细则已获Bean明确批准，自本批配置落盘起生效；批准来源与本文件内容摘要见 docs/agents/approvals/ADV-12-approved.json。既有技术栈与正式质量决策继续适用。

## 1. 目的和适用范围

Figma组件、Element Plus复用和设计系统组件治理。触发：重复交互、公共组件新增或API变化。责任单元：ui_ux_designer；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：现有库搜索结果、业务需求、令牌与交互规范。

输出：组件规格、变体/API/状态/可访问性和映射。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。当前JDK25、多模块Spring Boot4.2.0/Spring AI2.1.0、原生MyBatis，MySQL等中间件尚未业务接入；Vue页面尚未建立。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

规则必须能对应实际输入、实现行为和失败证据；先复用现有能力，再处理任务缺口。未知业务约束显式记录，不能将示例数值当正式业务预算。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-COMPONENT-LIBRARY-01 | MUST | 先复用Element Plus和现有项目组件，新增组件须说明现有不足 | 提供复用评估和最小扩展范围 |
| SPEC-COMPONENT-LIBRARY-02 | MUST | 组件按职责单一设计，区分基础/业务组件，避免隐含跨业务依赖 | 依赖和数据拥有者明确 |
| SPEC-COMPONENT-LIBRARY-03 | MUST | 定义props/事件/slots或Figma属性、默认值、约束与受控状态 | 设计属性与实现API对应 |
| SPEC-COMPONENT-LIBRARY-04 | MUST | 状态包括default/hover/focus/pressed/disabled/loading/error按适用列出 | 状态矩阵无缺失 |
| SPEC-COMPONENT-LIBRARY-05 | MUST | 可访问名称、键盘操作和焦点恢复写入组件契约 | 无鼠标交互用例 |
| SPEC-COMPONENT-LIBRARY-06 | MUST | 尺寸与变体取自需求，避免组合爆炸，禁用组合有说明 | 所有有效组合可定位实例 |
| SPEC-COMPONENT-LIBRARY-07 | MUST | 视觉使用语义令牌，组件内不复制全局业务状态 | 令牌引用和状态依赖检查 |
| SPEC-COMPONENT-LIBRARY-08 | MUST | 破坏性API改动有版本、使用处清单、迁移和回归 | 调用处全部找到并验证 |
| SPEC-COMPONENT-LIBRARY-09 | MUST | 可复用交互组件清单以设计规范页为准并保持同步：Button、Tag、Badge、Input、Card、StatCard/KpiCard、NavItemLight、PageHeader、TableRow、ActivityItem、CapabilityCard、Sparkline、LogoMark，以及系统管理沉淀的 System/Action（主/次 × Default/Hover/Pressed）、System/SmartInput、System/Sortable header、System/Icon、System/PageHeader、System/PromptCard、时间范围筛选、详情弹窗模板；新增或改版列表页先复用清单内组件，缺件先补组件再回写清单 | 对照清单逐项确认组件存在且被页面实例引用；新增页面无清单外的重复造件；清单变更与设计规范页同一任务内同步 |

## 5. 实施步骤与推荐做法

1. 读取本规范对应输入及相关实现，用rg定位调用者和配置；检查版本、授权环境和本任务适用规则。
2. 搜索库与使用处确定复用边界
3. 写API、变体和键盘状态，并组装示例
4. 核对Figma/代码状态和迁移，交Design与Frontend共同复核
5. 将规则ID映射到检查结果、实际文件和原始证据，交未参与实现者复核；不适用规则说明原因和依据。

## 6. 禁止事项、失败及例外

组件不足可提交缺口，不为短期任务复制整套库；禁止在页面里重画清单内已有组件的近似替代件；无源码组件时明确仅完成设计规格。不能通过删断言、降门槛、忽略规则、伪造批准或替换目标使结果变绿。例外记录规则ID、理由、风险、替代控制、负责人、期限和用户批准来源；无批准维持原规则。Git 写操作须有用户明确授权；主控记录用户原话、仓库、会话、HEAD、有效期及精确文件摘要后执行。2026-11-22 Bean 已授权主控与项目的常态 add/commit/push/merge（工作收尾必须提交并推送 GitHub），不重复索要已有授权。机器拒绝时保留证据并处理具体原因，不绕过。删除文件、生产发布/生产数据变更仍需单独明确授权。

## 7. 实施示例与反例

### 正常实例

基于既有Button规范定义loading期间防重复提交且保留可访问名称；数据保存仍由页面流程负责。系统管理页的按钮直接实例化 System/Action 的主/次变体，列表页排序头复用 System/Sortable header，时间筛选复用清单内时间范围组件，详情弹窗复用详情弹窗模板。

### 异常或反例

公共按钮直接读取知识库store并调用删除API，导致业务耦合和复用困难。页面自行拼一个 292×32 的时间选择器而不复用清单内组件；操作列另造一套排序箭头。

## 8. 验证、工具和交付验收

适用工具：repository、figma、playwright、agent-system。版本/安装/调用/参数/输出/错误与许可证见agents/tools/registry.json和docs/references/commands.md。先probe，工具缺失标BLOCKED；命令ID：system-verify。没有注册命令或相应脚本的人工检查要记录检查步骤和原始证据，不虚构自动化。

可判定验收：复用理由、属性、事件、状态、键盘、令牌及迁移齐全，每个变体有明确使用场景。

证据目录：.artifacts/agent-system/<task>/component-library/。至少记录任务/规范版本、实际执行者、输入摘要、命令和退出码/人工步骤、期望与实际、失败复现、复验与未覆盖。只有命令通过不能批准整个任务。

Workflow：docs/workflows/ui-design.md。原始报告保留首次失败和修复后复跑，最终结果映射到规则ID。

## 9. 版本、评审及维护

1.1.0 · 2026-11-23 · APPROVED · 新增 SPEC-COMPONENT-LIBRARY-09（可复用交互组件清单：基础组件 + 系统管理沉淀的 System/Action、SmartInput、Sortable header、Icon、PageHeader、PromptCard、时间范围筛选、详情弹窗模板；清单与设计规范页同步）。2026-11-23 Bean 会话指示系统管理的可复用交互组件应放进设计规范并同步；来源为 Bean 会话指示，未新增批准记录。
1.0.0 · 2026-11-20 · APPROVED · Bean明确批准本批完整细则；批准记录与SHA256见 docs/agents/approvals/ADV-12-approved.json。后续实质修改进入新的DRAFT版本，不能静默沿用本次批准。

关联领域总则：docs/standards/design-system/STANDARD.md。跨领域重复概念只引用对应责任规范，不能产生相反阈值。





