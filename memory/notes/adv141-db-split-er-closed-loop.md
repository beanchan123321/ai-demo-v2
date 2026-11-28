# ADV-141 数据库拆库与四步闭环（2026-11-28）

## 现状

微服务拆库落地：monitor_db 7 表、kb_service 12 表、ai_gateway 4 表独立库（docker ai-v2-mysql），sys_user 清理至 17 表核心域；专用账号 ai_kb_user / ai_gw_user / ai_user_monitor 已授权（密码在 ops/.env）。首版全库 ER 图 docs/diagrams/db-er.drawio 定稿（46 表 / 38 条逻辑外键，Graphviz 16.1.2 + sqlerd + autolayout 标准链，LR / ranksep 0.6 / nodesep 0.8 最优，score 30）。四步硬闭环（DDL→字典→ER→Notion）写入 .agent/rules/db-schema-sync.md、3 个 Agent TOML、AGENTS.md 红线、SPEC-DATA-DICTIONARY 1.1.0（-02 并入）、SPEC-TASK-MANAGEMENT 1.6.0（-10 并入长任务列清单登记 Jira）。

## 根因

1. sys_user 39 表是历史误并（monitor/kb/gateway 全部挤在平台库），配置层同步漂移（docker-compose / application.yaml 还指 sys_user）。
2. init 脚本与运行库双向漂移：ADV-118 清理 monitor_rule 后 init/01 残留死块；同名表（sys_scheduler_job_slot 三库同建）导致 sqlerd 合并解析时按文件内 schema.table 限定名区分，否则后定义覆盖先定义。
3. 全库无物理外键，逻辑外键清单必须人工维护并显式画入 ER 图；字典「引用关系」与 ER 图连线必须同源同步。

## 结论（复用要点）

1. **四步硬闭环**：改库必走 DDL+COMMENT 落盘 → docs/architecture/data/DICTIONARY.md → docs/diagrams/db-er.drawio（含逻辑外键）→ Notion 索引（无权限显式 NOT_RUN）；规则入口 .agent/rules/db-schema-sync.md。
2. **ER 图重生成链**：逐文件按库名 qualify（CREATE TABLE 改 schema.table）→ sqlerd.py --group → 合并 + LOGICAL_FKS 注入 → autolayout.py --tune（含 graphviz dot PATH）→ validate.py --score。分组用 `域/库名` 两级路径；同名表 id 用库名前缀。
3. **Graphviz Windows 安装**：winget/choco 缺失时走 gitlab.com/api/v4/projects/4207231/packages 官方包；Inno Setup /VERYSILENT 会因 UAC 挂起，Bean 手动安装可行；装后 `C:\Program Files\Graphviz\bin` 加入会话 PATH。
4. **长任务防丢失**：开工即列任务清单登记 Jira 评论（如 ADV-141 评论 10064），上下文压缩/交接以 Jira 清单为准续作并同步勾选；SPEC-TASK-MANAGEMENT-10 已固化此义务。
5. **治理哈希轮换**：受保护资产变更后按 governance-hash-rotation-runbook.md 同步 ADV-12-approved.json（8 资产本轮）+ catalog.json approval.sha256；规则文本 catalog 与正文必须逐字一致，658 规则计数不新增条目（并入现有条款）。

## 复用条件

任何数据库结构变更任务按四步闭环执行；ER 图再生成用同一脚本链（.tmp/adv141/merge_er.py 为本批临时实现，正式工具链入口 sqlerd.py / autolayout.py）；Jira 长任务清单登记适用于所有跨会话任务。
