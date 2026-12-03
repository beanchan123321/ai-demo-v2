# AGENTS.md — ai-demo-v2 唯一最高优先级治理入口

## 1. 双端强制自检回执（必须置顶）
无论 **Codex** 或 **Antigravity**，执行任何写操作前必须在回复第一行输出：
`[已对齐规范: AGENTS.md + 本次命中的 .agent/rules/ 文件名]`
未输出此行禁止修改任何文件。

## 2. 项目定位与技术栈摘要
- **定位**：**企业智能中枢（Enterprise Intelligence Hub）**，聚焦数据治理、数据分析、知识管理、AI 决策、智能监控与自动化执行六大能力。
- **核心栈**：JDK 25 / Spring Boot 4.2 / Spring AI 2.1 / 原生 MyBatis 4.1（禁 MyBatis-Plus）/ MySQL 8.4+Flyway / Redis 7.4 / Nacos 3.1 / RocketMQ 5.3 / ES 9.4 / Milvus 2.4 / Vue 3+Vite 8+Element Plus+Pinia；详版见根 `pom.xml` 与 [tech-stack.md](docs/references/tech-stack.md)。

## 3. 绝对红线（Hard Constraints）
- **单会话与写域**：禁 spawn 子 Agent / `invoke_subagent`；按 `agents/runbooks/<unit>.md` 单线程切换角色并严守写域；跨 ≥2 写域先落 `agents/tasks/<task>.json`；作者与复核者不得同产物既写又验（`mandatory-delegation.md`）。

### Phase 0：Jira 任务前置门禁（Epic → Story → 执行 Task，硬拦截，不可跳过）

凡涉及业务写域（`api/**`、`common/**`、`gateway/**`、`web/**`、`ops/**`）或跨角色变更，**修改任何业务代码前必须先完成 Phase 0 层级绑定**：

1. **验权与查重**：调用 `mcp-atlassian`（`who_am_i` 验权 + JQL 在 `project = ADV` 查重）。
2. **先定位大型工作（Epic）**：用 JQL `project = ADV AND issuetype = Epic` 检索现有 Epic，按归属模块/执行单元匹配 `epic_key`（需求类默认对齐需求归口 Epic 或对应业务 Epic）。确无匹配时必须先新建 Epic 或暂停询问用户，禁止自建重复大型工作。
3. **禁止只建 Story 不建执行任务**：需求/特性/跨写域重构先在 `epic_key` 下建/挂 `Story`（`parent = <epic_key>`），再按写域（后端、数仓、前端、文档/测试等）拆分执行 `Task`/`Sub-task`（`parent = <story_key>`）。纯技术/单写域小任务可直接建 `Task`（`parent = <epic_key>`），此时 `story_key` 可空，但 `epic_key` 与 `task_key` 必填，且 `task_key` 不得等于 `epic_key` 或 `story_key`。
4. **按执行任务流转并登记 active 指针**：开工前把当前 `task_key`（及其 `story_key`）流转「进行中」，任务包 `phase0` 记录 `provider / epic_key / story_key / task_key / status=IN_PROGRESS / assignee / verified_at / verification`（Jira 另需 `duplicate_check`），并写 `agents/tasks/.active-task.json`（`epic_key / story_key / task_key / status="In Progress"`）。每完成一个写域任务先回写证据并流转 `Done`，再切换下一个 `task_key`；全部子任务完成后流转 `story_key` 至 `Done` 并清理 `.active-task.json`。
5. **离线兜底**：仅当 Jira 不可达/离线时允许 `LOCAL-<YYYYMMDD>-<SLUG>`，并标注 `jira_unreachable` + `sync_todo`，严禁编造 `ADV-xxx`。

Schema、`task_packet.py` 与 `.codex/hooks/phase0_guard.mjs` 会拒绝缺失 Epic/Task 绑定、孤立 Story（`task_key == story_key`）、非 `IN_PROGRESS`、active 指针缺失或层级不一致的业务写操作。

- **安全与授权**：禁硬编码密钥/Token；参数化防注入；校验归属防越权；富文本须 XSS 过滤（`security-baseline.md`）。常态 `git add/commit/push/merge` 已授权；**删文件、DROP/TRUNCATE、生产发布/改数、强推须显式授权**。
- **闭环与同步**：改表须 Flyway/DDL + 同步 `DICTIONARY.md`、`db-er.drawio`、Notion；功能/架构变更须核对需求/产品/架构文档及 Notion 三件套；Repomix 快照仅落 `.tmp/`。
- **测试与门禁**：JaCoCo 1% 仅存量下限，新增/修改核心逻辑须补正常/边界/异常单测；Sonar Blocker/Critical 零阻断才提交。

<!-- gitnexus:start -->
- **GitNexus 图谱红线**（仅 `api/common/gateway/web/ops` 代码；文档/治理/配置/hook/schema 豁免，见 [commands.md](docs/references/commands.md)）：
  1. 改业务代码前跑 `impact`；重命名用 `rename`。
  2. 代码提交前跑 `detect-changes -Scope all`（`partial`/`truncated` 至多重试1次，否则改 `git diff`）。
  3. **HIGH/CRITICAL/UNKNOWN** 禁静默放行（`UNKNOWN` 文本确认）。
<!-- gitnexus:end -->

## 4. 专项规范与文档索引（`.agent/rules/`）

| 规则 / 入口 | 触发与适用场景 |
| --- | --- |
| `00-root-agents-bootstrap.md` / `mandatory-delegation.md` / `security-baseline.md` | `always_on`：根锚点、单会话写域、安全基线 |
| `backend-standards.md` / `frontend-standards.md` / `devops-standards.md` / `testing-standards.md` | `glob`：Java；Vue/TS/CSS；ops/CI；quality/测试 |
| `db-schema-sync.md` | `glob`：DDL、Flyway、Mapper、字典、ER 图 |
| `product-standards.md` / `requirements-standards.md` / `ui-ux-standards.md` | `model_decision`：PRD、Jira ADV、Figma/UI |
| `architecture-api-db-standards.md` / `diagram-standards.md` / `data-warehouse-standards.md` | `model_decision`：架构/API/DB、绘图、数仓/BI |
| `security-standards.md` / `acceptance-standards.md` / `orchestration-standards.md` / `documentation-standards.md` | `model_decision`：安全、验收、编排、文档 |
| `requirements-product-sync.md` / `architecture-tech-doc-sync.md` / `notion-doc-sync.md` | `model_decision`：需求/架构/Notion 三件套闭环 |
| [delivery-workflow.md](docs/references/delivery-workflow.md) / [registry.json](agents/registry.json) / [INDEX.md](memory/INDEX.md) | 五阶段闭环、平台 ID、13 单元 SSOT、经验笔记 |
| Notion / Jira `ADV` | `41ec164a-7ba0-81eb-b830-f120b2292ea5` / `projectId 10002` |
