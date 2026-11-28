# Notion 文档同步红线统一规则（ADV-148）

## 现状

2026-11-28 盘点确认：Notion 分区欠账呈系统性复发（02 缺第四条规则行、03 SC-005/006/007 仍标 DRAFT、05/06 缺索引行、08 缺决策行）。此前 ADV-144/146 已为需求/产品与架构两层立规则，但都只是分区级补丁，未覆盖全部 13 单元的每批交付。

## 根因

1. 三层既有规则（requirements-product-sync / architecture-tech-doc-sync / db-schema-sync）都是分区级补丁，缺全单元统一触发，未覆盖分区（如 03/05/06/08）的交付没人被触发同步。
2. agent 默认认为「文档=仓库」，Notion 无人在环；历史定位「只做导航」弱化了同步义务。
3. 上下文压缩会丢失分区级提醒，只有 model_decision 规则 + 全局红线 + TOML 义务三处同时存在才能稳定命中。

## 结论

已落地三件套：

1. `.agent/rules/notion-doc-sync.md`：model_decision 触发，全单元统一；分区×写者归属表（13 分区导航，唯一写者制）；执行口径沿用 notion-sync-guide.md 第 3 节四步；NOT_RUN 降级写 docs/notes/notion-sync/sync.md 严禁静默遗漏；分区写者不在场时主控仅可代登记索引行/状态修正，不代写正文。
2. `AGENTS.md` 全局红线第 8 条：所有单元每批交付完成前必须完成当批 Notion 分区三件套（files.json 条目、sync.md 批次记录、对应分区索引/结论行）。
3. 13 个 `.codex/agents/*.toml` 执行步骤第 6 条 Notion 同步红线注入：锚点「任务追踪：」行前插入，product-manager/solution-architect 后续条目顺延，与 ADV-144/146 编号链兼容；批准资产哈希轮换由主控统一执行。

Notion 五分区欠账（02/03/05/06/08）已由并行代理完成并回读确认；files.json/sync.md 台账同步登记。

## 复用条件

规则必须「全单元触发 + 台账留痕 + NOT_RUN 降级」三件套才生效，分区级补丁会被上下文压缩丢失。任何新分区、新产物类型或新写者归口变化，先改本规则分区×写者归属表再改 guide 划分表，保持两处口径一致；发现同类「规范有钩子但 agent 不执行」系统性遗漏时比照本批模式落规则。
