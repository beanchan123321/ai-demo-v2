---
id: SPEC-DATA-DICTIONARY
status: APPROVED
content_status: COMPLETE
version: 1.1.0
owner: data_engineer
---

# 数据字典登记规范

规划对象：Data Engineering；来源：PROP-20261121-DICT-GOV-01（Bean 2026-11-21 明确批准，批准记录见 docs/agents/approvals/ADV-12-approved.json，scope 含数据字典治理扩展）。本规范细化 SPEC-DATA-WAREHOUSE-14 的字典登记义务；冲突时与 data-warehouse 领域细则取更严者。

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
| SPEC-DATA-DICTIONARY-02 | MUST | 新功能或历史功能嵌入涉及表、字段、枚举、跨表引用变化时，字典先于实现更新并携带版本号；存量表缺失登记时在嵌入任务内补齐；数据库结构变更执行四步硬闭环（DDL与注释落盘ops/mysql/init/或ops/mysql/migration/、同步docs/architecture/data/DICTIONARY.md、同步docs/diagrams/db-er.drawio含逻辑外键连线、按docs/guides/notion-sync-guide.md更新Notion索引），缺任何一步不得宣称数据库变更完成 | PR diff 检查：DDL/实体变更必伴随字典 diff（无 CI 门禁时由评审者/复核者人工执行） |
| SPEC-DATA-DICTIONARY-03 | MUST | 每个跨表引用登记：子表.列→父表.列、基数（1:1/1:N/N:1）、NULL 与哨兵值语义（如 0=顶级、NULL=未分配）、校验方法与最近孤儿校验结果；v2 库层无 FOREIGN KEY 时必须登记对应校验 SQL 并留档执行结果 | 引用关系清单与校验 SQL 对照 |
| SPEC-DATA-DICTIONARY-04 | MUST | 字典与 DDL 一致性：对授权环境执行 information_schema 与字典比对（列数、类型、可空、默认、注释），不一致即 BLOCKED；迁移脚本合入前附字典 diff 与比对证据；比对依赖已授权 MySQL 访问与登记的命令 ID（工具不含 MySQL 客户端时接入前标 NOT_RUN 并登记命令 ID） | 比对命令输出存档 .artifacts/agent-system/<task>/ |
| SPEC-DATA-DICTIONARY-05 | MUST | 状态/类型等枚举列登记全部取值与含义；哨兵值（0/NULL/占位串）显式登记，不得只在代码注释中维护；字典枚举值域为登记权威，SPEC-DBA-OPERATIONS-01 管 DDL 注释侧要求，两处取值须一致 | 枚举清单与代码/DDL 对照 |
| SPEC-DATA-DICTIONARY-06 | MUST | 未登记的弱引用（跨域对象引用、ref_type+ref_id 组合等）纳入字典弱引用清单，逐条给出目标表、语义与治理方式；新增弱引用必须先登记 | 弱引用清单完整性检查 |
| SPEC-DATA-DICTIONARY-07 | MUST | 存量逻辑外键维护补强清单：按表体量与变更风险分级（可加物理外键 / 唯一索引兜底 / 应用层校验），每季度复核收敛进度；禁止长期只登记不治理；首轮复核以 solution_architect 完成补强分级评估为前置，周期触发由 main_orchestrator 登记固定任务/Workflow 后方可执行，登记前标注「触发机制待登记」 | 补强清单与复核记录（环境依赖见执行要求） |
| SPEC-DATA-DICTIONARY-08 | MUST | 字典变更按规范变更流程评审（版本号递增）；其他角色引用字典以登记版本为准；字典漂移导致的实现缺陷登记至字典版本记录区，缺陷单走 ADV Jira / Notion 既有流程，不另建缺陷通道 | 版本记录区与评审记录；Jira / Notion 缺陷单引用 |

## 5. 实施步骤与推荐做法

1. 字典由 scripts/gen-dict-md.ps1 从 information_schema 导出（.artifacts/mysql-export/dict-rows.txt）再生成；治理段（版本、弱引用、数据分级）为脚本统一产出，重生成不得删除。
2. 生成并登记 information_schema 比对脚本路径与命令 ID，接入环境后执行首轮比对并存档。
3. ops/mysql/init/ 与字典相互引用；DDL 变更评审加入「字典 diff 已附」检查项。
4. tech_writer 同步 Notion 索引与文档导航。

## 6. 禁止事项、失败及例外

禁止绕过字典直接改模型；禁止在他处维护第二份字段说明；禁止把文件存在当已校验；禁止未登记弱引用进入实现。例外记录规则 ID、理由、风险、补偿、期限与用户批准来源。

## 7. 实施示例与反例

正常：新增 sys_xxx 表的变更同时含 DDL、字典 diff、枚举取值、引用关系与 information_schema 比对证据；历史功能嵌入发现 monitor_rule.datasource_id 未登记，先补弱引用清单再动实现。

反例：只加列不改字典；把 ref_id 语义写死在 Java 注释里；字典与库结构漂移后继续发版；跨域引用凭记忆书写。

## 8. 验证、工具和交付验收

适用工具：repository、agent-system。命令 ID：system-verify。可判定验收：字典位置/结构、触发条款、引用关系登记、一致性比对、弱引用与补强清单逐条有证据；未执行步骤标 NOT_RUN 并说明环境依赖。证据目录：.artifacts/agent-system/<task>/data-dictionary/。

## 9. 版本、评审及维护

1.1.0 · 2026-11-28 · APPROVED · Bean 明确指令「数据库变更四步硬闭环」（ADV-141，原话见 .agent/rules/db-schema-sync.md 与交付记录）；1.0.0 · 2026-11-21 · APPROVED · Bean 批准 PROP-20261121-DICT-GOV-01（原话「APPROVED，也同步提交git，记得有需要的话更新文档」）；批准记录与资产 SHA256 见 docs/agents/approvals/ADV-12-APPROVAL-20261121-DICT.json。关联：SPEC-DATA-WAREHOUSE-14（登记位置与版本引用）、SPEC-DATABASE-DESIGN-01（DDL 与字典逐字段核对）、SPEC-DBA-OPERATIONS-01（枚举取值）、SPEC-DATA-SECURITY-01（数据分级）、SPEC-PROJECT-SECURITY-09（数据分类分级）。
