---
trigger: model_decision
description: 全部执行单元每批交付完成前必须按分区×写者归属完成 Notion 同步；Use for cross-unit Notion doc sync closure before declaring any batch delivery complete.
---

# Notion 文档同步红线（全单元统一，SSOT：本文件）

Notion 是项目导航与决策库；仓库是唯一事实源。**任何执行单元宣布本批交付完成前，必须完成当批 Notion 同步三件套**：①files.json 条目（docs/notes/notion-sync/files.json）、②sync.md 批次记录（docs/notes/notion-sync/sync.md）、③按分区×写者归属更新对应 Notion 分区索引/结论行。三件套缺任何一项不得宣称交付完成；严禁静默遗漏。

## 分区×写者归属（13 分区导航，唯一写者制）

| 分区 | pageId | 唯一写者 |
| --- | --- | --- |
| 01 · 产品与需求 | 41ec164a-7ba0-816a-b93f-e2d852865e99 | product_manager |
| 01 子页 · 需求文档 V1.0.1 | 425c164a-7ba0-8155-946d-fc8979407228 | product_manager |
| 01 子页 · 产品文档 V1.0.1 | 425c164a-7ba0-816d-8232-da6ae36976df | product_manager |
| 02 · 架构与决策 | 41ec164a-7ba0-81b6-8f0a-f0e5d9c5a798 | solution_architect |
| 02 承载 · 数据字典/ER/数据库规范索引行 | 41ec164a-7ba0-81b6-8f0a-f0e5d9c5a798 | data_engineer |
| 03 · 体验与设计 | 41ec164a-7ba0-81cb-a1e9-c595fec39951 | ui_ux_designer |
| 04 · 工程与质量 | 41ec164a-7ba0-81e4-896a-e3967f83d147 | java_developer / vue_developer / ai_test_engineer / code_reviewer（各管各的行） |
| 05 · 安全与合规 | 41ec164a-7ba0-81ff-8915-e4ad8231a6c7 | security_engineer |
| 06 · 运维与发布 | 41ec164a-7ba0-8177-bc64-fa28533ec54d | devops_engineer |
| 07 · Agent 体系 | 41ec164a-7ba0-8186-a669-c38fd349bf3e | main_orchestrator |
| 08 · 会议与决策 | 41ec164a-7ba0-8160-9add-e46d15b908d1 | tech_writer |

## 执行口径（notion-sync-guide.md 第 3 节为唯一流程口径）

1. 盘点本批 Notion 影响分区（guides/notion-sync-guide.md 第 2 节划分表）。
2. files.json 追加本批条目（repo 路径、目标分区、status、synced_at）。
3. 按「分区×写者归属」由唯一写者做 Notion 最小定点更新（update_content 精确 old_str，不整页重写）。
4. sync.md 追加本批记录；NOT_RUN 降级：无 Notion MCP 权限/通道失败时，在交付报告与 sync.md 记 NOT_RUN 待同步，严禁静默遗漏；恢复后按 files.json 待同步清单补传。

## 写者边界

- Notion 分区唯一写者制：非写者单元只核对上报缺口，不改写分区内容。
- 分区写者不在场（会话无对应单元或无 Notion 工具）时，主控可代登记**索引行/状态修正**级别的最小变更，并在 sync.md 注明代登记原因；不代写正文。
- 主控不做整页重写；如既有行格式无法插入，记 sync.md 待写者补，不硬改。

## 与既有规则的关系

- `.agent/rules/db-schema-sync.md`：数据库四步闭环中第 4 步（Notion 索引）按本文件分区×写者执行，写者归 data_engineer（02 分区承载）。
- `.agent/rules/requirements-product-sync.md`：01 分区写者归 product_manager，本文件不重复写其唯一写者细节。
- `.agent/rules/architecture-tech-doc-sync.md`：02 分区服务级技术开发文档写者归 solution_architect，本文件不重复写其细节。
- `docs/guides/notion-sync-guide.md`：同步流程四步口径 SSOT 在 guide 第 3 节，本文件管「谁写哪个分区」。

## 交付自检

- [ ] files.json 本批条目已追加（或 NOT_RUN 已留痕）
- [ ] sync.md 本批记录已追加（成功/NOT_RUN/失败原因）
- [ ] 对应 Notion 分区索引/结论行已更新（唯一写者或主控代登记已注明）
- [ ] 无 Notion 权限场景的 NOT_RUN 已写入 sync.md，严禁静默遗漏
