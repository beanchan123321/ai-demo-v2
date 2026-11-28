# docs/ —— 项目文档

## 核心文档

| 路径 | 内容 |
| --- | --- |
| `docs/product/DATA-PLATFORM-PRD-V1.0.md` | 数据仓与BI看板 V1.0 基线 PRD（需求+产品方案合并版，REQ/ACC/PROD-F 编号事实源） |
| `docs/architecture/data-warehouse.md` | data-warehouse 技术开发文档（数据管理平面：数据源/数据集/同步/物化/发布 API） |
| `docs/architecture/data-bi.md` | data-bi 技术开发文档（分析呈现平面：看板/图表/分享/行列权限/模板/驾驶舱） |
| `docs/architecture/data-warehouse-and-bi.md` | （已归档）历史迁移技术方案，内容已拆分至上述两份服务文档 |
| `docs/quality/TOOLCHAIN.md` | 工具链清单：用途、绑定位置、命令、验证证据 |
| `docs/quality/DECISIONS.md` | 质量门禁的决策记录（与 v1 口径差异都记在这里） |

## 分区索引

| 分区 | 内容 |
| --- | --- |
| `docs/testing/` | 测试计划与测试用例（V1.0 迭代：`V1.0-ITERATION-TEST-PLAN-20261122.md` / `V1.0-ITERATION-TEST-CASES-20261122.md`；健康回归规格 `ADV-12-health.md`） |
| `docs/review/` | 代码审查报告（V1.0 迭代多维审查：正确性/安全/性能/可维护性） |
| `docs/security/` | 安全资产与专项报告（入口 `docs/security/README.md`） |
| `docs/data/` | 库表清理脚本与字典留档（权威数据字典：`docs/architecture/data/DICTIONARY.md`，`DATA-DICTIONARY.md` 为 2026-11-21 迁移后留档禁止更新） |
| `docs/architecture/` | 技术方案文档（Boot 4.2 升级口径、数据仓/BI 服务文档、架构标准） |
| `docs/deployment/` | 部署资产（ADV-83 Docker 编排 runbook/preflight/rollback） |
| `docs/standards/` | 79 份正式细则 + 18 份领域总则（入口 `docs/standards/README.md` 与 `catalog.json`） |
| `docs/workflows/` | 12 类按需 Workflow 的 JSON 与执行说明 |
| `docs/agents/` | Agent 体系内部记录（计划/交付/批准记录/批次证据） |
| `docs/templates/` | 文档模板（测试用例/PRD/ADR/缺陷报告/DBA 变更评审等） |
| `docs/guides/` | 操作指南（本地 compose 基础、文档同步指南） |
| `docs/notes/` | 过程笔记（agent 经验沉淀、同步记录） |
| `docs/quality/` | 质量决策与工具链（见核心文档两份） |
| `docs/changelog/` | 技术债清理等专项变更记录 |

分流规则：

- **规范类**（怎么想、为什么这么定）进 `docs/`，随代码走，改了就提 PR。
- **资产类**（配置、用例、计划）进 `quality/` / `ops/` / `scripts/`。
- **对外文档站**（Docusaurus）本期不建设（原 ADV-2 范围决议沿用；如需启动另立任务）。
- **项目主页与阶段目标**在 Notion（ai-demo-v2，pageId=41ec164a-7ba0-81eb-b830-f120b2292ea5，https://app.notion.com/p/41ec164a7ba081ebb830f120b2292ea5?pvs=204 ），仓库 docs 只留自洽技术文档。
