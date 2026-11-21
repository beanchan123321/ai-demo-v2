# Agent 经验库索引（docs/notes/agent-experience/）

最近更新：2026-11-21（ADV-16-EXPSYNC 首批建立）

一句话定位：沉淀各执行单元任务交付中可复用的结论、决定与易错点的分主题经验库，本 README 是经验库唯一入口索引。

## 文件索引

| 文件 | 主题 | 何时查阅 |
| --- | --- | --- |
| [01-agent-system-setup.md](01-agent-system-setup.md) | Agent 执行体系现状：13 单元、三档交付、工具与环境基线 | 接手任何单元任务、需要了解体系全貌时 |
| [02-multi-module-migration.md](02-multi-module-migration.md) | 多模块微服务化迁移（ADV-13/ADV-15）经验与易错点 | 做后端模块迁移、新增服务模块或核 Jira 迁移归口时 |
| [03-standards-governance.md](03-standards-governance.md) | 规范治理：规模口径、生命周期与提案方法 | 改规范、提提案或核批准状态时 |
| [04-sync-mechanisms.md](04-sync-mechanisms.md) | Jira / Notion 同步口径与经验写回机制提案（DRAFT） | 建单、回写 Jira 状态或同步 Notion 前 |
| [05-proposals-and-open-items.md](05-proposals-and-open-items.md) | 未完成事项与待审提案清单 | 排后续计划、查阻塞与授权边界时 |
| [07-routing-governance.md](07-routing-governance.md) | 路由治理 | 派发单元或自查路由归属前 |

## 使用约定

- 各单元完成任务后，在交付前新增或更新对应主题文件，最小内容为：核心结论、关键决定（含来源/批准口径）、易错点（附证据文件相对路径）、相关文件链接；并同步更新本索引表。不建第二索引、不在其他目录复制本库。（写回机制当前为 DRAFT 提案，见 [04-sync-mechanisms.md](04-sync-mechanisms.md)，批准前不构成强制义务。）
- 事实必须与源文件和原始证据一致，禁止编造数据；未执行项记 NOT_RUN，不写成通过。
- 主题文件骨架由 tech_writer 维护，各单元按主题追加内容；同一文件同一时刻一个写者，本索引为公共文件串行更新。

## 写域决定（AC-EXP-2 记录）

- 现状核对：memory/ 不在任何单元写域（agents/registry.json 各角色 write 列表均未包含 memory/），经验库不落 memory/。
- 决定：经验库落在 docs/notes/agent-experience/（tech_writer 写域含 docs/notes/**，见 agents/registry.json tech_writer 条目），以本 README 为唯一入口索引；不新增 memory/ 写域，不另建入口。
- 来源：任务包 agents/tasks/ADV-16-EXPSYNC.json AC-EXP-2（main_orchestrator 于 2026-11-21 派发）。

来源批次：ADV-16-EXPSYNC（2026-11-21，tech_writer 整理；本批内容未独立复核）。
