---
task: data-dictionary-governance
goal: 为 ai-demo-v2 建立数据字典治理规范：新功能与历史功能嵌入均强制登记表、字段、逻辑外键引用关系，并保证字典与 DDL 一致
date: 2026-11-21
requester: Bean 2026-11-21 原话：行程项目规范，无论是新开发功能，还是历史功能嵌入，都应该形成数据字典，包括不同表字段的引用关联系，对应agent要做好这方面的工作，因为好多字段之前都是有关联的，但数据表没有强约束
---

## 相关证据（本轮核实）

| 事实 | 证据路径 |
| --- | --- |
| 数据库域现有规范与 owner（solution_architect） | docs/standards/database/STANDARD.md、database-design.md、dba-operations.md（均 APPROVED 1.0.0） |
| 数据字典管辖归属 data_engineer（Bean 2026-11-21 指定） | docs/standards/data-warehouse/data-warehouse.md L11-L27、SPEC-DATA-WAREHOUSE-14；agents/registry.json L671-L711 |
| 字典登记位置要求 docs/architecture/data/ | SPEC-DATA-WAREHOUSE-14、docs/agents/plans/13-data-engineer.md L72 |
| 现存字典 docs/data/DATA-DICTIONARY.md（17 表、19 条逻辑外键、v1 全库无 FOREIGN KEY） | docs/data/DATA-DICTIONARY.md L1-L50 |
| docs/data/** 不在任何角色写域 | rg docs/data agents/registry.json 无结果（2026-11-21 执行） |
| monitor_rule.datasource_id / agent_id、sys_message.ref_type+ref_id、event_id 等弱引用未登记进引用关系表 | docs/data/DATA-DICTIONARY.md 引用关系清单与列定义对照 |
| 字典无版本、无校验命令、与 DDL 一致性无门禁 | docs/data/DATA-DICTIONARY.md 文尾注（仅手工再生成说明） |

## 本轮适用规则与状态

- SPEC-DATA-WAREHOUSE 1.0.0 APPROVED（owner data_engineer）：字典变更按规范变更流程评审。
- SPEC-DATABASE-DESIGN-01：DDL 与字典逐字段核对（已引用字典，缺字典侧强制细则）。
- 本轮不启动 Maven/服务/扫描；验证走 verify_agents.py。

## 未决点

1. Bean 批准候选 SPEC-DATA-DICTIONARY 后 DRAFT→REVIEW→APPROVED，由唯一正文写者 data_engineer 整合落盘并同步 catalog/index/总则细则清单。
2. docs/data/DATA-DICTIONARY.md 迁移至 docs/architecture/data/DICTIONARY.md 的时机与 notion 索引同步（tech_writer）。
3. 存量逻辑外键补强分级由 solution_architect 后续评估，不在本提案拍板。

## 本轮验证

- py -3 .agents/tools/verify_agents.py：2026-11-21 首次执行 PASS（1499 checks / 0 failed，沙箱外通道）；修订后复跑 PASS（1500 checks / 0 failed，应用自带 Python，报告 .artifacts/agent-system/design-validation.json）。

## 领域 owner 复核（REVIEW 前）

- 结论：APPROVE_WITH_EDITS（data_engineer，2026-11-21）。9 项修改已全部并入 proposal.md：再生成脚本 gen-dict-md.ps1 与 dict-rows.txt 导出流程随迁、docs/data 写权限由主控安排、任务级字典文件与单一事实源口径澄清、枚举权威划界（字典值域 vs DBA-OPS DDL 注释）、细则-07 触发机制待登记标注、细则-08 漂移缺陷登记至版本记录区并走 ADV Jira、数据分级标记补登、information_schema 比对环境前提与命令 ID、提案层章节编号修正。
- 证据局限：评审输出中段截断，四类内容以交叉佐证替代直接读取；REVIEW 整合材料须附 data-warehouse.md L11-L27 原文摘录与 sys_message 列定义。
