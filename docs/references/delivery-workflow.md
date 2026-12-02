# 全链路交付闭环与项目参考（由根 AGENTS.md 下沉）

本文件承载从根目录 `AGENTS.md` 下沉的流程细则、平台入口 ID、质量基线细节与执行体系说明，与 `docs/references/tech-stack.md`、`repo-map.md`、`commands.md`、`task-contract.md` 共同构成参考事实集。

## 1. 核心工具链与五阶段闭环

| 阶段 | 核心工具 / 插件 | 单一真相源 (SSOT) 与职责 |
| :--- | :--- | :--- |
| **1. 需求管理** | `atlassian-twg-cli` (Jira MCP) + Markdown | Jira 管状态与迭代排期；本地 PRD 管深度业务规则与边界 |
| **2. 原型设计** | `figma` Plugin / MCP + FigJam | FigJam 管业务流；Figma Design 管组件与前端代码双向映射 |
| **3. 架构设计** | `Draw.io` + `Mermaid` + `Repomix` | Mermaid 管时序/状态图；Draw.io 管系统架构与部署拓扑 |
| **4. 编码实现** | 任务包契约（`docs/references/task-contract.md`）+ 7 阶段特性开发流 | 任务包定义写域与交接；规格与计划先行，再分步编码与单测 |
| **5. 质量安全** | `sonarqube` + 内置安全基线 | 静态坏味道、漏洞、硬编码密钥红线校验，零阻断才提交 |
| **6. 交付流转** | Git + Jira MCP | Conventional Commits 关联 Jira 单号；产物按五阶段落盘 |

五阶段闭环（未经确认严禁跳过设计门禁大规模改业务代码）：
1. **需求拆解**：有 Jira-Key 先用 Jira MCP 拉上下文；新需求先落 `docs/prd/<KEY>-<模块名>.md`（背景目标→用户故事→业务规则→异常边界→Given-When-Then 验收标准），经确认后建 Epic/Story；PRD 顶部标 Jira-Key，Issue 描述回填 PRD 路径。
2. **原型对齐**：有 Figma 链接走 Figma MCP 读图层/Tokens 1:1 还原；无稿先基于现有组件库出可交互原型评审。
3. **架构绘图**：系统架构/拓扑/部署/泳道/ER 图用 drawio-skill 生成合法 `<mxfile>` 存 `docs/diagrams/`（节点间距 ≥ 40px，正交路由）。
4. **规格开发自审**：接包先确认任务包（`agents/tasks/<task>.json`）写域与 AC，规格/计划先行再编码；单测覆盖全部 AC 与异常边界；完成后自审边界条件、空指针、重复度、命名再进质检。
5. **门禁与提交**：SonarQube 扫描本次变更，Blocker/Critical 与硬编码密钥必须修复复检；提交信息 `<type>(<Jira-Key>): <简洁中文描述>`，PR 描述含 Jira-Key、架构图变更与自测结果，并流转 Jira 状态。

唯一主链路：**Jira（ADV）+ 本地 PRD（`docs/prd/<KEY>-<slug>.md`）+ 跨角色任务包（`agents/tasks/<task>.json`）**，任务包未覆盖的环节一律以本链路为准。

## 2. 外部平台入口与唯一标识

- **Jira (`ai-demo-v2`)**：Key `ADV`，`projectId 10002`，https://beanchan123321.atlassian.net/jira/software/projects/ADV/boards 。建单显式设置受托人，未指定默认创建者本人（`SPEC-TASK-MANAGEMENT-09`）；开工流转 `In Progress`、完成流转 `Done`（`-10`）；离线兜底保留 `LOCAL` 任务 ID 与同步 TODO，严禁编造 Jira Key；需求另建/挂 Story/Epic（`-12`），缺陷建 Bug 指派修复单元（`-13`）。
- **Figma (`ai-demo-v2`)**：https://www.figma.com/design/HMQcM06vmEIs2vjctF2Hjo （`fileKey HMQcM06vmEIs2vjctF2Hjo`，`team::1584278205356661083`）。读/编辑走 Figma MCP，不为每个屏幕新建文件；Figma 编辑归 Design/Frontend 写域。
- **Notion (`ai-demo-v2`)**：https://app.notion.com/p/41ec164a7ba081ebb830f120b2292ea5?pvs=204 （`pageId 41ec164a-7ba0-81eb-b830-f120b2292ea5`，Workspace: `chan bean的工作空间`）。背景、阶段目标、决策、会议纪要挂此页子页；仓库保持可执行内容唯一事实源，Notion 只做导航与结论，不建第二个 hub 页。
- **GitHub (`ai-demo-v2`)**：https://github.com/beanchan123321/ai-demo-v2 （owner `beanchan123321`，默认分支 `main`，private；本地 checkout `C:\Users\Administrator\IdeaProjects\ai-demo`，remote `origin`）。

## 3. Quality Baseline (v2) 与安全细则

- 门禁决策记录 `docs/quality/DECISIONS.md`（改 lint/安全门禁前先读）；工具链总表与验证证据 `docs/quality/TOOLCHAIN.md`。
- Stylelint `.stylelintrc.json`（`npm run lint:css`，空仓安全）；Token gate `TOK-01` 生效。
- Snyk 门 PR 依赖（`--severity-threshold=high`，需 repo secret `SNYK_TOKEN`）；Trivy 门容器镜像（`CRITICAL,HIGH`，`ignore-unfixed`，扫 `ops/docker/Dockerfile` 构建镜像），不双挂 PR gate；CI 接线 `.github/workflows/quality.yml`。
- 可观测性：`actuator + micrometer-prometheus`，抓取 `/actuator/prometheus`，配置 `ops/prometheus/`；运行产物（JMeter/Playwright/测试结果）统一写 `.artifacts/`。
- 测试双轨口径：JaCoCo 1% 仅为存量防回归下限；新增/修改核心业务逻辑必须补齐正常、边界、异常三类单测。分层边界：单元测试覆盖服务/Mapper 内部逻辑与异常分支，集成测试覆盖跨模块协作与配置装配，API 测试覆盖网关路由与统一响应契约，UI 测试覆盖页面四态与关键交互。
- Repomix 临时快照仅输出 `.tmp/`（已 gitignore），严禁提交 Git 仓库或放入 `docs/`；收到“审计规则”自动检查规范冗余、矛盾、过时项并输出精简建议。

## 4. 项目 Memory 与 Agent 执行体系

- **Memory**：接到任务先读 `memory/INDEX.md` 按需读主题笔记；与 `docs/standards/` 冲突时以规范为准；任务收尾把可复用经验写入 `memory/notes/<topic>.md` 并更新 `INDEX.md`（追加不覆盖他人条目）；部署/环境类记忆使用前重新核实，过期标 `DEPRECATED` 并注明替代条目，不静默删除。
- **执行体系**：自 2026-11-29（ADV-153）起禁用子 Agent，13 个执行单元由主会话按 `SPEC-ROUTING-MATRIX` 与 `agents/runbooks/<unit>.md` 切换执行；写域、工具、Skills、Workflow 与规范关联以 `agents/registry.json` 为唯一事实源。
  - `.agent/rules/`：Antigravity 自动触发规范入口；`.agent/skills/`：仓库级技能源；`.agents/skills/`：Codex 镜像（`sync_codex_skills.py` 普通文件复制同步，禁止软链）。
  - `agents/README.md`：13 单元索引（Main Orchestrator、Requirements、Architecture、Design、Backend、Frontend、Code Quality、AI Test、Security、DevOps、Documentation、Acceptance、Data Engineer；`controller`/`independent_acceptance` 为旧任务包兼容别名）。
  - `docs/standards/`：79 份细则 + 18 份领域总则（APPROVED）；`docs/agents/approvals/ADV-12-approved.json`：批准来源与 SHA256；`docs/workflows/`：12 类 Workflow。
- **验证与授权**：改到 `agents` 配置、规范结构、工作流或批准链资产时运行 `py -3 .agent/tools/verify_agents.py`；纯文档/任务包/经验笔记作者自审即可，无业务变更不运行 Maven、服务、浏览器、扫描或部署。用户安排的工作即视为授权；2026-11-22 Bean 已授权常态 `git add/commit/push/merge`（推送 `origin/main`），`.codex/hooks.json` 已清空（自律执行）；删文件、DROP/TRUNCATE、生产发布、生产数据修改、破坏性基础设施操作需单独明确授权。
