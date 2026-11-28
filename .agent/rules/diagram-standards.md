---
trigger: model_decision
description: 当任务涉及画架构图、时序图、流程图、ER 图、Draw.io、Mermaid 或 diagram 绘制时触发；Use for architecture diagrams, sequence diagrams, ER and BPMN drawing tasks.
---

# 项目画图路由与生成规范（Draw.io + Mermaid 双引擎）

## 1. 引擎路由规范

### Mermaid（轻量级默认）
- **适用场景**：接口时序图、简单状态机、类图、少于 12 个节点的流程图。
- **存放方式**：直接内嵌在对应的 `.md` 文档代码块（` ```mermaid `）中，不单独生成外部文件。

### Draw.io（重量级架构与拓扑）
- **适用场景**：系统整体架构图、微服务分布式拓扑、高可用部署架构、复杂泳道图和 ER 图。
- **存放路径**：统一保存为 `.drawio` 文件到 `docs/diagrams/<模块名>-<图表类型>.drawio`。
- **文档引用**：在相关 Markdown 文档中附上该 `.drawio` 文件的相对路径引用（例如 `[架构图](../diagrams/<模块名>-<图表类型>.drawio)`）。

## 2. Draw.io XML 生成规范

- **合法结构**：必须生成合法的 `<mxfile>` XML 结构（包含 `<diagram>` -> `<mxGraphModel>` -> `<root>`，以及基础单元格 `id="0"` 和 `id="1"`）。
- **分层布局**：使用自上而下（Top-Down）或自左向右（Left-to-Right）清晰分层。
- **容器归组**：同类组件必须放入虚线容器（`dashed=1`）或泳道（`swimlane`）中，明确边界与职责。
- **防重叠间距**：同层及跨层节点间距至少保留 `40px–60px`，避免文字与连线重叠。
- **正交路由**：所有连线强制使用正交直角路由样式：
  `edgeStyle=orthogonalEdgeStyle;rounded=1;orthogonalLoop=1;jettySize=auto;html=1;`

## 3. 快捷指令规则

当用户指令包含 **“全局画架构图”** 或 **“反推架构图”** 时，自动依次执行以下动作（不要向用户确认命令行细节）：
1. 静默运行 `npx -y repomix --compress -o .tmp/arch-skeleton.xml` 提取最新代码骨架。
2. 读取 `.tmp/arch-skeleton.xml` 理解项目全局结构。
3. 按照本文件规范在 `docs/diagrams/system-architecture.drawio` 生成或更新完整的系统架构图。