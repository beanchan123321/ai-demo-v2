> **[DEPRECATED 2026-11-27]**：已彻底清除 ONES，项目已改回 Jira（`ADV`，`https://beanchan123321.atlassian.net`）做项目管理/需求管理，Notion（`ai-demo-v2`，`41ec164a-7ba0-81eb-b830-f120b2292ea5`）做文档管理。

# ONES 迁移（Jira/Notion → ONES，2026-11-22 Bean 指令）

- topic: ones-migration-20261122
- conclusion: Jira/Notion 掉线弃用，项目追踪与 Wiki 迁移 ONES；类型口径大型工作+任务，13 执行单元各建一个大型工作作父单（单元归口），后续大型工作一律挂对应单元大型工作之下（不使用模块）；仓库与 memory 口径已同步改写
- source: Bean 会话明确指令（ADV-14，2026-11-22）
- last_verified: 2026-11-22
- class: 工具运维

## 现状

Jira（Atlassian）与 Notion MCP 频繁掉线（此前已有 401 中断、OAuth 回调超时、Transport send error 多轮处置记录），Bean 指令项目管理与 Wiki 整体迁移 ONES，不再维护 Jira/Notion 双中心。

## 根因

- Jira/Notion MCP 长期不稳定，掉线导致批量回补成本高（见 jira-backfill-and-git-commit-syntax、notion-mcp-oauth-and-transport-recovery）。
- ONES 单平台同时覆盖项目管理（工单/迭代/模块）与 Wiki，功能上正好替换 Jira+Notion 两个工具。

## 结论

### Bean 原话（2026-11-22）

1. 「jira和notion经常掉线，使用ones去管理吧，项目管理和wiki刚好可以替换」
2. 「大型任务、任务我在ones创建了」
3. 「应该是大型工作，我说错了」
4. 「可以把jira的大型工作放到模块里边」
5. 「每个模块的负责人就刚好是对应的agent」

### ONES 落地事实

- 项目：ai-demo-v2，标识 ADV，projectID=JVjXfvOqG2jpNYn4，URL https://ones.cn/project/#/team/ZsznQusn/project/JVjXfvOqG2jpNYn4
- Wiki 空间：ai-demo-v2，spaceID=WpG1JNn6，首页 S9eYDFAn，URL https://ones.cn/wiki/#/team/ZsznQusn/space/WpG1JNn6；首页含 01~07 分区导航与「仓库唯一事实源」约定
- 工作项类型口径：大型工作 id=JDpRTSpJ（单元归口父单）；任务 id=FHBxTbRR（可挂父工作项 field014）；内置需求 WQ4M52L8、缺陷 AAHyEVgz、子任务 3orE8juZ；描述 field002；父工作项 field014
- 13 个执行单元大型工作（父单，受托人 Bean/3st1jtGm，状态未开始）：main_orchestrator=ADV-1(3st1jtGm2QXeXAbv)、product_manager=ADV-2(3st1jtGm75marVJ4)、solution_architect=ADV-3(3st1jtGmJtDkbtPM)、ui_ux_designer=ADV-4(3st1jtGmTbUCeNZf)、java_developer=ADV-5(3st1jtGmSFjMthpE)、vue_developer=ADV-6(3st1jtGm72Nzseig)、code_reviewer=ADV-7(3st1jtGmrNqajsdZ)、ai_test_engineer=ADV-8(3st1jtGmSzSnSJSQ)、security_engineer=ADV-9(3st1jtGmGFbBG33Z)、devops_engineer=ADV-10(3st1jtGmSpDHEvkx)、tech_writer=ADV-11(3st1jtGmC1aCtccX)、acceptance=ADV-12(3st1jtGmLyCTnzKi)、data_engineer=ADV-13(3st1jtGmABFiWEZ2)
- 迁移任务：ADV-14(3st1jtGmBx3FpGVM)，类型任务，父单=ADV-1（main_orchestrator 大型工作），已流转「进行中」；ONES 新编号 ADV-1~14 与 Jira 历史 ADV 编号（ADV-1~127 等）无对应关系
- 仓库口径改写范围（并行单元执行，ADV-14）：AGENTS.md、agents/CONTRACT.md（3.3.0）、references/task-contract.md、agents/registry.json、agents/tools/registry.json、agents/tools/MANUAL.md、13 份 .codex/agents/*.toml、docs/standards/orchestration/task-management.md（1.3.0）、docs/workflows/documentation-sync.md/.json；批准记录哈希由主控统一轮换
- 2026-11-22 修订：Bean 指令「不要用模块，用大型任务」——取消挂模块方案，单元工单统一挂对应单元大型工作；Notion 项目文档中心与分区已迁移 ONES Wiki（spaceID=WpG1JNn6）

### 经验教训

1. ONES MCP create_new_issue 返回结构不稳定：批量建单返回缺 uuid/key 时，用 ONESQL 回查（SELECT uuid, field001, field903 ... WHERE field006='projectID'）补全映射，不重复建单。
2. ONESQL 强制分页 LIMIT 1000, 50；游标分页用 v$cursor > end_cursor；单表 issue 无 JOIN，引用字段比较只接受 ID 字符串，名称只能 select field_uuid.name。
3. create_new_issue 建成功但返回空 projectID/issueTypeName 字段不代表失败，以回查为准；displayID/humanReadableKey 是可靠返回。
4. get_issue_type_hierarchy_configs 证明「大型工作」类型支持父子工作项层级（field014/field114），无需复用史诗类型。
5. 10 并发槽限制下的委派策略：主控只保留批准哈希轮换与 ONES 操作，文档改写按写域委派给 tech_writer（文档类）单元，避免主控单点串行改大量文件。
6. 状态流转必须走 get_issue_executable_workflows 拿 workflow id（如「未开始→进行中」id=AvhHsbD1），再 execute_issue_workflow；不同类型/状态可流转目标不同。
7. 批量中文替换严禁用 PowerShell 读 apply_patch 落盘的 UTF-8 脚本/patch（PowerShell 按 ANSI 解码造成系统性错字与 JSON 结构损坏，2026-11-22 Batch8 事故，主控回滚后 Python 字节模式重做）；处理中文文件一律 Python 字节模式（encoding='utf-8'，wb 写回），基线恢复用 git show HEAD:<path> 读字节写回，不用 git checkout/restore。

## 复用条件

- 后续所有 ai-demo-v2 任务建单走 ONES（ONES-first）：主控按单元建大型工作归口，执行单元任務挂父单并流转；建单口径与字段见本笔记「ONES 落地事实」。
- Jira/Notion 相关记忆（jira-first-workflow、notion-sync 系列）作为历史处置经验保留，不再作为当前流程依据；执行前以本笔记与 AGENTS.md ONES 节为准。
- Notion 中心页仅作历史归档，后续文档维护一律在 ONES Wiki；仓库正文唯一事实源口径不变。


## 2026-11-22 追加：V1.0 迭代建立（ADV-15）

- 迭代 V1.0 已创建：sprintID=4fKEjVjw，2026-11-22~2027-02-28，owner BeanChan（Bean 指令「当前是 V1.0 版本」）
- ADV-1~14 共 14 条工单已全部挂入 V1.0 迭代（field011，update_issue 批量回读验证 14/14）
- 交付单 ADV-15=3st1jtGmEYwa1z9R（父单 ADV-1，任务类型，状态进行中）：V1.0 迭代建立+PRD 合并+数据仓/BI 技术文档服务化改写

## 2026-11-22 追加 2：Wiki 文档同步口径与截断陷阱（ADV-15 收尾）

- Wiki 同步件口径：仓库正文 → Wiki 单页（01 产品与需求 / 02 架构与决策分区），页头加「Wiki 同步件+仓库路径+commit」声明；旧页打「已并入」注记保留（MCP 无页面更新/删除接口，改注记需 create_page 时代重做或 UI 处理）
- exec 嵌套读取大文件必须用块读取（ReadAllText 单命令整体返回），max_output_tokens 不足会静默截断且遥测混乱——首次 PRD Wiki 同步只进了 1348 字符残页，块读取后 31212 字符全量成功；同步后必须量 content.length 并抽验首尾/关键词
- 本批落位：PRD V1.0 合并页 2tXb2HEC（01 分区）、data-warehouse 技术文档 5ff6cQpH、data-bi 技术文档 7f9fU25B（02 分区）；残页 4Ha2ByRM 待 UI 手动删除

## 2026-11-22 追加 3：Jira 历史工单 54 单全量迁移（ADV-17 收尾）

- 口径（Bean 指令）：「历史的jira任务也需要迁移到ones」「要原封不动迁移过去，要对应好所有大型任务」——标题/描述原文不改写，仅追加【迁移来源】块（Jira 编号/原类型/原状态/原创建时间）
- 实际落位：Jira ADV 54 工单 = 13 单元 Epic（ADV-74~86）并入既有单元大型工作 ADV-1~13（描述追加【归口来源】块）+ ADV-87「其他」→ ONES ADV-31（挂 main_orchestrator）+ ADV-124「基础服务编排搭建」→ ONES ADV-32（挂 devops_engineer）+ 39 任务（ADV-88~127）→ ONES ADV-33~71 直挂单元大型工作
- 状态映射：進行中→进行中（14）、完成→已完成（38）、已關閉→已完成（2，ONES 无已关闭终态，来源块保留原状态）
- 事故与修正：首建 13 个单元 Epic 镜像（ADV-18~30）与既有单元大型工作重复（Bean 指出），已改用 update_issue 改挂 field014（响应 parent.id 核对通过）、镜像改名前缀【已重复·待删除】（ONES MCP 无删除接口，需 UI 手动删）；教训：迁移前先核对目标容器是否已存在，避免二次归口
- 工具坑：update_issue 可改父单/标题/描述；workflow id 每次单取（list 里按 name 匹配目标态）；ONESQL 全量游标查询首次返回 0 行，改用按标题 ~ 检索
- 2026-11-23 补：13 个根单元大型工作（ADV-1~13）按 Bean 指令流转「进行中」（此前仅镜像/任务流转，根容器遗漏）；ONESQL 检索接口跨日返回 0 行，uuid 核实改走 get_issue_details 标题比对

## 2026-11-23 追加 4：需求基线录入 ONES（ADV-72 收尾）

- 需求基线 REQ-01~10（docs/product/DATA-PLATFORM-PRD-V1.0.md）已录入 ONES：ADV-81~90，类型「需求」（WQ4M52L8），归口父单 product_manager · 单元大型工作（ADV-2/3st1jtGm75marVJ4），全部挂 V1.0 迭代（field011，10/10 回读验证），状态「待规划」，负责人 Bean
- 录入任务 ADV-72=3st1jtGmU7mXEbi5（父单 ADV-2，任务类型）；工单描述含业务问题/目标用户/可观察结果/关键口径/ACC 锚点/状态 NEEDS_VERIFICATION，ACC 全文不抄录、以 PRD 为准
- 口径：需求录入 ≠ 实现单；ACC 验收执行后按五态结论回填 PRD 与工单（PRD §1.4 初始态全部 NEEDS_VERIFICATION）
- 实操确认：需求类型 field011 同样可用 update_issue 设置迭代；ONESQL WHERE 支持 field011.name 选择验证迭代归属

## 2026-11-23 追加 5：Wiki「产品与需求」分区收敛为两份 V1.0 文档

- Bean 指令：产品与需求分区 6 份文档未合并，应收敛为需求文档、产品文档各一份，版本均 1.0
- 落位：新建「需求文档 V1.0」（DR23erBj，管理端 REQ-01~14 + 数据仓 REQ-01~10/ACC/P-01~07）与「产品文档 V1.0」（43r6PPWW，管理端 US-01~18/AC54 + 数据仓 PROD-F-01~10/角色矩阵/角色旅程/追溯表），均挂 01 分区 TXvjgK9Z；create_page 回读量长度并抽验编号关键词通过
- 事实源映射：仓库 docs/agents/v1-admin-docs/drafts/requirements.md、product-scheme.md（管理端），docs/product/DATA-PLATFORM-PRD-V1.0.md（数据仓，§1→需求页、§2~§6→产品页）；编号体系零删改，验收锚点跨页互指
- 旧 6 页处置：PRD 重复残页 4Ha2ByRM、旧需求 TfH6PAEF、旧产品方案 DkmXFqVV、管理端需求 P5RoBWbU、管理端产品方案 37uCnEdc、残页来源 2tXb2HEC——MCP 无页面更新/删除接口，未打 DEPRECATED 注记（页面不能改），需 UI 手动删除或归档；删除前新两页为唯一当前口径
- 经验：create_page 页头 blockquote 元信息会被 ONES 压成普通段落（内容不丢、格式降级）；同分区两页各分两域时用「第一部分/第二部分」H1 组织，跨页引用写全标题便于 UI 检索
+## 2026-11-23 追加 6：分区收敛终版（单流式+拍板沿用）

- Bean 复核指令：不要「第一部分/第二部分」拼接结构，合成一份；所有东西沿用、不用待确认
- 终版落位：需求文档 V1.0（定版）=SgNZ3WNW、产品文档 V1.0（定版）=HK1Aeb8K，单流式结构（页头元信息+正文 H1 章节流），第一批两页（DR23erBj/43r6PPWW）与旧 6 页全部列入 UI 清理清单
- 拍板口径（全部沿用 v1 现状）：管理端角色组保留未启用、遗留冗余用户查询能力保留代码暂不下线；数据仓 P-01 凭据加密沿用 Cipher 系列、P-02 租户模型不启用（单租户）、P-03 沿用 SM4 全加密、P-04 不统一 AFTER 子句、P-05 沿用网关豁免白名单机制、P-06 渲染沿用 ViewPanel+Editor 口径（PanelCanvasRenderer 差异为已知遗留）、P-07 性能预算沿用 v1 实测基线（10MB 网关加密 12-14s、浏览器解密约 5s/MB），分享 token 轮换周期与模板 ZIP 结构加密同批沿用
- 结构经验：终版需求文档 11 章（文档说明/背景/目标与拍板/相关方/管理端 REQ/数据仓 REQ/追踪矩阵/NFR/模块范围/编写依据/版本记录）、产品文档 16 章（管理端 7 章+数据仓 5 章+文档关系/事实源/变更记录）；跨页锚点统一改写为「需求文档 §N」「产品文档 V1.0 §5」格式，正文零「待确认/待决项/第 X 部分」残留（拍板声明与历史版本记录中的引用性表述除外）
- 工具坑复现：create_page 大内容一次性成功（20535/31380 字符回读一致），页头 blockquote 仍被压成普通段落（终版改用普通段落元信息规避）
## 2026-11-23 追加 7：全微服务统一重生成（管理端架构模板）

- Bean 复核指令：合并产物仍不统一，参照「2026-11-21 管理端基础模块 需求文档/产品方案」架构，全面判断所有微服务重新生成
- 全面盘点：根 POM 7 模块（common、admin-api、admin-auth、admin-log、admin-gateway、data-warehouse、data-bi），35 个 @RestController 全量核对；原 PRD 未覆盖的 AiDataQueryController（AI 统一查询 12 大数据能力+元数据发现）、AiAnalysisController（图表推荐/洞察/异常检测，IDOR 已收口）、FavoriteController/FilterController（收藏/筛选）、ChartDataController（图表取数，双重身份比对+审计全覆盖）、MeetingBoardController（会议看板 setting/month/day/day-detail）已入需求基线
- 终版落位：需求文档 V1.0=G2kkp9dM（11 章：REQ-01～14 管理端沿用 + REQ-15～28 数据域重编号，旧 REQ-01～10→REQ-15～24、新增 REQ-25～28）、产品文档 V1.0=RS63KUw6（16 章：US-01～18 沿用 + US-29～32 新增 AC-29-1～AC-32-7；数据域 ACC 62 条编号沿用入 §7）
- 编号体系：REQ 全平台唯一；ACC-<REQ>-<序> 仅数据域（62 条在产品文档 §7）；AC-<US>-<序> 仅管理端；PROD-F-01～10 保留、追溯表 REQ 重编号；需求文档只放需求清单+追踪矩阵+追踪链（与管理端原文档层次一致），ACC 全文统一归产品文档 §7
- 页面清单（01 分区现 12 页）：终版 2 页（G2kkp9dM/RS63KUw6）+ 第一批 2 页（DR23erBj/43r6PPWW，拼接式弃用）+ 第二批 2 页（SgNZ3WNW/HK1Aeb8K，分域式弃用）+ 旧 6 页，全部待 UI 手动清理；终版两页为唯一当前口径
- 经验：跨文档重编号必须两位数 REQ-10 一并处理（replace 循环写 REQ-0X 会漏 REQ-10）；正文残留扫描按「待确认/待决项/第 X 部分/旧 REQ 号/旧文档名」五类做，历史版本记录与拍板声明中的引用性表述豁免

## 2026-11-23 追加 8：工单锚点修复与文档 V1.0.1（产品地图修正）

- Bean 指令「需要你处理」+「产品文档的地图没有更新」：ADV-81~90 两轮锚点更新后复检发现 <p> 三层嵌套（服务端每次提交多包一层），剥两层后提交（留一层抵消追加）回读 10/10 PASS（五项检查：新编号标题/编号说明块/验收锚点「产品文档 §7 REQ-XX」/追踪锚点 G2kkp9dM+RS63KUw6/嵌套≤2）
- ADV-72 归口任务同步更新：标题改「需求录入 ONES：数据平台需求基线建档（REQ-15～24）」，描述旧锚点（PRD REQ-01~10/PRD 节）全部改指需求文档 §5/§6 + 产品文档 §7/§12，回读 PASS
- 产品文档地图缺陷定位（RS63KUw6）：§9 功能地图下残留旧标题「### 2.2 功能地图（REQ-15~10 全覆盖）」+ 菜单口径/明细导语各重复一行 + 明细小节 9.1~9.10 与新 §9.1/§9.2 编号冲突 + §11/§13 仍引旧章节号 + §1 承接范围旧口径 + 版本记录表挤成一行；需求文档独立缺陷：§2 背景三条空子弹 + §9 模块范围表 data-warehouse/data-bi 两行挤一行 + §1 对象范围漏数据域
- V1.0.1 重建落位（01 分区 TXvjgK9Z）：需求文档 V1.0.1（终版）=3FMZaWGz、产品文档 V1.0.1（终版）=XkodhuiD；修正 9 处残留+3 处需求文档缺陷，版本行/互引/变更记录（v1.0.1 行）全部同步，REQ/US/AC/ACC 编号零变动；V1.0 两页（G2kkp9dM/RS63KUw6）与 V1.0.1 两张坏页（NinoZmBa/XSyHUBFT）进入 UI 清理清单，终版两页为唯一当前口径
- ONES Wiki 渲染规则（对照测试 4 组实证）：① create_page 提交的 GFM 表格必须含 |---| 分隔行，否则整表被当段落压平；② get_page_details 回读会省略表格分隔行，直接回读→重建会全部丢表；③ 相邻非空文本行会被合并为一段，必须以空行分隔（表格行间除外、代码围栏内不受影响）；④ 同名同父 create_page 新建第二页不覆盖，页面无更新/删除 MCP 接口的结论不变
