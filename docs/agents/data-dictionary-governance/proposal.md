# PROP-20261121-DICT-GOV-01 数据字典治理规范提案

- proposal_id: PROP-20261121-DICT-GOV-01
- 来源任务: Bean 2026-11-21 用户指令（数据字典治理：新功能与历史功能嵌入均须登记表字段引用关系；对应 agent 做好这项工作）
- 提出角色: main_orchestrator（提案权不等于他域写权）
- 建议领域: data-warehouse（字典资产归属 data_engineer，Bean 2026-11-21 指定）
- 现行规范状态: SPEC-DATA-WAREHOUSE 1.0.0 APPROVED；SPEC-DATABASE-DESIGN 1.0.0 APPROVED；SPEC-DBA-OPERATIONS 1.0.0 APPROVED
- 状态: APPROVED（Bean 2026-11-21 批准「APPROVED，也同步提交git，记得有需要的话更新文档」；批准记录 ADV-12-APPROVAL-20261121-DICT，整合已完成）

## 1. 现行规则

| 规则 | 内容 | 出处 |
| --- | --- | --- |
| SPEC-DATA-WAREHOUSE-14 | 数据字典集中登记于 data_engineer 目录（docs/architecture/data/），表、字段、枚举、指标口径与血缘可追溯；其他角色引用字典以登记版本为准，字典变更按规范变更流程评审 | docs/standards/data-warehouse/data-warehouse.md |
| SPEC-DATABASE-DESIGN-01 | 表/字段沿用现有命名，声明主键、非空、默认、字符集/排序规则和注释；核验方法为 DDL 与字典逐字段核对 | docs/standards/database/database-design.md |
| SPEC-DBA-OPERATIONS-01 | 核心枚举列写全取值含义 | docs/standards/database/dba-operations.md |

## 2. 实际证据（问题所在）

1. 字典文件不在任何角色写域：现存唯一字典 docs/data/DATA-DICTIONARY.md 位于 docs/data/，rg docs/data agents/registry.json 无结果；违反 SPEC-DATA-WAREHOUSE-14 要求的 docs/architecture/data/ 登记位置，资产处于「有文件、无登记责任」状态。
2. 弱引用漏登记：列定义中 monitor_rule.datasource_id（自述引用数据源）、monitor_rule.agent_id、sys_message.ref_type+ref_id、sys_message.event_id 等跨对象引用未进入「引用关系（逻辑外键）」清单——正是 Bean 指出的「很多字段有关联但没约束也没登记」的实例。
3. 无触发与门禁：现有规范仅在 SPEC-DATABASE-DESIGN-01 核验方法里提到字典，没有「新增/修改表字段→先更新字典」的强制触发条款；新功能与历史功能嵌入都不会被流程强制补登记。
4. 无一致性校验：字典文尾注只写重新生成说明，脚本路径未登记、无版本号、无 information_schema 与字典的比对命令，DDL 与字典漂移无法被发现。
5. 无强约束治理策略：v1 全库无 FOREIGN KEY（字典 L4 自述），19 条逻辑外键只靠孤儿校验背书，没有补强分级与收敛计划。

## 3. 问题影响

字段关联只存在于个体记忆与局部说明中：新表接入、历史功能嵌入、跨服务查询都可能引用漂移字段；DDL 变更不携带字典 diff 时，SPEC-DATABASE-DESIGN-01 的核对没有可执行基准；数据分级（SPEC-PROJECT-SECURITY-09）与 API 设计输入（api-design L17 依赖数据字典）拿到的可能是过期字典。

## 4. 建议文本（完整候选规范：九章节 / 八条细则）

批准后由唯一正文写者 data_engineer 落盘为 docs/standards/data-warehouse/data-dictionary.md，同步 catalog.json、index.json、data-warehouse STANDARD.md 独立细则清单与批准记录。

---
id: SPEC-DATA-DICTIONARY
status: DRAFT
content_status: COMPLETE
version: 0.1.0
owner: data_engineer
---

# 数据字典登记规范

## 1. 目的和适用范围

数据字典单一事实源、登记内容、触发时机、引用关系与一致性校验。触发：新增或修改表、字段、索引语义、枚举、跨表引用；历史功能嵌入或存量表补登记。责任单元：data_engineer；协作：solution_architect、java_developer、security_engineer、tech_writer。

输入：DDL/迁移脚本、v1 导出字典、业务确认的取值含义、孤儿校验结果。

输出：docs/architecture/data/DICTIONARY.md 登记版本、一致性比对证据、弱引用补强清单。

## 2. 适用技术栈与事实源

MySQL 8.4.8 / MyBatis；v1 全库无 FOREIGN KEY，引用关系以「逻辑外键 + 孤儿校验」登记。根 pom.xml、AGENTS.md、docs/quality/DECISIONS.md 与本领域细则为事实源。

## 3. 设计原则

字典先行、单一事实源、登记即校验：模型变更先改字典再改实现；其他角色引用字段以登记版本为准；未登记的跨表引用不允许进入实现。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-DATA-DICTIONARY-01 | MUST | 字典单一事实源为 docs/architecture/data/DICTIONARY.md，含表清单、列定义（类型/可空/键/默认/注释）、引用关系、枚举值域、数据分级标记与版本号；禁止在其他目录另建字段说明副本；任务级 docs/architecture/data/<task>/DICTIONARY.md 是变更 diff/核对报告产物，评审后汇入单一事实源，不构成第二字典 | 文件位置与结构核对；副本扫描仅针对完整字段说明内容，不针对任务级 diff/报告产物 |
| SPEC-DATA-DICTIONARY-02 | MUST | 新功能或历史功能嵌入涉及表、字段、枚举、跨表引用变化时，字典先于实现更新并携带版本号；存量表缺失登记时在嵌入任务内补齐 | PR diff 检查：DDL/实体变更必伴随字典 diff（无 CI 门禁时由评审者/复核者人工执行） |
| SPEC-DATA-DICTIONARY-03 | MUST | 每个跨表引用登记：子表.列→父表.列、基数（1:1/1:N/N:1）、NULL 与哨兵值语义（如 0=顶级、NULL=未分配）、校验方法与最近孤儿校验结果；v2 库层无 FOREIGN KEY 时必须登记对应校验 SQL 并留档执行结果 | 引用关系清单与校验 SQL 对照 |
| SPEC-DATA-DICTIONARY-04 | MUST | 字典与 DDL 一致性：对授权环境执行 information_schema 与字典比对（列数、类型、可空、默认、注释），不一致即 BLOCKED；迁移脚本合入前附字典 diff 与比对证据；比对依赖已授权 MySQL 访问与登记的命令 ID（data_engineer 现有工具不含 MySQL 客户端，接入前标 NOT_RUN 并登记命令 ID） | 比对命令输出存档 .artifacts/agent-system/<task>/ |
| SPEC-DATA-DICTIONARY-05 | MUST | 状态/类型等枚举列登记全部取值与含义；哨兵值（0/NULL/占位串）显式登记，不得只在代码注释中维护；字典枚举值域为登记权威，SPEC-DBA-OPERATIONS-01 管 DDL 注释侧要求，两处取值须一致 | 枚举清单与代码/DDL 对照 |
| SPEC-DATA-DICTIONARY-06 | MUST | 未登记的弱引用（如跨域对象引用、ref_type+ref_id 组合）纳入字典弱引用清单，逐条给出目标表、语义与治理方式；新增弱引用必须先登记 | 弱引用清单完整性检查 |
| SPEC-DATA-DICTIONARY-07 | MUST | 存量逻辑外键维护补强清单：按表体量与变更风险分级（可加物理外键 / 唯一索引兜底 / 应用层校验），每季度复核收敛进度；禁止长期只登记不治理；首轮复核以 solution_architect 完成补强分级评估为前置，周期触发由 main_orchestrator 登记固定任务/Workflow 后方可执行，登记前标注「触发机制待登记」 | 补强清单与复核记录（环境依赖见执行要求） |
| SPEC-DATA-DICTIONARY-08 | MUST | 字典变更按规范变更流程评审（版本号递增）；其他角色引用字典以登记版本为准；字典漂移导致的实现缺陷登记至字典版本记录区，缺陷单走 ADV Jira 既有流程，不另建缺陷通道 | 版本记录区与评审记录；Jira 缺陷单引用 |

## 5. 实施步骤与推荐做法

1. 以现有 docs/data/DATA-DICTIONARY.md 为底稿迁移至 docs/architecture/data/DICTIONARY.md，补版本号与弱引用清单（monitor_rule.datasource_id、monitor_rule.agent_id、sys_message.ref_type+ref_id、sys_message.event_id），并按 SPEC-PROJECT-SECURITY-09 补登数据分级标记（现字典无分级标记）。
2. 同步迁移再生成链路：docs/data/gen-dict-md.ps1 迁移至 scripts/（scripts/ 已有先例），dict-rows.txt 导出说明（docker cp ai-mysql:/tmp/dict-rows.txt .artifacts/mysql-export/ 一节）随迁；字典尾注更新为新脚本路径与导出步骤；.artifacts/mysql-export/ 证据路径保留并在迁移记录中交代。只迁字典不迁脚本会违反细则-01 单一事实源。
3. docs/data/** 写操作（旧文件顶部迁移注记、脚本迁移）由 main_orchestrator 指定获授权写者执行；docs/data/** 不在 data_engineer 写域，不能默认派给。
4. 生成并登记 information_schema 比对脚本路径与命令 ID，接入环境后执行首轮比对并存档。
5. 在 ops/mysql/init/ 与字典间建立相互引用；DDL 变更 PR 模板加入「字典 diff 已附」检查项。
6. tech_writer 同步 notion 索引行（docs/guides/notion-sync-guide.md L23）。

## 6. 禁止事项、失败及例外

禁止绕过字典直接改模型（呼应 SPEC-DATA-WAREHOUSE 禁止事项）；禁止在他处维护第二份字段说明；禁止把文件存在当已校验；禁止未登记弱引用进入实现。例外记录规则 ID、理由、风险、补偿、期限与用户批准来源。

## 7. 实施示例与反例

正常：新增 sys_xxx 表的 PR 同时含 DDL、字典 diff、枚举取值、引用关系与 information_schema 比对证据；历史功能嵌入发现 monitor_rule.datasource_id 未登记，先补弱引用清单再动实现。

反例：只加列不改字典；把 ref_id 语义写死在 Java 注释里；字典与库结构漂移后继续发版；跨域引用凭记忆书写。

## 8. 验证、工具和交付验收

适用工具：repository、agent-system。命令 ID：system-verify。可判定验收：字典位置/结构、触发条款、引用关系登记、一致性比对、弱引用与补强清单逐条有证据；未执行步骤标 NOT_RUN 并说明环境依赖。证据目录：.artifacts/agent-system/<task>/data-dictionary/。

## 9. 版本、评审及维护

0.1.0 · 2026-11-21 · DRAFT · 由 PROP-20261121-DICT-GOV-01 提出，待 data_engineer 复核、REVIEW、Bean 批准后生效。关联：SPEC-DATA-WAREHOUSE-14（登记位置与版本引用）、SPEC-DATABASE-DESIGN-01（DDL 与字典逐字段核对）、SPEC-DBA-OPERATIONS-01（枚举取值）、SPEC-PROJECT-SECURITY-09（数据分级）。

## 10. 正反例（提案层）

- 正例：历史功能嵌入时发现 monitor_rule.agent_id 未登记，先补字典弱引用清单并给出治理方式，再合入实现。
- 反例：新表 DDL 直接合入，字典与引用关系「下次补」，导致 SPEC-DATABASE-DESIGN-01 核对无基准。

## 11. 检查命令与预期（提案层）

1. py -3 .agents/tools/verify_agents.py → exit 0（批准整合后）。
2. rg -n SPEC-DATA-DICTIONARY docs/standards/catalog.json docs/standards/index.json → 整合后各命中。
3. rg -n data-dictionary docs/standards/data-warehouse/STANDARD.md → 独立细则清单含 data-dictionary.md。
4. information_schema 比对（模板，环境接入后执行）：列数/类型/可空/默认/注释逐列 diff，期望零差异。

## 12. 迁移风险与回退（提案层）

| 项 | 影响 | 处置 |
| --- | --- | --- |
| docs/data/DATA-DICTIONARY.md 迁移 | notion-sync-guide L23 索引行与既有引用路径失效 | 旧文件保留已迁移注记；tech_writer 同步索引 |
| 新增细则数量 | data-warehouse 域规范数变化 | 整合者同步 catalog/index/STANDARD 细则清单与批准摘要 SHA256 |
| 存量弱引用补强 | 可能涉及 DDL（唯一索引/外键） | 仅登记与分级，不动 DDL；补强另行立项走 architecture 评审 |

回退：批准前 DRAFT 可整体废弃；批准后异常按 LIFECYCLE 建替代版本，不静默回滚。

## 13. 受影响角色与分工（提案层）

| 角色 | 职责 |
| --- | --- |
| data_engineer | 领域 owner + 唯一正文写者：复核候选、批准后落盘正文与 catalog/index/总则清单、迁移字典文件至 docs/architecture/data/ 并登记弱引用清单（不含 docs/data/** 写操作） |
| main_orchestrator（或指定获授权写者） | 执行 docs/data/** 写操作：旧字典迁移注记、gen-dict-md.ps1 与导出流程迁移 |
| solution_architect | database 域交叉引用核对（SPEC-DATABASE-DESIGN-01 核验方法指向新细则）；存量逻辑外键补强分级评估 |
| java_developer | 实现遵循字典登记版本；实体/SQL 变更携带字典 diff |
| security_engineer | 数据分级标记与字典登记的一致性抽查 |
| tech_writer | notion 索引与文档导航同步 |
| acceptance | 字典登记完整性独立验收 |

## 14. 待决点（提案层）

1. Bean 是否批准候选文本进入 REVIEW（一次明确批准即可，整合由 data_engineer 执行）。
2. docs/data/DATA-DICTIONARY.md 迁移时机（建议与批准整合同批完成，docs/data 写操作由主控安排获授权写者）。
3. 存量逻辑外键补强分级由 solution_architect 后续评估，不在本提案拍板；评估完成是细则-07 首轮季度复核的前置。

## 15. 评审记录

- 2026-11-21 领域 owner 复核（data_engineer）：APPROVE_WITH_EDITS。9 项修改已全部并入本提案：再生成脚本迁移（§5-2）、写权限修正（§5-3、§13）、任务级字典文件口径（细则-01）、枚举权威划界（细则-05）、细则-07 触发机制标注、细则-08 缺陷登记位置与 Jira 联动、数据分级补登（§5-1）、比对环境前提与命令 ID（细则-04）、编号修正（§4/§10–§14）。
- 复核证据局限：评审输出中段截断，四类内容（sys_menu 后列定义、五份规范全文、registry 头部）以交叉佐证替代直接读取；REVIEW 整合材料须附 data-warehouse.md L11-L27 原文摘录与 sys_message 列定义，一次补齐。
- 评审通道：单次授权批量只读调用（exit 0），含一次引号笔误的同范围修正重试，声明在案。
