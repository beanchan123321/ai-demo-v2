# 技术架构文档同步强制规则（ADV-146）

## 现状

2026-11-28 Bean 反馈技术架构文档也缺。核实确认：Notion「02 · 架构与决策」分区模块技术开发文档只覆盖 admin 五件套（api/auth/log/gateway）+ common + data-warehouse + data-bi，kb-service / monitor-service / ai-gateway-service 三域零页；仓库 docs/architecture/ 亦无三域服务级架构交付。与需求/产品文档缺口（ADV-144）同根因。

## 根因

SPEC-SYSTEM-ARCHITECTURE-01 只要求仓库侧架构交付，SPEC-DOCUMENTATION-SYNC-01/02 有文档同步钩子但无针对「Notion 02 分区服务级技术开发文档」的强制触发点，solution_architect 交付时无人被要求建 Notion 服务文档，属于同一形态的「有要求、无闭环」系统性遗漏。

## 结论

已落地三件套（commit 8a7ed1e，verify_agents.py 1854 项全过 exit 0）：

1. `.agent/rules/architecture-tech-doc-sync.md`：model_decision 触发，四步闭环（核对 02 分区 → 补登记服务级技术开发文档 → 仓库 docs/architecture/<task>/ CURRENT+ADR 同步 → 无 Notion 权限记 NOT_RUN 进 docs/notes/notion-sync/sync.md）。
2. `AGENTS.md` 全局红线第 7 条：缺架构文档核对不得宣称架构交付完成。
3. `.codex/agents/solution-architect.toml` 执行步骤第 6 条 + 批准资产哈希轮换（旧值进 previous_sha256）。

写者边界：solution_architect 是 Notion 02 分区服务级技术开发文档与仓库 docs/architecture/<task>/ 的唯一写者；tech_writer 只维护 02 导航页链接与同步台账。

三域欠账登记为 ADV-147（High，solution_architect 承接），规则本身不代写文档正文。

## 收口记录（ADV-147，2026-11-29）

三域欠账已清：仓库建档 3 份 CURRENT.md + ADR-005（commit f07d131）；Notion 02 分区新建 3 个技术开发文档子页（kb 7C/33 端点/11 表、monitor 8C/30 端点/7 表、ai-gateway 2C/7 端点/3 表），模块表「待建」清零，ADR 索引补 ADR-005；需求/产品文档 v1.1 三域补登（ADV-145，REQ-29～31/US-33～43）。verify_agents 1858 项 PASS；Jira ADV-147/ADV-145 已关单；台账 docs/notes/notion-sync/sync.md + files.json 已登记（commit a715da6）。

Notion 子页建页实操坑：create_pages 的页对象用 properties.title 传标题（顶层 title 键会被 schema 拒绝）；update_content 的 old_str 需与 fetch 回读精确一致（Notion 渲染 `\\~`、`\\_` 转义与写入意图不同，不匹配时先 fetch 再写）；插入新章节时注意原有章节号冲突（产品文档补 §15 后原 §16 事实源与变更记录撞号，需一并重编号）。

## 复用条件

服务模块上线/下线、新模块立项、服务级架构变更（边界/接口契约/技术栈/部署形态）、架构图变更交付前必须走该四步闭环；与 requirements-product-sync（需求/产品层）、db-schema-sync（数据库层）构成三层文档同步闭环。
