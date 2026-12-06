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

## 2026-11-22 批次：07·Agent 体系文档同步（ADV-48）

背景：Bean 指出仓库 Agent 体系已演进（13 执行单元），但 Notion 07 区子页仍是 11-20 的 10 角色旧版——活干完了，文档没跟上。依据仓库 .codex/agents、agents/registry.json、runbooks、AGENTS.md 与 verify_agents.py 复跑证据，对 6 个子页 + 主页做 13 单元口径定点同步。

| # | Notion 页面 | 更新内容 | 结果 |
| --- | --- | --- | --- |
| 1 | [7.5 Agent 章程](https://app.notion.com/p/41ec164a7ba08137bbc3e2efa4c293e1) | 口径与总表改 13 单元；新建 01 主控编排 / 12 独立验收 / 13 数据工程 3 个章程子页（版式对齐既有 10 页）；10 个既有章程页按 registry planning_order 重编号（01→02 … 10→11）；章程索引表重建为 13 行 mention | 成功 |
| 2 | [7.1 总览与使用说明](https://app.notion.com/p/41ec164a7ba08175bd31e0dcb59ab444) | 口径 13 单元；首次启用步骤；第 4 节 Git 与发布改受控授权口径；触发表补主控/独立验收/数据工程 3 行 | 成功 |
| 3 | [7.2 职责与权限矩阵](https://app.notion.com/p/41ec164a7ba081909e81e289ceab0cc0) | 原则注记写域以 registry 为准；交付物所有权表补主控/数据工程/独立验收 3 行；写权限矩阵重排 13 列；命令权限补主控/PM 行；MCP 权限更新（Jira 全员 TM-10、Notion 加主控写、Figma 加验收/主控） | 成功 |
| 4 | [7.3 协作规范](https://app.notion.com/p/41ec164a7ba0811aa896cfbd485c45e9) | 标准链路补主控/独立验收/受控提交；任务包校验改 13 单元；新增 4a Jira-first 纪律（TM-10/TM-09）与 6a 执行模式与 Git 授权 | 成功 |
| 5 | [7.6 验证报告](https://app.notion.com/p/41ec164a7ba081f882c4cedcf26e71e1) | 标题加 11-22 增量复验；新增第 6 节（verify 1736/1736 PASS、TM10 独立验收 ADV-47、规模口径 13 单元/79 细则/12 工作流/218 批准资产）；MCP 接线状态改已启用 | 成功 |
| 6 | [07 · Agent 体系](https://app.notion.com/p/41ec164a7ba08186a669c38fd349bf3e)（主页） | 当前规模表规范行修正为 18 领域 79 份（catalog.json 1.5.0）；7.5 导航行去「待修订」；7.6 导航行更新 | 成功 |

说明与遗留：
- 3 个新章程页入口块位于 7.5 页面底部（Notion 限制：<page> 块无法经 API 插入指定位置），侧栏顺序与索引表导航不受影响
- NOT_RUN：Notion 渲染逐页人工复核（已抽验 7.1/7.3/7.6 关键行均命中）
- 证据：verify_agents.py PASS 1736/0（.artifacts/agent-system/design-validation.json）；ADV-47 TM10 独立验收；ADV-12-approved.json 218 项资产 SHA256

## 2026-11-22 批次：产品/需求验收依据补全同步（ADV-106）

背景：Bean 2026-11-22 指示验收依据补全——除等保 2.0 三级外，纳入等保合规对照矩阵（docs/security/gw-sec-compliance-matrix.xlsx）及其衍生的代码安全规范、项目安全规范（docs/standards/security/）。产品单元完成 requirements.md v1.1→v1.2 与 product-scheme.md v1.3→v1.4（ADV-105，父单 ADV-84），本批对既有两页做定点同步，先 fetch 后精确 old_str 替换，不整页重写。

| # | Notion 页面 | 更新内容 | 结果 |
| --- | --- | --- | --- |
| 1 | [需求文档](https://app.notion.com/p/41fc164a7ba081009c19f3c1a7e13b55) | 7 处定点替换：版本头 v1.1→v1.2（编写日期 2026-11-22）；§1 编写依据行补矩阵与两规范；§2 背景-2 改「安全合规要求」口径；§4 需求来源行补括注；NFR-01 新增「验收依据」行；§8 安全合规行改验收依据口径（仓库路径仅在此出现）；§9 版本历史补 v1.2 行 | 成功（2026-11-22T12:35+08:00） |
| 2 | [产品方案](https://app.notion.com/p/41fc164a7ba08194abf0c21d0fbc1bbd) | 计划 4 处定点替换：版本头 v1.3→v1.4；§1 事实源口径行补安全合规验收依据；§9 变更记录补 v1.4 行；§10 事实源表新增矩阵与两规范 2 行 | 失败——Notion MCP 传输层持续报错，未写入 |

过程记录与 NOT_RUN：

 - 产品方案页首次 update_content 及后续 fetch 均报「Transport send error / HTTP request failed」（2026-11-22 12:36-12:55，含间隔重试、恢复后重试与回读探针，均未恢复），无写入回执；按失败协议不伪称已同步：files.json 该条目标记 pending（pending_reason 记录失败原因与补传要求），Notion 通道恢复后按本批 4 处变更点补传并复核。
- NOT_RUN：产品方案页 4 处定点更新（传输层失败）；两页同步后内容抽验（需求文档页仅凭成功回执，未做回读复核，恢复后与补传一并复核）。
- 需求文档页回执：page_id 41fc164a-7ba0-8100-9c19-f3c1a7e13b55，无 warnings；本批 Notion 内统一用可读名称（等保合规对照矩阵/代码安全规范/项目安全规范），仓库路径仅出现在编写依据/事实源表。

### 通道恢复补传（2026-11-22 12:55）

主控确认 Notion 通道恢复后立即执行补传：①需求文档页回读抽验 7 处变更点全部命中（版本头 v1.2、编写依据、背景-2、需求来源、NFR-01 验收依据行、§8 口径、版本历史 v1.2 行；v1.1 版本头已消失），无补传动作；②产品方案页 4 处定点更新首次尝试即成功（page_id 41fc164a-7ba0-8194-abf0-c21d0fbc1bbd 回执，无 warnings）；③两页回读复核：产品方案页 v1.4 版本头、事实源口径新句、v1.4 变更记录行、矩阵行、两安全规范行全部命中且矩阵行仅出现 1 次（v1.3 版本头消失；两规范行中文件名被 Notion 自动链接化，属平台行为，与同页既有条目一致）；④files.json product-scheme 条目转 synced（synced_at=2026-11-22T12:55:36+08:00，本机时间）。ADV-106 两页同步全部完成，无遗留。

## 2026-11-22 批次：技术债务清理文档状态同步（ADV-119）

背景：技术债务清理批（ADV-116 统筹；ADV-117 java_developer、ADV-118 data_engineer 上游交付）后，既有 Notion 技术文档页中 4 处债务状态行已过期（遗留端点、monitor_rule、start-gateway.bat 硬编码），按最小定点口径同步；变更记录见 docs/changelog/ADV-116-119-tech-debt-cleanup.md。

| # | Notion 页面 | 更新内容 | 结果 |
| --- | --- | --- | --- |
| 1 | [admin-api 技术开发文档](https://app.notion.com/p/41fc164a7ba0817b8cf3f97cf4012575) | 4 处定点替换：§3 API 表 POST /api/admin/user/vo 行、§5 未覆盖表注（monitor\_rule，Notion 端保留转义形态）、§8 缺口表 #2、§8 缺口表 #4，分别追加「已下线 / 已清理（2026-11-22，ADV-117 / ADV-118，DROP 脚本待执行）」状态 | 成功（2026-11-22T16:09+08:00） |
| 2 | [admin-gateway 技术开发文档](https://app.notion.com/p/41fc164a7ba081bc9d4eee3353f7a2d8) | §6 部署形态行 start-gateway.bat 硬编码表述追加「已修正（2026-11-22，ADV-117）」 | 成功（2026-11-22T16:09+08:00） |

说明与 NOT_RUN：

- 需求文档页（41fc164a7ba081009c19f3c1a7e13b55）fetch 核查不含目标债务行（产品需求草稿 product-requirements.md 的缺口表行未镜像进 Notion），无同步目标；仓库侧标注已在 docs/agents/v1-admin-docs/drafts/product-requirements.md 完成。
- 任务书参考的 tech-admin-gateway.md 第 124 行第二处硬编码表述在当前文件中不存在，仓库与 Notion 均按实际内容只更新 111 行一处。
- 回读抽验：两页 5 处新文本全部命中、5 处旧文本消失（含 admin-api 缺口表 #4 括号形态）。
- 过程备注：update_content 参数契约经 3 次探针校准（content_updates 数组形态），首次参数形态错误均在校验层被拒、无写入，无脏数据。

## 2026-11-22 批次：数据仓与BI技术方案发布（ADV-115，Bean 指定全文进 Notion）

## 2026-11-22 批次：数据仓与BI技术方案发布（ADV-115，Bean 指定全文进 Notion）

背景：数据仓与BI看板 V1→V2 迁移批（ADV-84 父单）文档收口；本地技术方案 docs/architecture/data-warehouse-and-bi.md v1.0 已落盘（tech_writer，经主控授权写入 docs/architecture/），按 Bean 指定全文进 Notion（例外口径 memory/notes/notion-fullbody-exception.md）。
目标：项目页 41ec164a-7ba0-81eb-b830-f120b2292ea5（ai-demo-v2）下检索「数据平台/数据与AI」分区，有则其下新建子页《数据仓与BI看板 V1→V2 迁移方案》写全文，无分区则直接挂项目页并记明位置。

| # | Notion 页面 | 计划更新 | 结果 |
| --- | --- | --- | --- |
| 1 | ai-demo-v2 项目页（41ec164a-7ba0-81eb-b830-f120b2292ea5）根级子页[《数据仓与BI看板 V1→V2 迁移方案》](https://app.notion.com/p/420c164a7ba081ed8615cdba10a00617)（检索确认无「数据平台/数据与AI」分区，按预案改挂项目页并记位置） | 检索分区（2 次均成功、0 传输失败）→ 项目页下全文新建子页 → 回填 URL 与层级 → 回读抽验 | 成功（2026-11-22T18:27:22+08:00，page_id 420c164a-7ba0-81ed-8615-cdba10a00617）；原登记的传输层失败未复现 |

过程记录与 NOT_RUN：

- 2026-11-22 17:35-17:36（+08:00）notion_search（检索「数据平台」分区）与 Notion MCP 资源读取连续 2 次失败，报「Transport send error / HTTP request failed（mcp.notion.com）」；按失败协议停止重试，不伪称已同步。
- 本地交付不受影响：docs/architecture/data-warehouse-and-bi.md 已落盘自检（v1.0，82 行 / 约 10.7KB，章节 1-9 完整）。
- files.json 登记 pending 条目（pending_reason 记录失败原因与补传要求）。
- 通道恢复补传记录（2026-11-22 18:27 +08:00，已执行）：①notion_search 检索「数据平台」「数据与AI」各 1 次均成功（0 传输失败），项目页 fetch 核对子页面仅 01-08 分区与草稿页，确认无「数据平台/数据与AI」分区页，按预案分支直接挂项目页根级；②项目页下新建子页《数据仓与BI看板 V1→V2 迁移方案》（page_id 420c164a-7ba0-81ed-8615-cdba10a00617，URL：https://app.notion.com/p/420c164a7ba081ed8615cdba10a00617 ），写入 docs/architecture/data-warehouse-and-bi.md 全文（v1.0，2026-11-22，9 章，5823 字符，Markdown 按标题层级转换，章节无丢失）；③回读抽验命中：标题、版本头「v1.0（2026-11-22）」、文档码 TECH-DATA-PLATFORM、章节 1-9 标题、末章版本记录 v1.0 行；④files.json 条目 pending → synced（synced_at=2026-11-22T18:27:22+08:00，回填 Notion URL 与位置说明）。上列原「补传步骤」①-⑤全部执行完毕，无遗留。
- NOT_RUN：分区检索、子页创建、全文写入、回读抽验（原批次因传输层失败未执行）→ 已于 2026-11-22 18:27 通道恢复补传全部执行完毕（见上方补传记录），本批 NOT_RUN 清零。

## 2026-11-22 批次：ADV-115 归位修正（Bean 指示）

背景：Bean 2026-11-22 指示《数据仓与BI看板 V1→V2 迁移方案》应放「04 · 工程与质量」分区，不能在项目页根级乱放。计划：notion_move_pages 移动 420c164a-7ba0-81ed-8615-cdba10a00617 至 04 分区（41ec164a-7ba0-81e4-896a-e3967f83d147）成为子页 → 04 页索引区追加一行 → 项目页根级抽验 → files.json 层级字段更新。

| # | Notion 页面 | 计划更新 | 结果 |
| --- | --- | --- | --- |
| 1 | [《数据仓与BI看板 V1→V2 迁移方案》](https://app.notion.com/p/420c164a7ba081ed8615cdba10a00617) | 项目页根级 → 「04 · 工程与质量」子页（notion_move_pages） | 失败——Notion MCP 传输层持续报错，未执行 |
| 2 | [04 · 工程与质量](https://app.notion.com/p/41ec164a7ba081e4896ae3967f83d147) | 索引区追加《数据仓与BI看板 V1→V2 迁移方案》行（沿用既有索引格式） | 失败——Notion MCP 传输层持续报错，未执行 |

过程记录与 NOT_RUN：

- 2026-11-22 19:49-19:50（+08:00）notion_fetch（迁移方案页与 04 分区页读取）连续 2 次失败，报「Transport send error / HTTP request failed（https://mcp.notion.com/mcp）」；按失败协议停止重试，不伪称已同步。页面未移动，层级保持：ai-demo-v2 项目页根级子页（page_id 不变 420c164a-7ba0-81ed-8615-cdba10a00617）。
- NOT_RUN：页面移动、04 分区索引追加、项目页根级清理抽验（依赖 Notion 通道恢复后按本批计划补传）。
- files.json 该条目保持 status=synced（正文 v1.0 已在 Notion），层级说明待通道恢复后改为「04 · 工程与质量 子页」并补记归位完成。
- 归位确认（2026-11-22 20:04 +08:00）：Bean 2026-11-22 确认已手动完成归位（《数据仓与BI看板 V1→V2 迁移方案》现挂「04 · 工程与质量」分区下）；本轮子代理核验因会话未挂载 Notion 工具未执行（notion_verify_loc 19:59-20:01），以 Bean 确认为准。

## 2026-11-22 批次：ADV-111 需求/产品方案 Notion 同步（三分离 01 分区归位）

背景：数据仓与BI看板迁移批三分离文档收口——需求层 docs/requirements/DATA-PLATFORM-REQUIREMENTS.md（REQ-DATA-PLATFORM v1.0，323 行）与产品方案层 docs/product/PRODUCT-SCHEME-DATA-PLATFORM.md（PROD-DATA-PLATFORM v1.0，231 行 / 24.7KB，实际行数以仓库文件为准）全文发布至 01 · 产品与需求（41ec164a-7ba0-816a-b93f-e2d852865e99）子页，标题用文档名。本批同时完成 04 分区索引补行（任务 2）：04 · 工程与质量索引表沿用既有格式追加《数据仓与BI看板 V1→V2 迁移方案》行（update_content 定点扩展最后一行，回执 page_id 无 warnings）。

| # | Notion 页面 | 更新内容 | 结果 |
| --- | --- | --- | --- |
| 1 | [数据仓与BI看板 V1→V2 迁移 · 需求文档](https://app.notion.com/p/420c164a7ba08101999ae5aad70dbec2) | 01 分区新建全文子页（REQ-DATA-PLATFORM v1.0） | 成功（2026-11-22T20:08+08:00，page_id 420c164a-7ba0-8101-999a-e5aad70dbec2） |
| 2 | [数据仓与BI看板 V1→V2 迁移 · 产品方案](https://app.notion.com/p/420c164a7ba08127aeb5dd84ccbd98dd) | 01 分区新建全文子页（PROD-DATA-PLATFORM v1.0） | 成功（2026-11-22T20:08+08:00，page_id 420c164a-7ba0-8127-aeb5-dd84ccbd98dd） |
| 3 | [04 · 工程与质量](https://app.notion.com/p/41ec164a7ba081e4896ae3967f83d147)（索引行） | 索引表追加迁移方案行（状态/负责人/关联 ADV-115） | 成功（2026-11-22T20:07+08:00） |

回读抽验：两页标题、文档码（REQ-DATA-PLATFORM / PROD-DATA-PLATFORM）、版本头 v1.0（2026-11-22）、首节（需求页 §1 业务目标与范围 + REQ-01；产品页三分离中间层性质行）全部命中；需求页尾部抽验 P-01~P-07 待决项、§7 变更记录、关联文档清单完整，追踪矩阵 NOT_IMPLEMENTED 状态以 Notion 转义形态（NOT\_IMPLEMENTED）命中。无 warnings、无内容丢失。

## 2026-11-27 批次：清除 ONES 切回 Jira + Notion 并补齐基线索引

背景：彻底清除 ONES，项目与需求追踪切回 Jira（`ADV`），文档中心切回 Notion（`ai-demo-v2`）；同步补齐 11-22～11-27 的 Boot 4.2 升级、微前端/数仓/BI/监控服务化及架构图索引。

| # | Notion 页面 | 更新内容 | 结果 |
| --- | --- | --- | --- |
| 1 | [ai-demo-v2 主页](https://app.notion.com/p/41ec164a7ba081ebb830f120b2292ea5) | 更新定位为企业智能中枢、技术栈升级为 Boot 4.2.0 + 微前端 + Doris/SeaTunnel、补齐 11-22 / 11-27 决策行 | 成功 |
| 2 | [02 · 架构与决策](https://app.notion.com/p/41ec164a7ba081b68f0af0e5d9c5a798) | 关键资产索引新增 `docs/diagrams/system-architecture.drawio`、`boot42-upgrade/CURRENT.md`、`data-warehouse-and-bi.md` | 成功 |
| 3 | [08 · 会议与决策](https://app.notion.com/p/41ec164a7ba081609adde46d15b908d1) | 决策索引新增 2026-11-22（Boot 4.2/去 Hook/常态 Git）与 2026-11-27（清除 ONES 切回 Jira + Notion） | 成功 |

说明：ONES MCP 已移除，无法直接读取远端 ONES Wiki；本次依据仓库单一事实源（`GEMINI.md`、`docs/`、`ops/docker-compose.yml`）完成 Notion 导航与决策同步。


## 2026-11-27 批次：ONES Wiki V1.0.1（终版）需求与产品文档同步进 Notion

背景：通过 Chrome DevTools MCP 读取 ONES Wiki（`3FMZaWGz` 需求文档 V1.0.1（终版）与 `XkodhuiD` 产品文档 V1.0.1（终版）），同步发布至 Notion `01 · 产品与需求` 分区并更新分区索引。

| # | Notion 页面 | 更新内容 | 结果 |
| --- | --- | --- | --- |
| 1 | [需求文档 V1.0.1（终版）](https://app.notion.com/p/425c164a7ba08155946dfc8979407228) | `01 · 产品与需求` 下新建全文子页（REQ-01～REQ-28，7 模块，9 项拍板沿用 v1） | 成功（2026-11-27，page_id `425c164a-7ba0-8155-946d-fc8979407228`） |
| 2 | [产品文档 V1.0.1（终版）](https://app.notion.com/p/425c164a7ba0816d8232da6ae36976df) | `01 · 产品与需求` 下新建全文子页（US-01～US-32 / PROD-F-01～10 / ACC 62 条） | 成功（2026-11-27，page_id `425c164a-7ba0-816d-8232-da6ae36976df`） |
| 3 | [01 · 产品与需求](https://app.notion.com/p/41ec164a7ba0816ab93fe2d852865e99) | 索引表置顶新增 V1.0.1（终版）两行，旧 2026-11-21 行标注已合并 | 成功（2026-11-27） |

## 2026-11-27 批次（续）：data-bi 与 data-warehouse 技术开发文档同步进 Notion

背景：依据仓库唯一事实源（`docs/architecture/data-bi.md`、`docs/architecture/data-warehouse.md`），将 `2026-11-22 data-bi 技术开发文档` 与 `2026-11-22 data-warehouse 技术开发文档` 同步发布至 Notion `02 · 架构与决策` 分区并更新模块技术文档索引表。

| # | Notion 页面 | 更新内容 | 结果 |
| --- | --- | --- | --- |
| 1 | [2026-11-22 data-bi 技术开发文档](https://app.notion.com/p/425c164a7ba081759cb4fe1c86355ac0) | `02 · 架构与决策` 下新建全文子页（v1.0，8 Controller / 67 端点） | 成功（2026-11-27，page_id `425c164a-7ba0-8175-9cb4-fe1c86355ac0`） |
| 2 | [2026-11-22 data-warehouse 技术开发文档](https://app.notion.com/p/425c164a7ba081129227c8bf5ef3f88e) | `02 · 架构与决策` 下新建全文子页（v1.0，10 Controller / 78 端点） | 成功（2026-11-27，page_id `425c164a-7ba0-8112-9227-c8bf5ef3f88e`） |
| 3 | [02 · 架构与决策](https://app.notion.com/p/41ec164a7ba081b68f0af0e5d9c5a798) | 模块技术开发文档索引表新增 `data-bi` 与 `data-warehouse` 两行 | 成功（2026-11-27） |

## 2026-11-28 批次：ADV-141 数据库变更四步闭环 + 首版 ER 图（NOT_RUN 待同步）

背景：ADV-141 微服务拆库（monitor_db / kb_service / ai_gateway 独立库）+ 数据字典 SSOT 收口 + 首版全库 ER 图（docs/diagrams/db-er.drawio，46 表 / 38 条逻辑外键，Graphviz dot 排版）。按 docs/guides/notion-sync-guide.md，本批 Notion 影响分区为 `02 · 架构与决策`（数据字典索引行 + ER 图索引行）。

| 仓库文件 | 目标分区 | 状态 | 说明 |
| --- | --- | --- | --- |
| docs/architecture/data/DICTIONARY.md | 02 · 架构与决策 | NOT_RUN | 本会话无 Notion MCP 权限；待权限恢复后更新数据字典索引行（版本 dict-v1.2.0-20261128、表数 46、仓库路径） |
| docs/diagrams/db-er.drawio | 02 · 架构与决策 | NOT_RUN | 本会话无 Notion MCP 权限；待权限恢复后新增 ER 图索引行（46 表 / 38 条逻辑外键） |

## 2026-11-28 批次：ADV-143 bi 废弃功能表清理 + ADV-141 欠账补传（Notion 同步）

背景：Bean 确认 bi_field_permission / bi_meeting_board_setting / bi_row_permission 为废弃功能删除的一部分（ADV-131/132/135，git c6de3d5 / 45465af，后端+前端+seed 全移除，运行库 data_bi 无表、ER 图无实体），本批清理文档残留登记并同步 Notion；ADV-141 两条 NOT_RUN 一并清账。

| # | Notion 页面 | 更新内容 | 结果 |
| --- | --- | --- | --- |
| 1 | [2026-11-22 data-bi 技术开发文档](https://app.notion.com/p/425c164a7ba081759cb4fe1c86355ac0) | 整页替换为仓库 v1.1：8→6 Controller、67→56 端点、16→13 张 bi\_\* 表，§3.6/§7/§8.3 改「已移除」注记，补 Flyway 配置要点 | 成功（page_id 425c164a-7ba0-8175-9cb4-fe1c86355ac0，2026-11-28T14:46 UTC）；回读抽验版本头 v1.1、端点合计 56、变更记录 v1.1 行全部命中 |
| 2 | [02 · 架构与决策](https://app.notion.com/p/41ec164a7ba081b68f0af0e5d9c5a798) | 关键资产索引定点更新 3 处：①数据字典行改 `docs/architecture/data/DICTIONARY.md`（dict-v1.2.2-20261128，8 业务库 96 张表 + ADV-143 清理 3 张废弃功能表登记，清除旧路径 docs/data/DATA-DICTIONARY.md）；②新增「全库 ER 关系图 docs/diagrams/db-er.drawio（46 实体 / 38 条逻辑外键，五域）」行；③模块文档表 data-bi 行改 v1.1 | 成功（整页重建，page_id 不变）；回读抽验 3 处全部命中 |
| 3 | files.json | ADV-141 两条 NOT_RUN（DICTIONARY.md / db-er.drawio）转 synced；新增 data-bi.md v1.1 条目（synced） | 完成 |

过程记录与纠偏：02 分区首次「新增 ER 行」定点更新时把「关键资产索引」表写坏（整段退化为单行转义文本），经回读发现后已用整页 replace_content 重建该页（7 个子页引用全部保留，无内容丢失），Notion update_content 对已损坏 inline 文本的 old_str 匹配不可修复，整页重建是唯一恢复路径。ADV-141 欠账至此清零。

## 2026-11-28 批次：ADV-148 Notion 同步红线统一治理（02 分区规则行已同步，07 导航口径待评估）

背景：系统性治理——所有 agent 干完活不更新 Notion 的根因治理，落地统一规则 `.agent/rules/notion-doc-sync.md`（model_decision 触发，覆盖全部 13 单元）+ `AGENTS.md` 全局红线第 8 条 + 13 个 `.codex/agents/*.toml` 第 6 条 Notion 同步红线注入 + 批准 JSON 哈希轮换。Notion 分区欠账（02 规则行 / 03 SC-005~007 APPROVED + 索引行 / 05 / 06 索引行 / 08 决策行）已由并行代理全部完成并回读确认，本批台账按该结果登记。

| 仓库文件 | 目标分区 | 状态 | 说明 |
| --- | --- | --- | --- |
| .agent/rules/notion-doc-sync.md | 02 · 架构与决策 | 成功（并行代理完成+回读确认） | 02 分区第四条文档同步闭环规则行，已回读确认后转 synced |
| .codex/agents/*.toml（13 单元） | 07 · Agent 体系（仅导航口径） | repo_only | 按 guide 第 2 节不复制正文；07 分区单元数量口径如需同步由后续批次评估 |

本批无其他 NOT_RUN 遗留；07 分区导航口径待后续批次评估。

## 2026-11-29 批次：ADV-149 kodus/ocr 审查工具分配（07 分区工具体系行已同步）

背景：Bean 指令「代码审查加了kodus、open-review-code，sonar这些，要合理分配到对应的agent工作规范里边」。agents/registry.json 五角色补挂 kodus/ocr，6 个 TOML 注入三层分工口径，5 个 runbook 工具表同步，11 批准资产哈希轮换，verify 1857 项 PASS，commit d74b352/56f0feb 已推送。

| 仓库文件 | 目标分区 | 状态 | 说明 |
| --- | --- | --- | --- |
| agents/registry.json + 6 TOML + 5 runbooks | 07 · Agent 体系（工具体系结论行） | 成功 | 主控代登记索引行（本批写者=main_orchestrator 在场），update_content 定点插入「工具体系（2026-11-28 · ADV-149）」段并回读确认 |

本批无 NOT_RUN 遗留。

## 2026-11-30 批次：ADV-152 Sonar 全量修复批次3+4 收尾（07 分区工具体系结论行 NOT_RUN 待补）

背景：Bean 指令链「先全量提交，然后重新扫描」→ Sonar 最高化存量修复批次3/4 收口。执行事实：批次3（commit a793a4c，62 文件）清 148 条 CRITICAL（S1192/S1541/S134/S1067 集中消化，含 BiSqlValidator 拆辅助方法丢 return 的编译损伤热修）；批次4（commit 9f73d08，13 文件）复杂度拆分（KbIngestionOrchestrator 拆 9 辅助方法圈 18→合格、Neo4jGraphWriter writeNodes/writeEdges、HybridRetrievalStoreClient toWikiHits/toVectorCandidates、ChartController fillDataRows、DatasetServiceImpl applyExistingSettings、MaterializedTableRefreshService dorisTypeFromMetadata、SecretReencryptTool VALUE_OPTIONS 选项表、SqlParamInjector S126、ServletRequestUtil parseForwardedHops、UserOperationLogServiceImpl while 拉平）；S1192 补漏（commit 60e1724）AiGatewayClient X-Internal-Token 常量化、EsIndexWriter doc_id、SecretReencryptTool SECRET_KEYS 选项引用。本地 SonarQube 复扫（基于 60e1724，CE SUCCESS）：CRITICAL 148→8，全部安全类 NEEDS-ACCEPT 保留项（TotpUtil S4790×1、Sm4Util S5542×4、TlsSupport S5527×1+S4830×2），BLOCKER 0/MAJOR 107/MINOR 136/INFO 6；8 模块编译全绿；GitNexus detect-changes 13 文件/37 符号/12 执行流，HIGH 风险人工复核为语义保持重构无行为回归。

| Notion 页面 | 更新内容 | 结果 |
| --- | --- | --- |
| [07 · Agent 体系](https://app.notion.com/p/41ec164a7ba08186a669c38fd349bf3e) | 工具体系小节「画图技能全员化」行后追加「Sonar 全量修复批次3+4」结论行：批次3 62 文件 148 条 CRITICAL、批次4 复杂度拆分、S1192 补漏、复扫 CRITICAL 148→8（仅剩安全 NEEDS-ACCEPT）、编译/GitNexus 证据 | NOT_RUN（update_content 需审批且本会话审批策略 never，写入被拒） |

NOT_RUN：07 分区批次3/4 结论行（待 Notion 写权限/审批策略恢复后，以本批表格行文案补写并回读确认）。其余 Notion 义务（files.json 复合条目已登记 not_run 状态）无额外 NOT_RUN。

## 2026-11-29 批次：ADV-152 Sonar 全量修复批次2（07 分区工具体系行）

背景：Bean 指令全量修复 Sonar 存量并保持两个子代理并行。执行事实：批次2 落盘 commit aa4c62c（187 文件，+9029/-3479）+ 热修 2cf6b4f（admin-api 2 处编译损伤：TotpController 静态字段 + SysUserController 注入字段）；全仓 mvn verify（含测试）BUILD SUCCESS；secrets 扫描 api/ gateway/ 无命中；GitNexus detect-changes HIGH（252 符号/181 文件）逐项人工复核放行（行为保持重构，无签名变更）；本地 SonarQube 复扫（基于 2cf6b4f）BLOCKER 清零、CRITICAL 剩 148（S1192×43/S1541×39/S134×16/S1067×16/S3776×10/S121×10 + 安全类×8，批次3 目标）、MAJOR 4168（S1176×2180 等下一阶段）。Jira ADV-152 已评论（commentId 10081）。

| Notion 页面 | 更新内容 | 结果 |
| --- | --- | --- |
| [07 · Agent 体系](https://app.notion.com/p/41ec164a7ba08186a669c38fd349bf3e) | 工具体系小节追加「Sonar 全量修复批次2（ADV-152 续）」结论行：批次范围、热修根因、验证证据、复扫残留分布与下一阶段口径 | 成功（update_content 回执） |

本批无 NOT_RUN 遗留（Notion 主控在场直接写）。

## 2026-11-29 批次：ADV-150 Notion 全量分区盘点补传（8 分区逐个对照仓库事实源）

背景：Bean 指令「不是最近 3 天，是每个栏目去检查，哪个漏，一次过全面补全」，并要求「出错 agent 要么自己去查，要么重新发 agent，不能选择性遗忘」。逐分区 fetch 回读对照仓库事实源，缺失索引用 update_content 精确 old_str 补登并标注「ADV-150 代登记」；Notion 只做导航不复制正文。

| 分区 | pageId | 补登内容 | 结果 |
| --- | --- | --- | --- |
| 01 · 产品与需求 | 41ec164a-7ba0-816a-b93f-e2d852865e99 | 索引补 3 行：数据平台需求文档/产品方案（指向既有子页 420c164a-7ba0-8101-… / 420c164a-7ba0-8127-…，仓库合并稿 `docs/product/DATA-PLATFORM-PRD-V1.0.md`）+ ADV-129 kb-service Phase0 PRD 行（repo-only） | 成功（update_content 回执 + 回读确认） |
| 02 · 架构与决策 | 41ec164a-7ba0-81b6-8f0a-f0e5d9c5a798 | 关键资产索引补 dw-bi-migration 子文档行（MODEL/SYNC/METRIC）；模块文档表补 kb-service / monitor-service / ai-gateway-service 三行「待建（ADV-147）」 | 成功（update_content 回执 + 回读确认） |
| 03 · 体验与设计 | 41ec164a-7ba0-81cb-a1e9-c595fec39951 | 索引补记表加 2026-11-23 Figma 对齐批次汇总行（ui-visual v1.2.1 / page-patterns v1.3.0 / table v1.2.3 / component-library v1.1.0，8 资产） | 成功（update_content 回执 + 回读确认） |
| 04 · 工程与质量 | 41ec164a-7ba0-81e4-896a-e3967f83d147 | 补 4 行（均标 2026-11-29 ADV-150 代登记）：ADV-116~119 tech-debt（`docs/changelog/ADV-116-119-tech-debt-cleanup.md`）、ADV-127 图谱强制步骤、ADV-142 Flyway、ADV-148 统一治理 | 成功（update_content 回执 + 回读确认） |
| 05 · 安全与合规 | 41ec164a-7ba0-81ff-8915-e4ad8231a6c7 | 安全规范表 2→9 份（规则数取自 catalog.json：15/16/8/8/8/8/8/3/3）+ 配套资产段（gw-sec-compliance-matrix.xlsx、deps-baseline.csv、v1-security-baseline.md、security-audit-20261122-v1iter.md、CI 门禁、kodus/ocr） | 成功（update_content 回执 + 回读确认） |
| 06 · 运维与发布 | 41ec164a-7ba0-8177-bc64-fa28533ec54d | 新增「ADV-150 补登」表 4 行：compose 30 服务全量编排行（含 neo4j / kb-service / ai-gateway-service / monitor-service 等新域）、MySQL 基线（12 init SQL + 1 migration 增量 + 各模块 Flyway `db/migration/` 为运行时迁移 SSOT）、doris/seatunnel/nginx 编排资产、CI 门禁（`.github/workflows/quality.yml`）+ `docs/guides/local-compose-basics.md` | 成功（update_content 回执 + 回读确认） |
| 07 · Agent 体系 | — | 已由 ADV-149 批次同步（工具体系结论行），本批核对无新增缺口 | 无需改动 |
| 08 · 会议与决策 | 41ec164a-7ba0-8160-9add-e46d15b908d1 | 决策索引补 6 行：ADV-141（commit f2ffba3）、ADV-142（commit 1b0c861）、ADV-143（commit b56e8fe/fd2bbbc）、ADV-144+ADV-146（commit 0de3906/8a7ed1e）、ADV-149 kodus/ocr（commit d74b352），日期均按 git log 核实 | 成功（update_content 回执 + 回读确认） |

代理处置记录（不遗忘）：p01/p02/p03/p05/p06 网关 503/504/429 失败，其分区工作由主控接手完成；p04_08 代理先确认仍在 running，明确收窄为「只做 08、不得碰 04」，后因 08 无人落笔由主控中断并亲自补齐；adv148_docs_jira 首轮 429 实为建单已成功（ADV-150 id 10162），代理核实后未重复建单，仅补描述并流转進行中。Jira：https://beanchan123321.atlassian.net/browse/ADV-150（待本批 commit 后补完成评论并关单）。

## 2026-11-29 批次：ADV-151 testgen 混合单测生成接入（07 分区工具体系行已同步）

背景：Bean 指令「V1 还是测试工具，一个是AI的，一个是静态的，抄过来，安培给对应的agent，包括压测的jmeter」。核查结论：AI 工具=V1 quality-platform/testgen（EvoLLM 混合单测生成，v2 缺失→本批接入 quality/testgen/），静态工具=ast-grep（ADV-127 已全量移植，不重复），JMeter（v2 registry+runbook+quality/jmeter 已就绪，不重复）。agents/tools/registry.json+MANUAL 新增 testgen 条目，ai_test_engineer/java_developer 双角色挂载（agents/registry.json+2 TOML+2 runbook），LLM 网关=zcode glm-5.3-flash（凭据 .env.quality.local 不入库），冒烟实测 glm-5.3-flash 一次成功（Token 7523）。verify 1858 项 PASS，detect-changes 0 业务流程影响。

| 仓库文件 | 目标分区 | 状态 | 说明 |
| --- | --- | --- | --- |
| agents/tools/registry.json + MANUAL + agents/registry.json + 2 TOML + 2 runbooks | 07 · Agent 体系（工具体系结论行） | 成功 | 主控代登记（写者=main_orchestrator 在场），update_content 追加工具体系段 ADV-151 行并回读确认 |

本批无 NOT_RUN 遗留。

## 2026-11-29 批次：ADV-147/145 三域文档建档与补登（02 分区技术文档 + 01 分区需求/产品文档）

背景：Bean 指令「待建都要建啊，不要这些todo，全部一次不补做好」。三域服务（kb-service / monitor-service / ai-gateway-service）Notion 02 分区模块表「待建」占位清零，01 分区需求文档与产品文档补登三域 REQ-29～31 / US-33～43（依据 2026-11-29 代码实态核对）。前置批次 ADV-150（8 分区补传、commit 630e599/4d80dbd）已收口。

| Notion 页面 | 更新内容 | 结果 |
| --- | --- | --- |
| [2026-11-29 kb-service 技术开发文档](https://app.notion.com/p/426c164a7ba081169d2fe51271dc9ef8) | 新建子页：admin-api 基准十节结构，内容以 docs/architecture/kb-service/CURRENT.md 为源（7 Controller/33 端点/kb_service 独立库 11 业务表/Flyway V1～V8/前端 5 页/ADR-005） | 成功（page_id 426c164a-7ba0-8116-9d2f-e51271dc9ef8；两处措辞回读纠偏后更新命中） |
| [2026-11-29 monitor-service 技术开发文档](https://app.notion.com/p/426c164a7ba081bdb04fc219fc11af2c) | 新建子页：同结构（8 Controller/30 端点/monitor_db 独立库 7 业务表/RocketMQ+Redis/前端 5 页/ADR-005） | 成功（page_id 426c164a-7ba0-81bd-b04f-c219fc11af2c） |
| [2026-11-29 ai-gateway-service 技术开发文档](https://app.notion.com/p/426c164a7ba0812fa835ff70de44fc0b) | 新建子页：同结构（2 Controller/7 端点/ai_gateway 独立库 3 业务表/Flyway V1～V2/AES-256-GCM/ADR-005） | 成功（page_id 426c164a-7ba0-812f-a835-ff70de44fc0b） |
| [02 · 架构与决策](https://app.notion.com/p/41ec164a7ba081b68f0af0e5d9c5a798) | 模块表 3 行「待建」换子页链接+v1.0 状态；ADR 索引补 ADR-005 行；关键资产索引补 ADR-005 与三份 CURRENT.md 行 | 成功（update_content 回执；回读命中） |
| [需求文档 V1.1](https://app.notion.com/p/425c164a7ba08155946dfc8979407228) | 头部口径 7→10 模块；§6 后新增 REQ-29/30/31 三节；§9 开发模块范围表补 3 行；版本记录加 v1.1 行；标题改「需求文档 V1.1（ACTIVE）」 | 成功（update_content/update_properties 回执；唯一警告为 <US> 字面量按原文保留，无内容影响） |
| [产品文档 V1.1](https://app.notion.com/p/425c164a7ba0816d8232da6ae36976df) | 头部口径 7→10 模块；§1 承接范围补 REQ-29～31/US-33～43；新增 §15 三域功能方案（US-33～37 知识库/US-38～42 监控/US-43 AI 模型配置，含 AC-33-x～AC-43-x）；§14/§16 引用链与事实源补登；原 §16 变更记录改 §17；版本记录加 v1.1 行；标题改「产品文档 V1.1（ACTIVE）」 | 成功（首次版本记录行 old_str 转义不匹配，重新 fetch 取精确文本后二次写入命中；章节重复编号一并修正） |

files.json 同步补 4 个新架构文档条目（index 模式，02 分区）。本批无 NOT_RUN 遗留。

## 2026-11-29 批次：ADV-152 全量质量链练兵收口（07 分区工具体系行）

背景：Bean 指令主控带全部 agent 实弹练兵，Sonar/ocr/kodus/testgen 全部真实调用 + Sonar 51 条存量清零 + 90% 覆盖率目标。执行事实：Sonar 15 语言 profile 最高化并关联项目；存量 51 条（3 BLOCKER/7 CRITICAL/34 MAJOR/7 MINOR）分 A/B 两修复单元清零（commit 6134963）；kodus 全量评审 23 文件 0 问题（jobId 4fee2ed2）；ocr 两轮 AI 评审 14+6 findings 全部修复（二轮 commit 2b32c14）；全仓 mvn verify 13 模块绿 + GW-SEC 通过 + secrets 扫描通过；GitNexus impact/detect-changes 按纪律执行（CRITICAL 风险逐项人工确认无行为回归）。Sonar 复扫上传被 Automatic Analysis 冲突阻断（API 无关闭接口，需网页端 https://sonarcloud.io/project/configuration/general?id=beanchan123321_ai-demo-v2 手动关闭后跑 scripts/sonar-scan.ps1）；覆盖率全仓 33.2%/分支 26.0%，90% 目标差距与分批路线落仓库 .artifacts/agent-system/adv152/run1/main_orchestrator/coverage-gap.md。

| Notion 页面 | 更新内容 | 结果 |
| --- | --- | --- |
| [07 · Agent 体系](https://app.notion.com/p/41ec164a7ba08186a669c38fd349bf3e) | 工具体系小节追加「全量质量链练兵（ADV-152）」结论行：profile 最高化、51 条清零、kodus 0 问题、ocr 两轮 20 findings、verify/GW-SEC 绿、复扫与覆盖率状态及仓库证据指针 | 成功（update_content 回执 + 回读确认） |

NOT_RUN：Sonar 复扫上传与 51 条消警对比（网页端关 Automatic Analysis 后由主控补跑）；testgen 大类生成（网关断流 2 次，产物红线要求人工审核，改走覆盖差距评估）。

## 2026-11-29 批次：ADV-153 单会话执行落地（07 分区执行模式口径）

背景：Bean 指令链「还是区分吧」→「还是不区分」→「13 个 agent 的 toml 和 md 也都不要了」。根因 = 多 Agent 并发压垮 zcode LLM 网关（历史 504）+ Antigravity 自定义 Agent 4 倍计费（官方 issue #1890 口径）。双端禁用子 Agent：13 执行单元降级为主会话按 SPEC-ROUTING-MATRIX 逐文件归属后切换的角色指令库，唯一执行依据 = agents/runbooks/<unit>.md；删除 .codex/agents/*.toml、.agent/agents/*.md 与 sync_antigravity_agents.py；SPEC-AGENT-DISPATCH 升 1.2.0、SPEC-ROUTING-MATRIX 升 1.1.0、STD-ORCHESTRATION 升 1.2.5；40 批准资产哈希轮换（旧值进 previous_sha256），TOML 资产条目删除（217→204），verify 1819 项全绿。

| Notion 页面 | 更新内容 | 结果 |
| --- | --- | --- |
| [07 · Agent 体系](https://app.notion.com/p/41ec164a7ba08186a669c38fd349bf3e) | 头部「机器配置」改「执行模式」口径；当前规模表机器配置行改无实例化配置；新增「执行模式（2026-11-29 · ADV-153）」结论段（根因+角色切换+任务包前置+两规范核验+保留纪律清单）；维护规则「TOML 变更」改「runbook 变更」 | 成功（update_content 回执 + 回读确认） |

说明：files.json 历史复合条目（ADV-149/151 涉 13 TOML 的行）因 TOML 删除显示 FILE_MISSING 属预期退役，本批登记 ADV-153 复合条目并注记。本批无 NOT_RUN 遗留（Notion 主控在场直接写）。

## 2026-11-29 批次：ADV-155 drawio-skill 全员化（07 分区工具体系行）

背景：Bean 裁决「drawio-skill 应该所有人都要，架构要画项目架构图，开发要画流程图」。13 个执行单元全部登记 drawio-skill（agents/registry.json skills 数组 + agents/runbooks/*.md Skills 行）；AGENTS.md 画图协议改 drawio-skill 口径并补安全基线红线「规则与命令清单见 .agent/rules/security-baseline.md」；批准资产 16 项哈希轮换（counts.skills 9→10、approved_assets 204→205）；verify 1833 项全绿；commit 3555849 推送 origin/main，ADV-155 Jira 已流转完成。

| Notion 页面 | 更新内容 | 结果 |
| --- | --- | --- |
| [07 · Agent 体系](https://app.notion.com/p/41ec164a7ba08186a669c38fd349bf3e) | 工具体系小节追加「画图技能全员化（ADV-155）」结论行：13 单元登记、架构/开发画图分工、diagram-standards 口径、16 项哈希轮换与 verify 证据 | 成功（update_content 回执 + 回读确认） |

本批无 NOT_RUN 遗留。

## 2026-11-30 批次：ADV-152 本地 Sonar 复扫全清（257→1，仅 S2143 Accepted）

背景：Bean 指令「直接去本地 sonar 下重新拉取」，按最新基线继续收口。本地 SonarQube（`http://localhost:9000`，projectKey `beanchan123321_ai-demo-v2`）复扫 257 条（CRITICAL 9 / MINOR 1 / INFO 1），本轮修复后复扫 **TOTAL=1**。

修复与处置：S2184 求和溢出（AiInvokeService 先转 long）；S3776 认知复杂度（AiGatewayClient.streamChat 抽出 buildStreamRequest/dispatchDelta + 新增 AiGatewayClientStreamTest 3 用例）；S4790/S5542×4/S5527/S4830×2 共 8 条安全类按方法/类级 `@SuppressWarnings` 局部抑制并写明 RFC/互通/逃生开关依据（密码学与 TLS 行为未改，属规则抑制非整改）；S2143（jjwt 0.13 仅接受 java.util.Date）经 `sonar api post /api/issues/do_transition` 标记 Accepted（issueStatus=ACCEPTED，理由已写入 Sonar 评论）。

证据：`mvn verify` 绿（scripts/sonar-scan.ps1 内置全量测试）；`ANALYSIS SUCCESSFUL`；GitNexus `detect-changes --scope all` 86 文件/157 符号/7 执行流/HIGH，人工复核为注解、注释、内部实现抽取与测试，无公开 API、路由、序列化契约变更。

| Notion 页面 | 更新内容 | 结果 |
| --- | --- | --- |
| [07 · Agent 体系](https://app.notion.com/p/41ec164a7ba08186a669c38fd349bf3e) | 待补：工具体系小节追加「本地 Sonar 复扫全清（ADV-152 批次5）」结论行（257→1、S2143 Accepted、8 条安全类为规则抑制） | NOT_RUN（沿用本任务既有口径：审批策略 never，Notion 正文未写入；文案已备于本段，权限/指令恢复后补写） |

本批 NOT_RUN：Notion 07 分区结论行写入（原因如上）。仓库侧 memory 笔记 `memory/notes/adv152-sonar-batch34-critical-clear.md` 已同步批次5 记录。


## 2026-11-30 批次：企业智能中枢 AI 架构演进 · 第一步（边界收口与本体零耦合）

背景：落盘 `docs/architecture/ADR-ai-platform-ontology-roadmap.md`；`ai-gateway-service` 收口 AI 设置（模型连通性测试、护栏策略、租户配额统计）；`kb-service` 落盘 Flyway `V9__kb_base_rag_config.sql`（`kb_base` 新增 8 个 `rag_*` 策略字段）、`POST /api/kb/retrieval/debug` 与 `OntologyBoundaryArchTest`（ArchUnit 禁反向耦合）；前端分家一级菜单「AI 设置」与「知识库」（含 `10-ai-settings-menu-seed.sql`），同步 `DICTIONARY.md` 与 `db-er.drawio`。

| Notion 页面 | 更新内容 | 结果 |
| --- | --- | --- |
| [02 · 技术架构](https://app.notion.com/p/41ec164a7ba081ebb830f120b2292ea5) | 待补：登记 `ADR-ai-platform-ontology-roadmap.md`（ai-gateway-service / kb-service / ontology 零耦合边界 + ai-agent-service 权限交集契约） | NOT_RUN（本会话未调用 Notion MCP 写正文，待同步窗口补写） |
| [02 · 数据字典与表归属](https://app.notion.com/p/41ec164a7ba081ebb830f120b2292ea5) | 待补：登记 `kb_base` 新增 `rag_*` 8 列（`V9__kb_base_rag_config.sql`）与菜单种子 `10-ai-settings-menu-seed.sql` | NOT_RUN（本会话未调用 Notion MCP 写正文，待同步窗口补写） |

本批 NOT_RUN：Notion 02 分区架构与数据字典索引补写（原因同上）。


## 2026-11-30 批次：企业级 AI 生产增强三件套（调用审计成本看板 / 文档版本归档 / RAG 黄金评测集）

背景：落盘 `V3__ai_call_audit.sql`、`V10__kb_doc_version_and_eval.sql`，同步 `DICTIONARY.md`（含 `ADV-12-approved.json` 哈希轮换）与 `db-er.drawio`；实现 `ai-gateway-service` 异步无明文审计与成本看板、`kb-service` 文档版本替换/过期补偿归档与 RAG 过滤、`kb-service` 黄金评测集与回归对比；前端新增 `AiAuditDashboard.vue`、`KbEvalManage.vue` 并升级 `KbDocumentManage.vue`（含 `10-ai-settings-menu-seed.sql` 菜单权限）。

| Notion 页面 | 更新内容 | 结果 |
| --- | --- | --- |
| [02 · 数据字典与表归属](https://app.notion.com/p/41ec164a7ba081ebb830f120b2292ea5) | 待补：登记 `ai_call_audit`、`kb_document` 版本/生命周期 4 列、`kb_eval_case`、`kb_eval_run` | NOT_RUN（本会话未调用 Notion MCP 写正文，待同步窗口补写） |

本批 NOT_RUN：Notion 02 分区数据字典增量登记（原因同上）。

## 2026-12-01 批次：知识库「本体建模」菜单收口至企业本体中枢（第一步）

背景：本体建模已全量迁移至企业本体中枢 `/ontology`；kb 菜单为死入口。第一步只收口前端菜单、种子与文档，不动 kb 后端本体接口与本体审批流。存量库迁移脚本 `ops/mysql/migration/20261201-kb-ontology-menu-retire.sql` 保留菜单 ID 并下线 203 菜单；本体中枢页面权限码由 `kb:ontology:view` 改为 `ontology:hub:view`，权限 ID 不变。

| Notion 页面 | 更新内容 | 结果 |
| --- | --- | --- |
| [02 · 架构与决策](https://app.notion.com/p/41ec164a7ba081b68f0af0e5d9c5a798) | 关键资产索引新增「kb 菜单收口迁移」行（菜单 203 下线、ontology:hub:view 权限码迁移与 kb 审批流保留口径） | 成功（update_content 回执 + 回读确认） |
| [2026-11-29 kb-service 技术开发文档](https://app.notion.com/p/426c164a7ba081169d2fe51271dc9ef8) | 状态行升 v1.1；第 10 节前端映射改 4 页并注明收口至 `/ontology`；版本表新增 v1.1 结论行 | 成功（update_content 回执 + 回读确认） |

本批 Notion 02 分区已按「主控代登记索引/结论行」完成；kb-service 正文 SSOT 在仓库 docs/architecture/kb-service/CURRENT.md。

## 2026-12-01 批次：KB 文档上传/归档守卫/版本链（ADV-156）

背景：用户三诉求落地——新建文档弹窗支持文件上传（魔数+SHA-256 校验）、lifecycle 非 ACTIVE 禁止编辑/删除/上传新版（后端 409 守卫 + 前端按钮隐藏）、`GET /kb/documents/{id}/versions` 版本链双向追溯查询 + 前端版本链抽屉。

| Notion 页面 | 更新内容 | 结果 |
| --- | --- | --- |
| [02 · 架构与决策](https://app.notion.com/p/41ec164a7ba081b68f0af0e5d9c5a798) | 关键资产索引新增「KB 文档上传/归档守卫/版本链」行（ADV-156 三诉求与验证结论） | 成功（update_content 回执） |

本批 Notion 02 分区已按「主控代登记索引行」完成；kb-service 正文 SSOT 在仓库。

## 2026-12-01 批次：RBAC 数仓物化、安全基座加固与 Ontology↔Agent↔Admin Action 闭环（LOCAL-20261201-ONTOLOGY-RBAC-E2E）

背景：完成 `ODS(cdc_*) -> ADS(ads_ont_*) -> 数据集 -> Ontology` 分层建模与 `InternalOntologyController`（`/internal/ontology/table-columns`、`/preview-objects`）；`dw_sync_task` 新增 `exclude_columns`（`V2__sync_task_exclude_columns.sql`）过滤敏感列；网关/`common`/`ontology-service`/`ai-agent-service` 淘汰 `X-Acl-Roles` 改读 Redis 实时权限快照并强制 `X-Tenant-Sig`；打通 `admin-api` `/internal/org/user-scope`、`ai-agent-service` `/internal/agent/target-enabled` 与 `/api/agent/runs/dispatch-action`（含 `V4__register_admin_tools.sql`）与 Ontology Action 审批写回及 CDC 回流。

| Notion 页面 | 目标 PageId / 待补内容 | 结果 |
| --- | --- | --- |
| [02 · 数据字典与表归属](https://app.notion.com/p/41ec164a7ba081ebb830f120b2292ea5) | `41ec164a7ba081ebb830f120b2292ea5`：待补 `dw_sync_task.exclude_columns`（19 列）及 `V4__register_admin_tools.sql` 种子说明 | NOT_RUN（本会话未调用 Notion MCP，待同步窗口补写） |
| [02 · 架构与决策](https://app.notion.com/p/41ec164a7ba081b68f0af0e5d9c5a798) | `41ec164a7ba081b68f0af0e5d9c5a798`：待补 `data-warehouse` 列排除与薄适配层、Redis+`X-Tenant-Sig` 安全加固、Ontology↔Agent↔Admin Action 闭环索引行；缺口上报：`docs/architecture/ontology-service/CURRENT.md` 尚待 `solution_architect` 独立建档，产品需求口径待 `product_manager` 补齐 | NOT_RUN（本会话未调用 Notion MCP，待同步窗口补写） |

本批 NOT_RUN：Notion 02 分区架构与数据字典索引补写（原因：本会话仅做规范补账与本地复核，未调用 Notion MCP）。

## 2026-12-01 批次：补齐 RoleGroup 本体建模与 5 类 18 个 Admin Action 全量闭环（LOCAL-20261201-ROLEGROUP-18ACTIONS）

背景：新增 `ads_ont_role_group` 物化表与数据集（`ds:386105124314939392`），扩展 `data-warehouse` `AiDataQueryServiceImpl`/`InternalOntologyController` 支持 `in_or_null`（兼容 `dept_id IS NULL` 通用角色组）；新增 `RoleGroup` 本体类及 3 条关系；Flyway `V5__20261201_register_remaining_admin_tools.sql` 补齐 16 个平台工具（合计 18 个），完成 5 本体类 × 18 Action 绑定与 `v1.2.0-rolegroup-18actions` 快照发布，修复 `ontology-service` `ADMIN_API_URL` 端口（`8081 -> 8082`）并通过 24 项 `drift-check` 与跨对象闭环验收。

| Notion 页面 | 目标 PageId / 待补内容 | 结果 |
| --- | --- | --- |
| [02 · 数据字典与表归属](https://app.notion.com/p/41ec164a7ba081ebb830f120b2292ea5) | `41ec164a7ba081ebb830f120b2292ea5`：待补 `V5__20261201_register_remaining_admin_tools.sql`（16 个工具种子）说明 | NOT_RUN（本会话未调用 Notion MCP，待同步窗口补写） |
| [02 · 架构与决策](https://app.notion.com/p/41ec164a7ba081b68f0af0e5d9c5a798) | `41ec164a7ba081b68f0af0e5d9c5a798`：待补 `RoleGroup` 本体建模、`in_or_null` 行级过滤与 5 类 18 Action 闭环索引行 | NOT_RUN（本会话未调用 Notion MCP，待同步窗口补写） |

本批 NOT_RUN：Notion 02 分区索引补写（原因：本会话仅做规范补账与本地复核，未调用 Notion MCP）。

## 2026-12-01 批次：KB 组织权限中间表（V11/V12）与 RAG 三通道权限绑定（LOCAL-20261201-KB-ACL-RAG）

背景：新增 `kb_base_acl_dept` / `kb_document_acl_dept` 中间表替代大部门数 CSV 瓶颈（`V12__kb_acl_dept_join_tables.sql`），补充 `kb_document` `share_type`/`acl_dept_ids`/`content_text`（`V11`）数据字典与 ER 图，并将 `kb-service` MyBatis SQL 全量收口至 `mapper/*.xml`；RAG 召回（ES `kb_wiki_idx` / `kb_chunk_idx` + Milvus `kb_chunk_vec` + LLM Wiki `source_doc_ids`）全部绑定空间与文档可见性权限。

| Notion 页面 | 目标 PageId / 待补内容 | 结果 |
| --- | --- | --- |
| [02 · 数据字典与表归属](https://app.notion.com/p/41ec164a7ba081ebb830f120b2292ea5) | `41ec164a7ba081ebb830f120b2292ea5`：待补 `kb_base_acl_dept` / `kb_document_acl_dept` 与 `kb_document` V11/V12 索引行 | NOT_RUN（本会话未调用 Notion MCP，待同步窗口补写） |
| [02 · 架构与决策](https://app.notion.com/p/41ec164a7ba081b68f0af0e5d9c5a798) | `41ec164a7ba081b68f0af0e5d9c5a798`：待补 `kb-service` 中间表与 RAG 三通道权限绑定结论行 | NOT_RUN（本会话未调用 Notion MCP，待同步窗口补写） |

本批 NOT_RUN：Notion 02 分区索引补写（原因：本会话未调用 Notion MCP）。

## 2026-12-01 批次：平台可观测指标入仓（03_平台可观测域）与只读观测本体（LOCAL-20261201-AGENT-OBS-DW）

背景：注册 `agent-mysql` / `gateway-mysql` 数据源并启动 `cdc_ai_agent_run`、`cdc_ai_agent_step`、`cdc_ai_route_eval_run`、`cdc_ai_call_audit` 4 个 CDC 任务（严格 `excludeColumns` 排除所有对话正文、Prompt 与入出参载荷，禁同步 `ai_mcp_server`/`ai_model_config`/`ai_agent`/`ai_skill`）；创建 `ads_obs_agent_run`、`ads_obs_agent_step_audit`、`ads_obs_route_eval`、`ads_obs_gateway_audit` 4 张 ADS 表并归入 `03_平台可观测域` 数据集及完整状态枚举字典；挂载只读观测本体 `AgentRunMetric` 与 `AgentStepAudit`（`rowScopeField="tenant_id"`，零写 Action）并发布快照 `v1.5.0-obs-readonly`；同步补充 `.agent/rules/data-warehouse-standards.md`。

| Notion 页面 | 目标 PageId / 待补内容 | 结果 |
| --- | --- | --- |
| [02 · 数据字典与表归属](https://app.notion.com/p/41ec164a7ba081ebb830f120b2292ea5) | `41ec164a7ba081ebb830f120b2292ea5`：待补 `03_平台可观测域` 4 张 `ads_obs_*` 表及列排除规范说明 | NOT_RUN（本会话未调用 Notion MCP，待同步窗口补写） |
| [02 · 架构与决策](https://app.notion.com/p/41ec164a7ba081b68f0af0e5d9c5a798) | `41ec164a7ba081b68f0af0e5d9c5a798`：待补可观测入仓与只读观测本体架构结论行 | NOT_RUN（本会话未调用 Notion MCP，待同步窗口补写） |

本批 NOT_RUN：Notion 02 分区索引补写（原因：本会话未调用 Notion MCP）。

## 2026-12-01 批次：Agent ↔ Ontology ↔ Skill/Tool 运行时闭环（LOCAL-20261201-AGENT-ONTOLOGY-LOOP）

背景：对齐 `OntologyToolClient` HMAC 签名头（`X-Tenant-Sig` + `X-User-Sig`）并在 `OntologyToolClient` / `PlatformToolExecutor` 新增 `ontology_preview_objects`、`ontology_action_dry_run`、`ontology_action_dispatch`；新增 `V7__register_ontology_runtime_tools.sql`（严禁注册审批通过/签发票据工具）；完善 `AgentOrchestratorService` `SKILL` 分派；创建并发布 `admin-user-offboarding-sop` 与 `admin-role-audit-sop`，绑定为 `User.user_offboarding` 与 `Role.role_compliance_audit` 并发布快照 `v1.4.0-agent-ontology-loop`；配置 `admin-ops-specialist`、更新 `enterprise-supervisor` 并新增 4 条路由评测用例。

| Notion 页面 | 目标 PageId / 待补内容 | 结果 |
| --- | --- | --- |
| [02 · 数据字典与表归属](https://app.notion.com/p/41ec164a7ba081ebb830f120b2292ea5) | `41ec164a7ba081ebb830f120b2292ea5`：待补 `V7__register_ontology_runtime_tools.sql`（3 个本体运行时工具）说明 | NOT_RUN（本会话未调用 Notion MCP，待同步窗口补写） |
| [02 · 架构与决策](https://app.notion.com/p/41ec164a7ba081b68f0af0e5d9c5a798) | `41ec164a7ba081b68f0af0e5d9c5a798`：待补 `Agent ↔ Ontology ↔ Skill/Tool` 运行时闭环与防自提权护栏结论行 | NOT_RUN（本会话未调用 Notion MCP，待同步窗口补写） |

本批 NOT_RUN：Notion 02 分区索引补写（原因：本会话未调用 Notion MCP）。

## 2026-12-01 批次：平台可观测指标入仓（03_平台可观测域）与只读观测本体（LOCAL-20261201-AGENT-OBS-DW）

背景：注册 `agent-mysql` / `gateway-mysql` 数据源并启动 `cdc_ai_agent_run`、`cdc_ai_agent_step`、`cdc_ai_route_eval_run`、`cdc_ai_call_audit` 4 个 CDC 任务（严格 `excludeColumns` 排除所有对话正文、Prompt 与入出参载荷，禁同步 `ai_mcp_server`/`ai_model_config`/`ai_agent`/`ai_skill`）；创建 `ads_obs_agent_run`、`ads_obs_agent_step_audit`、`ads_obs_route_eval`、`ads_obs_gateway_audit` 4 张 ADS 表并归入 `03_平台可观测域` 数据集及完整状态枚举字典；挂载只读观测本体 `AgentRunMetric` 与 `AgentStepAudit`（`rowScopeField="tenant_id"`，零写 Action）并发布快照 `v1.5.0-obs-readonly`；同步补充 `.agent/rules/data-warehouse-standards.md`。

| Notion 页面 | 目标 PageId / 待补内容 | 结果 |
| --- | --- | --- |
| [02 · 数据字典与表归属](https://app.notion.com/p/41ec164a7ba081ebb830f120b2292ea5) | `41ec164a7ba081ebb830f120b2292ea5`：待补 `03_平台可观测域` 4 张 `ads_obs_*` 表及列排除规范说明 | NOT_RUN（本会话未调用 Notion MCP，待同步窗口补写） |
| [02 · 架构与决策](https://app.notion.com/p/41ec164a7ba081b68f0af0e5d9c5a798) | `41ec164a7ba081b68f0af0e5d9c5a798`：待补可观测入仓与只读观测本体架构结论行 | NOT_RUN（本会话未调用 Notion MCP，待同步窗口补写） |

本批 NOT_RUN：Notion 02 分区索引补写（原因：本会话未调用 Notion MCP）。

## 2026-12-01 批次：KB 知识绑定主链路 + 轻量元数据入仓建模 + 治理 Action 闭环（LOCAL-20261201-KB-ONTOLOGY-LOOP）

背景：在 `kb-service` 新增 `POST /internal/kb/asset-exists`（`KbInternalAssetMapper.xml`，强制 `X-Internal-Token` + HMAC 身份签名校验）；在 `data-warehouse` 注册 `kb-mysql` 数据源与 5 个 CDC 任务（`kb_wiki_page` 排除 `summary`、`kb_document` 排除 `content_text`、禁同步 `kb_chunk`/`kb_chat_*`），创建 `ads_ont_kb_base`/`ads_ont_kb_document`/`ads_ont_kb_wiki_page` 3 张 ADS 表及 `02_知识资产域` 数据集与枚举字典；`ai-agent-service` 新增 `V6__register_kb_governance_tools.sql` 补齐 6 个 KB 治理工具并停用旧 `ontology_class_list`；`ontology-service` 完成 `KnowledgeBase`/`Document`/`WikiPage` Data+Knowledge+Action 三绑定并发布 `v1.3.0-kb-three-bindings` 快照。

| Notion 页面 | 目标 PageId / 待补内容 | 结果 |
| --- | --- | --- |
| [02 · 数据字典与表归属](https://app.notion.com/p/41ec164a7ba081ebb830f120b2292ea5) | `41ec164a7ba081ebb830f120b2292ea5`：待补 `V6__register_kb_governance_tools.sql` 与 `ads_ont_kb_*` 3 张 ADS 表说明 | NOT_RUN（本会话未调用 Notion MCP，待同步窗口补写） |
| [02 · 架构与决策](https://app.notion.com/p/41ec164a7ba081b68f0af0e5d9c5a798) | `41ec164a7ba081b68f0af0e5d9c5a798`：待补 `kb-service` 知识绑定主链路、轻量元数据入仓与治理 Action 闭环结论行 | NOT_RUN（本会话未调用 Notion MCP，待同步窗口补写） |

本批 NOT_RUN：Notion 02 分区索引补写（原因：本会话未调用 Notion MCP）。

## 2026-12-02 批次：扩展 Ontology Action 元数据并升级 Supervisor 主控 Prompt（LOCAL-20261202-ONT-ACTION-SUPERVISOR）

背景：`ontology-service` 新增 `V2__20261202_ont_action_disambiguation_metadata.sql` 为 `ont_action` 补充 `risk_level`、`requires_confirmation`、`confusable_with`、`required_slots` 并初始化高危写操作与停用账号/离职回收易混对，同步更新 `OntAction`、`OntologyDtos.ActionReq`、`OntologyHubDtos.ActionSummary`、`OntBindingMapper.xml`、`OntBindingService`、`OntSemanticEngineService` 及 `DICTIONARY.md`；`ai-agent-service` 新增 `V8__20261202_upgrade_supervisor_prompt.sql` 升级 `enterprise-supervisor` 4 步流水线 Prompt。

| Notion 页面 | 目标 PageId / 待补内容 | 结果 |
| --- | --- | --- |
| [02 · 数据字典与表归属](https://app.notion.com/p/41ec164a7ba081ebb830f120b2292ea5) | `41ec164a7ba081ebb830f120b2292ea5`：待补 `ont_action` 新增 `risk_level` / `requires_confirmation` / `confusable_with` / `required_slots` 4 列说明 | NOT_RUN（本会话未调用 Notion MCP，待同步窗口补写） |

本批 NOT_RUN：Notion 02 分区索引补写（原因：本会话未调用 Notion MCP）。

## 2026-12-01 批次：Agent ↔ Ontology ↔ Skill/Tool 运行时闭环（LOCAL-20261201-AGENT-ONTOLOGY-LOOP）

背景：对齐 `OntologyToolClient` HMAC 签名头（`X-Tenant-Sig` + `X-User-Sig`）并在 `OntologyToolClient` / `PlatformToolExecutor` 新增 `ontology_preview_objects`、`ontology_action_dry_run`、`ontology_action_dispatch`；新增 `V7__register_ontology_runtime_tools.sql`（严禁注册审批通过/签发票据工具）；完善 `AgentOrchestratorService` `SKILL` 分派；创建并发布 `admin-user-offboarding-sop` 与 `admin-role-audit-sop`，绑定为 `User.user_offboarding` 与 `Role.role_compliance_audit` 并发布快照 `v1.4.0-agent-ontology-loop`；配置 `admin-ops-specialist`、更新 `enterprise-supervisor` 并新增 4 条路由评测用例。

| Notion 页面 | 目标 PageId / 待补内容 | 结果 |
| --- | --- | --- |
| [02 · 数据字典与表归属](https://app.notion.com/p/41ec164a7ba081ebb830f120b2292ea5) | `41ec164a7ba081ebb830f120b2292ea5`：待补 `V7__register_ontology_runtime_tools.sql`（3 个本体运行时工具）说明 | NOT_RUN（本会话未调用 Notion MCP，待同步窗口补写） |
| [02 · 架构与决策](https://app.notion.com/p/41ec164a7ba081b68f0af0e5d9c5a798) | `41ec164a7ba081b68f0af0e5d9c5a798`：待补 `Agent ↔ Ontology ↔ Skill/Tool` 运行时闭环与防自提权护栏结论行 | NOT_RUN（本会话未调用 Notion MCP，待同步窗口补写） |

本批 NOT_RUN：Notion 02 分区索引补写（原因：本会话未调用 Notion MCP）。

## 2026-12-01 批次：平台可观测指标入仓（03_平台可观测域）与只读观测本体（LOCAL-20261201-AGENT-OBS-DW）

背景：注册 `agent-mysql` / `gateway-mysql` 数据源并启动 `cdc_ai_agent_run`、`cdc_ai_agent_step`、`cdc_ai_route_eval_run`、`cdc_ai_call_audit` 4 个 CDC 任务（严格 `excludeColumns` 排除所有对话正文、Prompt 与入出参载荷，禁同步 `ai_mcp_server`/`ai_model_config`/`ai_agent`/`ai_skill`）；创建 `ads_obs_agent_run`、`ads_obs_agent_step_audit`、`ads_obs_route_eval`、`ads_obs_gateway_audit` 4 张 ADS 表并归入 `03_平台可观测域` 数据集及完整状态枚举字典；挂载只读观测本体 `AgentRunMetric` 与 `AgentStepAudit`（`rowScopeField="tenant_id"`，零写 Action）并发布快照 `v1.5.0-obs-readonly`；同步补充 `.agent/rules/data-warehouse-standards.md`。

| Notion 页面 | 目标 PageId / 待补内容 | 结果 |
| --- | --- | --- |
| [02 · 数据字典与表归属](https://app.notion.com/p/41ec164a7ba081ebb830f120b2292ea5) | `41ec164a7ba081ebb830f120b2292ea5`：待补 `03_平台可观测域` 4 张 `ads_obs_*` 表及列排除规范说明 | NOT_RUN（本会话未调用 Notion MCP，待同步窗口补写） |
本批 NOT_RUN：Notion 02 分区索引补写（原因：本会话未调用 Notion MCP）。

## 2026-12-02 批次：扩展 Ontology Action 元数据并升级 Supervisor 主控 Prompt（LOCAL-20261202-ONT-ACTION-SUPERVISOR）

背景：`ontology-service` 新增 `V2__20261202_ont_action_disambiguation_metadata.sql` 为 `ont_action` 补充 `risk_level`、`requires_confirmation`、`confusable_with`、`required_slots` 并初始化高危写操作与停用账号/离职回收易混对，同步更新 `OntAction`、`OntologyDtos.ActionReq`、`OntologyHubDtos.ActionSummary`、`OntBindingMapper.xml`、`OntBindingService`、`OntSemanticEngineService` 及 `DICTIONARY.md`；`ai-agent-service` 新增 `V8__20261202_upgrade_supervisor_prompt.sql` 升级 `enterprise-supervisor` 4 步流水线 Prompt。

| Notion 页面 | 目标 PageId / 待补内容 | 结果 |
| --- | --- | --- |
| [02 · 数据字典与表归属](https://app.notion.com/p/41ec164a7ba081ebb830f120b2292ea5) | `41ec164a7ba081ebb830f120b2292ea5`：待补 `ont_action` 新增 `risk_level` / `requires_confirmation` / `confusable_with` / `required_slots` 4 列说明 | NOT_RUN（本会话未调用 Notion MCP，待同步窗口补写） |

本批 NOT_RUN：Notion 02 分区索引补写（原因：本会话未调用 Notion MCP）。

## 2026-12-04 批次：数仓元数据域 Ontology 全链路建模（ADV-181）

背景：参照 admin 域 ADS -> 数据集 -> Ontology 三层链路，完成 dw-mysql 数据源、cdc_dw_* 6 个 CDC 任务（exclude_columns 剔除连接配置/令牌/刷新SQL/错误详情）、5 张 ads_ont_dw_* Doris ADS 表、05_数仓元数据域 5 个数据集（ds:2026120400000002101~2105）、Ontology 5 类（DwDatasource/DwDataset/DwSyncTask/DwMaterializedTable/DwPublishedApi）+ 45 属性 + 3 关系 + 5 数据绑定 + 6 Action（READ 免审批 / 写类 require_approval=1）、ai-agent-service V14 6 个 dw_* 工具与 PlatformToolExecutor data-warehouse 路由，并发布快照 v1.6.0-dw-metadata（57 项 drift-check 全部 SYNCED）。

| Notion 页面 | 目标 PageId / 待补内容 | 结果 |
| --- | --- | --- |
| [02 · 数据字典与表归属](https://app.notion.com/p/41ec164a7ba081ebb830f120b2292ea5) | 41ec164a7ba081ebb830f120b2292ea5：待补 05_数仓元数据域 5 张 ads_ont_dw_* 表与 V14 工具说明 | NOT_RUN（本会话未调用 Notion MCP，待同步窗口补写） |

本批 NOT_RUN：Notion 02 分区索引补写（原因：本会话未调用 Notion MCP）。

## 2026-12-04 批次：全量数据集 AI 智能元数据与本体分组/条件搜索打通（ADV-182）

背景：data-warehouse V5__20261204_backfill_all_dataset_ai_intelligence.sql 补全全部 22 个活跃数据集的 dw_dataset_digest / dw_dataset_field_meta / dw_dataset_recommend；打通 InternalOntologyController（/dataset-intelligence + preview-objects 支持 filterSpecs/groups/metrics/orders）↔ ontology-service（semantic-context 暴露 datasetIntelligence、previewObjects 透传分组与条件过滤）↔ ai-agent-service（V15 注册 dw_ai_query/dw_ai_recommend/dw_ai_digest/dw_ai_schema 并更新 ontology_preview_objects）；重建并部署 data-warehouse、ontology-service、ai-agent-service 容器，在线实测通过。

| Notion 页面 | 目标 PageId / 待补内容 | 结果 |
| --- | --- | --- |
| [02 · 数据字典与表归属](https://app.notion.com/p/41ec164a7ba081ebb830f120b2292ea5) | 41ec164a7ba081ebb830f120b2292ea5：待补全量 22 数据集 AI 智能元数据与 V15 统一查询工具说明 | NOT_RUN（本会话未调用 Notion MCP，待同步窗口补写） |

本批 NOT_RUN：Notion 02 分区索引补写（原因：本会话未调用 Notion MCP）。

## 2026-12-04 批次：Ontology DwDataset 6 个数据集动作补齐与部署（ADV-183）

背景：PlatformToolExecutor 补齐 GET 请求支持；ai-agent-service V16 注册 dw_ai_datasets / dw_ai_dataset_fields；ontology-service V4 为 DwDataset 绑定 6 个动作（dw_dataset_list / dw_dataset_fields / dw_dataset_digest / dw_dataset_schema / dw_dataset_recommend / dw_dataset_query）；drift-check 63 项全 SYNCED，在线实测 dispatch 获取数据集清单、推荐维度与分组聚合真实数据通过，发布快照 v1.7.0-dw-dataset-actions。

| Notion 页面 | 目标 PageId / 待补内容 | 结果 |
| --- | --- | --- |
| [02 · 数据字典与表归属](https://app.notion.com/p/41ec164a7ba081ebb830f120b2292ea5) | 41ec164a7ba081ebb830f120b2292ea5：待补 DwDataset 6 个动作与 V16 工具说明 | NOT_RUN（本会话未调用 Notion MCP，待同步窗口补写） |

本批 NOT_RUN：Notion 02 分区索引补写（原因：本会话未调用 Notion MCP）。

## 2026-12-04 批次：绑定数仓领域 Agent 与技能（ADV-184）

背景：ai-agent-service V17__20261204_bind_dw_agent_and_skills.sql 创建数仓领域已发布技能 dw-dataset-analytics-sop（8 工具）与 dw-ops-governance-sop（11 工具），创建专家智能体 dw-data-specialist（绑定 2 技能 + 17 工具），并更新 enterprise-supervisor 委派路由，打通「主控编排 -> 数仓专家 -> 技能 SOP -> 数据集/本体工具」完整链路。

| Notion 页面 | 目标 PageId / 待补内容 | 结果 |
| --- | --- | --- |
| [02 · 数据字典与表归属](https://app.notion.com/p/41ec164a7ba081ebb830f120b2292ea5) | 41ec164a7ba081ebb830f120b2292ea5：待补 dw-data-specialist 与 dw-dataset-analytics-sop / dw-ops-governance-sop 绑定说明 | NOT_RUN（本会话未调用 Notion MCP，待同步窗口补写） |

本批 NOT_RUN：Notion 02 分区索引补写（原因：本会话未调用 Notion MCP）。

## 2026-12-04 批次：全量 Agent/Skill 工具收口统一走本体鉴权（ADV-185）

背景：ontology-service V5 补齐 User.query_user_access_summary；AgentOrchestratorService 允许子智能体通过 ontology_action_dispatch 执行已鉴权本体动作；ai-agent-service V18 将 dw-data-specialist / admin-ops-specialist / kb-qa-specialist 及对应 Skill 收口为仅绑定 5 个 ontology_* 运行时工具，强制全链路经本体鉴权、行级隔离、脱敏与审批；重建部署 ai-agent-service 并实测 drift-check 64 项全 SYNCED，发布快照 v1.8.0-ontology-only-governance。

| Notion 页面 | 目标 PageId / 待补内容 | 结果 |
| --- | --- | --- |
| [02 · 数据字典与表归属](https://app.notion.com/p/41ec164a7ba081ebb830f120b2292ea5) | 41ec164a7ba081ebb830f120b2292ea5：待补 V18 Ontology-Only 收口与 User.query_user_access_summary 说明 | NOT_RUN（本会话未调用 Notion MCP，待同步窗口补写） |

本批 NOT_RUN：Notion 02 分区索引补写（原因：本会话未调用 Notion MCP）。

## 2026-12-04 批次：彻底解耦 Ontology 与 Agent 调度（ADV-186）

背景：ontology-service V6 为 ont_action 新增 target_service / http_method / endpoint_path 并回填全部 40 个 TOOL 动作，OntologyDownstreamClient / OntSemanticEngineService / OntGovernanceService 直连下游微服务执行与漂移校验，消除 Agent -> Ontology -> Agent 循环依赖；ai-agent-service V19 停用 ai_tool_registry 冗余直连业务工具，仅保留 ontology_*（及 monitor_alert_query）；实测 drift-check 64 项全 SYNCED，发布快照 v1.9.0-decoupled-direct。

| Notion 页面 | 目标 PageId / 待补内容 | 结果 |
| --- | --- | --- |
| [02 · 数据字典与表归属](https://app.notion.com/p/41ec164a7ba081ebb830f120b2292ea5) | 41ec164a7ba081ebb830f120b2292ea5：待补 ont_action 新增 target_service/http_method/endpoint_path 3 列及 V19 停用冗余工具说明 | NOT_RUN（本会话未调用 Notion MCP，待同步窗口补写） |

本批 NOT_RUN：Notion 02 分区索引补写（原因：本会话未调用 Notion MCP）。

## 2026-12-04 批次：物理移除等保安全审计语义数据集与专用查询（ADV-190）

背景：按 Bean 明确指令「不用备份，直接清理」，物理移除 data_warehouse 目录中「等保安全审计日志 (dwd_admin_audit_log)」数据集 `2026120300000001001`、其字段与 AI 元数据、专属空分组 `2026120300000001000` 及刷新登记 `2026120300000001010`；新增幂等 Flyway `V6__20261204_remove_audit_log_dataset.sql`。删除 data-warehouse 专用 AuditLogDatasetController / Service / VO / 测试与 admin-log「安全审计日志」页面、路由、前端 API 包装；操作/异常/访问审计日志能力保留。Doris `datahub.dwd_admin_audit_log`、`user_operation_log`、SeaTunnel CDC 与 DWD 清洗 SQL 保留。运行库计数：目标数据集/字段/摘要/推荐/字段元数据/关联/发布 API/刷新登记均为 0，活跃数据集 21 条；data_bi 图表与过滤、kb_service 本体绑定、monitor_db 监控规则引用均为 0。

| Notion 页面 | 目标 PageId / 待补内容 | 结果 |
| --- | --- | --- |
| [02 · 架构与决策](https://app.notion.com/p/41ec164a7ba081b68f0af0e5d9c5a798) | `41ec164a7ba081b68f0af0e5d9c5a798`：数据字典索引行更新为 dict-v1.2.3-20261204，注明 ADV-190 移除语义数据集与刷新登记、保留 Doris DWD/CDC/清洗链路 | 成功（2026-12-04 18:18 +08:00 回读命中） |

说明：`flyway_schema_history_data_warehouse` 已于 2026-12-04 20:13 由 Flyway 应用至 v6（`20261204 remove audit log dataset`，执行 62ms，validate 6 个迁移通过）；同一脚本重放两次均 `0 rows affected`，应用后活跃数据集 21、目标审计数据集 0。`db-er.drawio` 无该语义数据集节点，保持不变。

## 2026-12-06 批次：Agent 工作台可用性与配置治理（Story ADV-241 / 子任务 ADV-242、ADV-243、ADV-244）

背景：ADV-242 补齐数据集能力认知与登录统计闭环（语义角色 + 能力优先匹配 + 成功口径）；ADV-243 实测 admin-gateway Nacos 热刷新（移除白名单 200→401、恢复 401→200，约 0.5 秒）；ADV-244 落地内容型配置版本化（`ai_agent.ai_content_version` / `ai_content_change_log`、`/api/agent/contents/**`、权限码 `agent:content:manage`）。

| Notion 页面 | 目标 PageId / 待补内容 | 结果 |
| --- | --- | --- |
| [02 · 架构与决策](https://app.notion.com/p/41ec164a7ba081b68f0af0e5d9c5a798) | `41ec164a7ba081b68f0af0e5d9c5a798`：追加 ADV-244 内容版本化索引行（表、接口、权限码、B12/B9 文档指向） | 成功（2026-12-06 10:45 +08:00，主控代登记，02 分区写者为 solution_architect / data_engineer） |

说明：本轮 02 分区仅做索引行级别最小追加，未改写正文；数据字典正文已在仓库 `docs/architecture/data/DICTIONARY.md` 同步 `ai_content_version` / `ai_content_change_log` 字段与约束，ER 图 `docs/diagrams/db-er.drawio` 已补两表及关系并通过 XML 解析校验。
