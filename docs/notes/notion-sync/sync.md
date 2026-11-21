# Notion 同步台账

规则见 [docs/guides/notion-sync-guide.md](../../guides/notion-sync-guide.md)；本文件按批次追加，未调用记 NOT_RUN，不伪称已同步。

## 2026-11-21 批次：历史欠账清偿 + 同步机制建立

背景：11-20/21 两天的文档与字典未进 Notion（Notion 项目页停在 11-20 06:27）；Bean 授权文档库治理。

| # | Notion 页面 | 更新内容 | 结果 |
| --- | --- | --- | --- |
| 1 | [ai-demo-v2 主页](https://app.notion.com/p/41ec164a7ba081ebb830f120b2292ea5) | 07 区描述 10→13 单元；新增「文档同步约定」段落（指向本机制） | 成功 |
| 2 | [02 · 架构与决策](https://app.notion.com/p/41ec164a7ba081b68f0af0e5d9c5a798) | ADR-002 微服务化行；关键资产索引（数据字典、数仓规范、技术栈基线） | 成功 |
| 3 | [03 · 体验与设计](https://app.notion.com/p/41ec164a7ba081cba1e9c595fec39951) | 设计缺口 3 份 DRAFT 提案登记（SC-005/006/007，链接仓库正文） | 成功 |
| 4 | [04 · 工程与质量](https://app.notion.com/p/41ec164a7ba081e4896ae3967f83d147) | 索引补微服务化后端迁移完成行 | 成功 |
| 5 | [05 · 安全与合规](https://app.notion.com/p/41ec164a7ba081ff8915e4ad8231a6c7) | 安全规范基线（15+16 条规范、配套资产位置） | 成功 |
| 6 | [06 · 运维与发布](https://app.notion.com/p/41ec164a7ba08177bc64fa28533ec54d) | 可观测性基线（/actuator/prometheus、ops/prometheus、OB 规范） | 成功 |
| 7 | [07 · Agent 体系](https://app.notion.com/p/41ec164a7ba08186a669c38fd349bf3e) | 10→13 单元描述、子页导航 7.5 描述修正、新增当前规模表 | 成功 |
| 8 | [08 · 会议与决策](https://app.notion.com/p/41ec164a7ba081609adde46d15b908d1) | 决策表补 3 行（Hook 授权机制、v1 吸收批准、文档库同步约定） | 成功 |

新增机制文件：docs/guides/notion-sync-guide.md（划分与流程）、docs/notes/notion-sync/files.json（机器清单）、.agents/tools/sync_notion_manifest.py（待同步检查）。

NOT_RUN / 遗留：

- 7.2 职责矩阵与 7.5 章程仍为 10 角色版：新增角色需 TOML+矩阵+章程+协作链路同批修订，归 owner 后续批次（07 页已标注待同批修订）。
- 7.6 验证报告（2026-11-20）为历史记录，保留原文不改。
- 01 · 产品与需求：本批无产品文档新增，未改动。
- Notion MCP 曾出现 2 次 Transport send error（网络），恢复后完成；无未同步遗留。

## 2026-11-21 批次：Admin 基础模块文档发布（ADV-35，Bean 指定全文进 Notion）

背景：v1 平移的 admin 四件套 + common 缺需求/产品/技术文档，Bean 要求补齐并存 Notion（用户指示例外，见 memory/notes/notion-fullbody-exception.md）。6 页全部草稿态，正文事实源在 docs/agents/v1-admin-docs/drafts/，盘点依据在 inventory/。

| # | Notion 页面 | 更新内容 | 结果 |
| --- | --- | --- | --- |
| 1 | [产品与需求文档](https://app.notion.com/p/41fc164a7ba081418cc4e35043fff672) | 01 分区新增完整正文子页；索引行回填 | 成功 |
| 2 | [admin-api 技术开发文档](https://app.notion.com/p/41fc164a7ba0817b8cf3f97cf4012575) | 02 分区新增完整正文子页 | 成功 |
| 3 | [admin-auth 技术开发文档](https://app.notion.com/p/41fc164a7ba0814f8d32e26a5b3e3a7a) | 02 分区新增完整正文子页 | 成功 |
| 4 | [admin-log 技术开发文档](https://app.notion.com/p/41fc164a7ba0816d8f17ca34f6910cce) | 02 分区新增完整正文子页 | 成功 |
| 5 | [admin-gateway 技术开发文档](https://app.notion.com/p/41fc164a7ba081bc9d4eee3353f7a2d8) | 02 分区新增完整正文子页 | 成功 |
| 6 | [common 技术开发文档](https://app.notion.com/p/41fc164a7ba0817484ddfd081a2d5dcb) | 02 分区新增完整正文子页；02 关键资产索引新增模块文档表 | 成功 |

过程记录：首次建产品文档页时读文件输出截断，仅 590 字符入页，经 Bean 确认后已移入回收站并以完整内容重建（19408 字符，抽验通过）；删除操作遵循 Notion 确认要求（user_confirmed: true）。ADV-39 独立验收结论 PASS WITH NOTES（72 项核查、3 处低严重度笔误/重复段已修复并复验）；6 页与分区索引状态已更新为 v1.0，验收报告 docs/agents/v1-admin-docs/acceptance.md；NOT_RUN：Notion 正文 6 页全量逐页复核（由 Notion MCP 代理执行，验收代理会话无 Notion 工具，主控已抽验 2 页 + 修订复验 2 页）。

## 2026-11-21 批次：文档三分法重构（ADV-41，Bean 评审意见）

背景：Bean 评审指出需求与产品方案混写，按三分法拆分——需求文档（REQ-01～REQ-14）、产品方案（US-01～US-18 / AC 54 条）、技术方案（5 份补「技术指标」章节）。引用链 REQ → US/AC → 技术指标闭环。

| # | Notion 页面 | 更新内容 | 结果 |
| --- | --- | --- | --- |
| 1 | [需求文档](https://app.notion.com/p/41fc164a7ba081009c19f3c1a7e13b55) | 01 分区新增完整正文子页 | 成功 |
| 2 | [产品方案](https://app.notion.com/p/41fc164a7ba08194abf0c21d0fbc1bbd) | 01 分区新增完整正文子页 | 成功 |
| 3 | 5 份模块技术文档（02 分区） | 各插入「技术指标」章节（19-23 行指标表，全部带代码出处），章节号顺延 | 成功 |
| 4 | [旧「产品与需求文档」](https://app.notion.com/p/41fc164a7ba081418cc4e35043fff672) | 正文替换为三分法转向声明，历史版本可查 | 成功 |
| 5 | 01 分区索引 | 新增需求/产品方案两行，旧行标注已拆分 | 成功 |

验收与修订：ADV-41 独立验收 PASS WITH NOTES（52 项核查，5 处不一致：gateway GlobalFilter 计数 9→8、REQ-04 引用归属、log 表规模口径 5+1、编辑残留清理、技术文档变更记录）——全部修复并在 Notion 复验通过，技术文档升版 v1.1；旧混合页正文原内容不再保留正文副本（Notion 页面历史可回溯，仓库 draft 保留 product-requirements.md v1.0 全文）。验收报告 docs/agents/v1-admin-docs/acceptance-adv41.md。

## 2026-11-21 批次：客户化修订与产品要素归位（ADV-45，Bean 三点评审）

背景：①需求文档给客户看，去内部工程表述；②验收依据 = 需求 + 产品方案 AC + 等保条款 + gw-sec-compliance-matrix.xlsx（衍生 code-security/project-security 规范口径）；③产品方案去路径，补信息架构/用户路径/页面地图/业务优先级四要素，URL/路由规范归技术。

| # | Notion 页面 | 更新内容 | 结果 |
| --- | --- | --- | --- |
| 1 | [需求文档（客户版）](https://app.notion.com/p/41fc164a7ba081009c19f3c1a7e13b55) | 整页替换为客户版 v1.1（删非目标/文档关系节、内部痕迹清零） | 成功 |
| 2 | [产品方案](https://app.notion.com/p/41fc164a7ba08194abf0c21d0fbc1bbd) | 整页替换为 v1.2（去路径约 130 处、新增第 3 章四要素、AC 功能语言化） | 成功 |

验收：ADV-45 独立验收 PASS WITH NOTES（A-E 五组核查 + xlsx 10 条抽核 8 符合 2 部分符合 0 未覆盖；4 处不一致 1 P2 + 3 P3 全部修复并复验），报告 docs/agents/v1-admin-docs/acceptance-adv45.md。

## 2026-11-21 批次：作废文档清理（ADV-46，Bean 指令）

背景：Bean 指出作废文档不应留在 Notion 引发误导，点名删除旧《产品与需求文档》。

| # | Notion 页面 | 更新内容 | 结果 |
| --- | --- | --- | --- |
| 1 | [旧《产品与需求文档》](https://app.notion.com/p/41fc164a7ba081418cc4e35043fff672) | 页面删除（进回收站可恢复，历史版本可回溯；删除前确认无反向链接） | 成功 |
| 2 | [01 · 产品与需求](https://app.notion.com/p/41ec164a7ba0816ab93fe2d852865e99) | 索引删除「产品与需求文档（旧，已拆分）」行；子页引用块随删除自动移除 | 成功 |

说明：files.json 移除 product-requirements.md 条目（Notion 镜像已按 Bean 指令删除，保留条目会永久报待同步）；仓库 draft product-requirements.md v1.0 保留为历史归档。NOT_RUN：无（首次删除调用遇 Notion MCP 传输错误，重试成功并复核页面已进回收站）。

## 2026-11-21 批次：ADV-45 三点评审交付（产品四要素归位 + AC 验收清单）

背景：Bean 2026-11-21 三点评审（ADV-45）。①需求文档客户化已完成（commit 540f251）；②产出 AC 验收清单 Excel（含 REQ 覆盖矩阵），依据 requirements.md v1.1（REQ-01～14）+ product-scheme.md v1.2（US-01～18，AC 54 条）；③产品方案补产品四要素（信息架构、用户路径、页面地图、业务优先级），URL/路由规范仍归技术方案。本批在既有「产品方案」页做定点更新，不新建第二个产品方案页。

| # | Notion 页面 | 更新内容 | 结果 |
| --- | --- | --- | --- |
| 1 | [产品方案](https://app.notion.com/p/41fc164a7ba08194abf0c21d0fbc1bbd) | 四要素已由并行批次整页替换落库（v1.2 全文，2026-11-21 23:31）；本批补 v1.3 增量定点更新 4 处：版本头 v1.2→v1.3、AC-11-1 导出列名改「请求地址（导出文件列名）」、已知缺口改「见技术文档」、变更记录补 v1.3 行；另在文档说明表补 AC 验收清单索引行 | 成功（2026-11-21T23:52+08:00） |
| 2 | [产品方案](https://app.notion.com/p/41fc164a7ba08194abf0c21d0fbc1bbd)（同页索引行） | ADV-45 AC 验收清单 xlsx 登记：docs/agents/v1-admin-docs/ADV-45-ac-acceptance-checklist.xlsx（54 AC + 14 REQ 覆盖矩阵，结果列留空人工填写）。初版 2026-11-21 23:15 生成后被工作树清理，2026-11-22 00:02 按 v1.3 口径重生成并复验（编号连续、覆盖矩阵与 AC 索引表交叉核对零偏差），Notion 引用路径不变 | 成功 |
