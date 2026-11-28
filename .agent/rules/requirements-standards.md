---
trigger: model_decision
description: 当任务涉及 Jira 工单、需求拆解、PRD 编写、用户故事与验收标准管理时触发；Use for Jira tracking, requirements breakdown and PRD tasks.
---

# Jira + 本地 Markdown 双轨需求管理规范

## 1. 双轨职责边界
- **Jira**：负责管理 `Epic` / `Story` / `Task` / `Bug` 的状态流转、负责人、优先级与迭代追踪。
- **本地 `docs/prd/`**：负责沉淀深度业务规则、数据字典、异常边界与流程图，避免把大段长文塞进 Jira。

## 2. 需求拆解标准模板
当收到新需求时，必须先在 `docs/prd/<模块名>-prd.md` 生成结构化文档（可基于 [PRD 模板](../../docs/prd/_template-prd.md)），包含：
1. **背景与目标**
2. **用户故事**（`As a ... I want ... So that ...`）
3. **核心业务规则与状态流转**
4. **异常与边界条件**
5. **验收标准**（`Given-When-Then` 格式）

## 3. Jira 双向同步规范
- 需求文档经确认后，调用 Jira MCP（`mcp-atlassian`）自动创建对应的 `Epic` 或 `Story`，将结构化的验收标准（AC）写入 Issue 描述中，并在描述末尾附上本地 PRD 文档相对路径（如 `docs/prd/<模块名>-prd.md`）。
- 创建成功后，必须将生成的 `Jira-Key`（如 `PROJ-101`）回填到对应本地 `docs/prd/` 文件的顶部元信息中。

## 4. 研发联动规范
- 在开发或提交代码前，支持通过 `Jira-Key` 自动拉取对应 Issue 详情与验收标准作为编码上下文。
- 提交信息（Commit Message）默认遵循 `<type>(<Jira-Key>): <subject>` 格式（例如 `feat(PROJ-101): add knowledge base export endpoint`）。
