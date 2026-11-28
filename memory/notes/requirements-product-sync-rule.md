# 需求与产品文档同步强制规则（ADV-144）

## 现状

2026-11-28 Bean 反馈 kb-service / monitor-service / ai-gateway-service 上线后，Notion「需求文档 V1.0.1」与「产品文档 V1.0.1」仍只覆盖 7 模块（admin 五件套 + data-warehouse + data-bi），三域零登记。既有 SPEC-DOCUMENTATION-SYNC-01/02 与 SPEC-PRODUCT-REQUIREMENTS-08 有钩子要求，但缺强制触发点，agent 交付后不回头更新。

## 根因

文档同步义务散落在规范正文与执行手册中，既没有 model_decision 自动触发规则，也没有列入全局红线与 PM 执行步骤，属于「有要求、无闭环」的系统性遗漏——与数据库四步闭环治理前的问题形态一致。

## 结论

已落地三件套（commit 0de3906，verify_agents.py 1853 项全过 exit 0）：

1. `.agent/rules/requirements-product-sync.md`：model_decision 触发，四步闭环（核对→补登记→product_manager 唯一写者/他人只核对→无 Notion 权限记 NOT_RUN 进 docs/notes/notion-sync/sync.md）。
2. `AGENTS.md` 全局红线第 6 条：缺核对不得宣称功能交付完成。
3. `.codex/agents/product-manager.toml` 执行步骤第 7 条 + 批准资产哈希轮换。

三域欠账登记为 ADV-145（High，product_manager 承接），规则本身不代写文档正文。

## 复用条件

后续任何功能新增/删除、模块上线/下线、页面/接口/表结构交付或需求口径变更，交付前必须走该四步闭环；发现其他同类「规范有钩子但 agent 不执行」的系统性遗漏时，优先比照本批模式：触发规则文件 + AGENTS.md 红线 + 归口单元 TOML 义务 + 欠账立 Jira 单。
