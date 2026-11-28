# 规范化 Git 提交工作流

**触发词**：`/commit`（或快捷指令“规范提交” / “生成提交”）

执行提交流程时按以下步骤操作：

1. **检查变更范围**
   - 优先运行 `git diff --staged` 查看已暂存变更；若暂存区为空，则运行 `git status --short` 与 `git diff` 检查工作区变更。
2. **关联 Jira 单号**
   - 从当前分支名、关联 PRD 顶部元信息（`jira_key`）或用户输入中提取 `Jira-Key`（如 `PROJ-101`）；若缺失则提示确认单号（或使用上下文约定的追踪 Key）。
3. **生成 Conventional Commits 提交信息**
   - 格式：`<type>(<Jira-Key>): <简洁中文描述>`
   - 常用 `type`：`feat`、`fix`、`refactor`、`docs`、`test`、`chore`、`perf`、`style`
   - 示例：`feat(PROJ-101): 实现多租户权限校验拦截器`
4. **用户确认后提交**
   - 向用户展示拟提交文件列表与提交信息，**经用户确认后**再执行 `git add`（如需）与 `git commit -m "..."`（绝不提交 `.tmp/`、密钥文件或未授权变更）。
