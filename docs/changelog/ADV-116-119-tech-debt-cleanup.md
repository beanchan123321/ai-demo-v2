# 技术债务清理收口记录（ADV-116～119）

日期：2026-11-22 · 统筹：ADV-116（挂单元 Epic ADV-84）· 背景：Bean 指令「一些没用的表清理掉」及遗留技术债务清偿

## 1. 背景

本批清理两类 v1 迁移遗留债务：① admin-api 遗留未脱敏端点 POST /api/admin/user/vo（全仓无调用方，属攻击面冗余）；② monitor_rule 表（v1 monitor-service 核心表，v2 全仓零业务引用）及 start-gateway.bat 硬编码 v1 路径问题。工作按单拆分：ADV-117（java_developer，代码下线与脚本修正）、ADV-118（data_engineer，monitor_rule 判定清理与 DROP 脚本）、ADV-119（tech_writer，文档状态标注与变更记录，即本文）。

## 2. 改动清单

| 单 | 责任单元 | 改动 |
| --- | --- | --- |
| ADV-117 | java_developer | ① SysUserController.getVoById 删除，POST /api/admin/user/vo 遗留端点下线，契约测试同步删除；② gateway/admin-gateway/start-gateway.bat 修正：cd /d %~dp0 相对定位 + admin-gateway-1.0-SNAPSHOT.jar |
| ADV-118 | data_engineer | monitor_rule 判定清理（v2 全仓零业务引用，v1 monitor-service 遗留）；DROP 脚本 docs/data/cleanup-unused-tables-20261122.sql 落盘（仅入库，未执行）；docs/architecture/data/DICTIONARY.md 与 docs/data/DATA-DICTIONARY.md 标注「已清理（2026-11-22，待执行 DROP 脚本）」，清理后 16 张口径 |
| ADV-119 | tech_writer | docs/agents/v1-admin-docs/drafts/ 三份草稿共 7 处状态标注（本文件 §4）；新增本变更记录；Notion 既有技术文档页债务状态最小同步（台账 docs/notes/notion-sync/sync.md） |

## 3. 验证证据

| 项 | 结果 | 来源 |
| --- | --- | --- |
| ADV-117 回归 | mvn verify 152 测试全过 | ADV-117 上游执行报告 |
| user/vo 代码残留 | rg 全仓（排除 docs/memory）零残留 | ADV-119 本单元复核（2026-11-22） |
| monitor_rule 业务引用 | rg common/api/gateway 的 Java/XML/YAML 零引用 | ADV-119 本单元复核（2026-11-22） |
| start-gateway.bat 现内容 | cd /d %~dp0 + target/admin-gateway-1.0-SNAPSHOT.jar，硬编码已消除 | ADV-119 本单元读取文件核实 |
| DROP 脚本 | docs/data/cleanup-unused-tables-20261122.sql 在库，目标表 monitor_rule，含判定依据 | ADV-119 本单元读取文件核实 |
| 两份数据字典标注 | DICTIONARY.md:12 与 DATA-DICTIONARY.md:13 已标注「已清理（2026-11-22，待执行 DROP 脚本）」 | ADV-119 本单元读取文件核实 |

## 4. 文档状态标注明细（ADV-119）

| 文件 | 位置 | 追加状态 |
| --- | --- | --- |
| drafts/tech-admin-api.md | §2 API 表 POST /api/admin/user/vo 行（编辑前 76 行） | 已下线（2026-11-22，ADV-117） |
| drafts/tech-admin-api.md | §5 未覆盖表注（编辑前 253 行） | monitor_rule 已清理（2026-11-22，ADV-118，待执行 DROP 脚本） |
| drafts/tech-admin-api.md | §8 缺口表 #2（编辑前 302 行） | 已下线（2026-11-22，ADV-117） |
| drafts/tech-admin-api.md | §8 缺口表 #4（编辑前 304 行） | monitor_rule 已清理（2026-11-22，ADV-118，待执行 DROP 脚本） |
| drafts/tech-admin-gateway.md | §6 部署形态行 start-gateway.bat 表述（编辑前 111 行） | 已修正（2026-11-22，ADV-117） |
| drafts/product-requirements.md | §10 缺口表「遗留端点 POST /api/admin/user/vo」行（编辑前 360 行） | 已下线（2026-11-22，ADV-117） |

说明：任务书参考的 tech-admin-gateway.md 第 124 行第二处硬编码表述在当前文件中不存在（rg 全文仅 111 行一处 start-gateway 表述），按实际内容只标注一处，宁少勿错。

## 5. 提交状态

ADV-117/118 代码与数据资产已随并行收口提交 797c06f、12ad8e8 入库并推送 origin/main（2026-11-22 核实，git branch -r --contains 两提交均在 origin/main）。ADV-119 文档改动（本文件 + 三份草稿标注 + sync.md 台账）按主控统一提交约定，待主控收口提交，本单元不执行 git 写操作。

## 6. 遗留事项（DevOps 交接）

以下属 DevOps 写域（ops/**），本单元不改动，如实列明待交接：

1. ops/mysql/init/01-schema.sql 移除 monitor_rule DDL 段（当前实际位置 19 行注释块起、25 行 CREATE TABLE；任务书参考行号 17-49 为编辑前位置，执行前以文件现内容为准）。
2. gen-dict-md.ps1 硬编码摘除：仓库存在两份副本（scripts/gen-dict-md.ps1 与 docs/data/gen-dict-md.ps1），字典版本行等硬编码待摘除，两份副本的去留/收敛口径一并确认。
3. DROP 执行窗口确认：docs/data/cleanup-unused-tables-20261122.sql 仅入库未执行；执行后「清理后 16 张」口径生效，执行需 DevOps 确认维护窗口。

## 7. Notion 同步

按 docs/guides/notion-sync-guide.md 台账口径执行，结果与过程记录见 docs/notes/notion-sync/sync.md 本批段落；files.json 同批维护。
