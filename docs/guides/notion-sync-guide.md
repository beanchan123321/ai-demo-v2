# Notion 文档库使用规划与同步机制

状态：生效口径（2026-11-21，Bean 授权的文档库治理任务产出）；项目 Notion 中心：https://app.notion.com/p/41ec164a7ba081ebb830f120b2292ea5

## 1. 背景与结论

2026-11-20/21 两天仓库产出了大批文档与字典（v1 规范吸收、data_engineer 单元、微服务化迁移、数据字典、设计缺口提案），Notion 项目页停在 2026-11-20 中午版本。根因：没有「哪些进 Notion、何时同步」的成文规则，同步依赖临时记忆。

结论（本文件的规则）：

1. Notion 是给人看的项目导航与决策库；仓库是机器可执行资产与正文的唯一事实源。Notion 只放索引、结论和链接，不复制正文。
2. 同一类内容永远只有一个权威来源；Notion 与仓库冲突时以仓库为准并立即修正 Notion。
3. 每次产生下表「进 Notion」类产物，当批完成 Notion 更新并在 docs/notes/notion-sync/ 记录；不允许欠账跨批次。

## 2. 放与不放的划分

| 内容类型 | 去向 | 说明 |
| --- | --- | --- |
| 决策与批准（含 ADR、批准记录结论） | Notion 02/08 + 仓库事实源 | Notion 记结论行，链接仓库批准 JSON/DECISIONS.md |
| 阶段成果导航（新增规范、单元、工具链） | Notion 对应分区索引 + 仓库正文 | 索引行 = 名称/状态/负责人/仓库路径 |
| 规范正文（docs/standards/** 86 份） | 仅仓库 | Notion 不复制正文，必要时给分区索引行 |
| Agent 机器配置与 runbook | 仅仓库（.codex/agents、agents/runbooks） | Notion 07 只维护单元数量、职责一句话与链接 |
| 数据字典（docs/architecture/data/DICTIONARY.md） | 仅仓库正文；Notion 02 给索引行 | 由 data_engineer 维护，重新生成后同步索引状态；docs/data/DATA-DICTIONARY.md 已归档停更 |
| ER 关系图（docs/diagrams/db-er.drawio） | 仅仓库正文；Notion 02 给索引行 | 数据库结构变更四步闭环（见 .agent/rules/db-schema-sync.md）随字典同步更新 |
| 运行产物（.artifacts/**、测试报告） | 不进 Notion、不进 git | 体积大、易过期；验收报告给结论摘要即可 |
| 任务过程文档（docs/agents/** 上下文） | 仅仓库 | 上下文/中间产物不入 Notion |
| 规范提案（STANDARDS-CHANGE 流程） | 对应分区索引行 | 重大 DRAFT 提案以明确状态登记（如「DRAFT 待 owner 复核」），批准后更新状态；普通过程稿不入索引 |
| 排查探针/临时脚本 | 不进任何库 | 用完即删，不纳入批准资产 |

## 3. 同步流程（每批执行）

1. 盘点本批新增/修改的文档与字典，对照第 2 节划分表标记 Notion 影响分区。
2. 维护同步清单 docs/notes/notion-sync/files.json（repo 路径、目标分区、status、synced_at）；运行 `py -3 .agent/tools/sync_notion_manifest.py` 输出待同步项。清单放 docs/notes 是因 Hook 写路径白名单不含 .artifacts/，且清单本身需要入库追踪。
3. 用 Notion MCP 对既有页面做最小定点更新（update-page 的 update_content，精确 old_str）；新子页用 create-pages 挂在对应分区下。
4. 在 docs/notes/notion-sync/sync.md 追加本批记录：更新了哪些页面（含 URL）、NOT_RUN 项、失败与重试；同步完成后把 files.json 对应条目标记 synced 并写 synced_at。
5. 运行 `py -3 .agent/tools/verify_agents.py` 确认 Agent 资产校验通过。

## 4. 失败与阻塞处理

- Notion MCP 连接失败：保留本地更新内容与待同步标记，不伪称已同步；网络恢复后按 files.json 待同步清单补传。
- 页面结构变化导致 old_str 失配：先 notion-fetch 读当前原文再重试，不盲写。
- 写权限或分区归属冲突：报告主控裁决，不在 Notion 私建平行分区。

## 5. 本机制的维护

划分表或流程变化按 STANDARDS-CHANGE 流程走提案；本文件位于 tech_writer 写域 docs/guides/**，由 documentation-sync Workflow 执行。
