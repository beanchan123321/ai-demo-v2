---
id: SPEC-COMPONENT-LIBRARY
status: APPROVED
content_status: COMPLETE
version: 1.1.2
owner: ui_ux_designer
---

# 组件库规范

本细则批准链见 docs/agents/approvals/ADV-12-approved.json（任务 ADV-12）；批准来源与内容摘要以记录为准。

## 1. 目的和适用范围

Figma组件、Element Plus复用和设计系统组件治理。触发：重复交互、公共组件新增或API变化。责任单元：ui_ux_designer；协作范围见agents/registry.json，规范责任不自动授予业务文件写权。

输入：现有库搜索结果、业务需求、令牌与交互规范。

输出：组件规格、变体/API/状态/可访问性和映射。

## 2. 适用技术栈与事实源

根pom.xml/package.json、AGENTS.md及docs/quality/DECISIONS.md优先。工程现状以 AGENTS.md 技术栈基线为准：多模块微服务（common、api/*、gateway/admin-gateway），前端微前端工作区（web/apps/*、web/packages/shared），Spring Boot 4.2.0。不为规范引入新框架、工具或统一包结构。

## 3. 设计原则

通用设计原则以同领域 STANDARD.md 第3节为准；本细则只保留领域特有原则，示例数值不作正式业务预算。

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

组件不足可提交缺口，不为短期任务复制整套库；禁止在页面里重画清单内已有组件的近似替代件；无源码组件时明确仅完成设计规格。不得删断言、降门槛或伪造批准变绿；例外与授权流程见 agents/CONTRACT.md 与 docs/quality/DECISIONS.md，未批准维持原规则。

## 7. 实施示例与反例

### 正常实例

基于既有Button规范定义loading期间防重复提交且保留可访问名称；数据保存仍由页面流程负责。系统管理页的按钮直接实例化 System/Action 的主/次变体，列表页排序头复用 System/Sortable header，时间筛选复用清单内时间范围组件，详情弹窗复用详情弹窗模板。

### 异常或反例

公共按钮直接读取知识库store并调用删除API，导致业务耦合和复用困难。页面自行拼一个 292×32 的时间选择器而不复用清单内组件；操作列另造一套排序箭头。

## 8. 验证、工具和交付验收

适用工具与命令ID见 agents/registry.json 与 agents/tools/MANUAL.md；版本/安装/调用/参数/输出/错误与许可证按需查阅，工具缺失标BLOCKED。无注册命令时记录人工检查步骤与原始证据，不虚构自动化。

可判定验收：复用理由、属性、事件、状态、键盘、令牌及迁移齐全，每个变体有明确使用场景。

证据目录：.artifacts/agent-system/<task>/；记录规则ID→AC→原始报告、工具退出码与未执行依据，统一字段见 docs/references/task-contract.md。

Workflow 与原始报告要求见 docs/workflows/ 与 agents/CONTRACT.md；首败与修复后复跑结果映射规则ID。

## 9. 版本、评审及维护

1.1.0 · 2026-11-23 · APPROVED · 新增 SPEC-COMPONENT-LIBRARY-09（可复用交互组件清单：基础组件 + 系统管理沉淀的 System/Action、SmartInput、Sortable header、Icon、PageHeader、PromptCard、时间范围筛选、详情弹窗模板；清单与设计规范页同步）。2026-11-23 Bean 会话指示系统管理的可复用交互组件应放进设计规范并同步；来源为 Bean 会话指示，未新增批准记录。
版本与批准链统一见 docs/standards/LIFECYCLE.md 与 docs/agents/approvals/ADV-12-approved.json；后续实质修改进入新的DRAFT版本。

关联领域总则：docs/standards/design-system/STANDARD.md（跨领域概念只引用对应责任规范，不重复阈值）。





