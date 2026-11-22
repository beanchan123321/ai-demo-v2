# skills/（编写入口）

Codex 的**仓库级技能加载路径是 `.agents/skills/`**（官方约定，会话启动时自动发现）。
根目录 `skills/` 保留为团队编写入口与跨工具兼容说明，避免两处维护同一份内容。

| 需求 | 去哪 |
| --- | --- |
| 使用/新增可加载技能 | `.agents/skills/<name>/SKILL.md` |
| 复制一份新技能骨架 | `skills/_template/SKILL.md` |
| 查看技能与 Agent 的对应关系 | ONES Wiki「07 · Agent 体系 → 7.2 职责与权限矩阵」、`agents/README.md` |

## 现有技能

| 技能 | 用途 | 主要使用方 |
| --- | --- | --- |
| `java-spring-change` | 后端改动闭环 | Java 开发 |
| `vue-feature-change` | 前端改动闭环 | Vue 开发 |
| `quality-gate-run` | 统一质量门禁 | 测试、评审、DevOps |
| `security-scan-triage` | 安全扫描分诊 | 安全 |
| `agent-task-packet` | 任务包生成与校验 | PM、架构师、全体交接方 |
| `project-context-check` | 按任务检查项目、输入和适用工具 | 全部单元 |
| `standards-change-proposal` | 任意领域规范提案与统一审核 | 全部单元 |
| `independent-acceptance` | 按原始证据独立复核 | Acceptance、主控 |
| `documentation-sync` | 文档与真实实现对齐及授权同步 | Documentation |

## 命名规则

- 目录名与 frontmatter `name` 一致，小写连字符。
- `description` 必须写“做什么 + 什么时候用”，否则不会被正确触发。
- 一个技能只服务一类工作流；跨领域时拆成两个技能，而不是写一个万能技能。
