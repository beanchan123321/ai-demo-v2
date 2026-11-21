---
topic: MySQL→openGauss 迁移工作量评估方法
conclusion: 24~40 人天（70% 在 CDC 链路+BI 存量 SQL）；方言雷点 ON DUPLICATE KEY/DATE_FORMAT/JSON_EXTRACT 等；Nacos 存储与 SeaTunnel CDC 是两大风险决策点；Phase 0 兼容矩阵可收窄估算 ±10%
source: opengauss-migration-estimate.md
last_verified: 2026-10-24
class: pattern
---

## 现状

v1 于 2026-10-24 以代码全量扫描为据做过 openGauss 转换评估：约 24~40 人天（单人 5~8 周，中位 30），对比 MySQL 麒麟镜像自建（2~3 天）差一个数量级。

## 根因

纯应用层改造不大，工作量集中在：数仓 CDC 链路（MySQL-CDC 作业生成器 → openGauss 无 binlog，必须走 PG 逻辑复制路线，SeaTunnel 支持未验证=最大技术风险）+ BI 存量 SQL 回归（存库数据集 SQL 字符串逐条转方言+人工验收）。

## 结论

- **扫描基线法**（可复用的评估框架）：8 库 102 表 / 35 个 SQL 脚本行数 / MySQL 专属 DDL 行数 / 连库模块数 / mapper XML 的 ${} 使用数 / 方言雷点计数（ON DUPLICATE KEY、DATE_FORMAT、IFNULL、JSON_EXTRACT、INSERT IGNORE）/ Testcontainers MySQL 依赖 / CDC 作业数 / 存量数据集 SQL 数。JSON_EXTRACT 在 B 兼容模式大概率不兼容必改。
- **建议路线**：MySQL 麒麟镜像（OS 层达标）先行，openGauss 二期；Nacos 官方只支持 derby/mysql，建议永久留 MySQL 麒麟镜像（社区插件风险高）。
- **切流顺序**：外围库试点 → 中间库 → 日志类 → 核心用户库最后。
- **Phase 0（3~5 天）**：用 B 兼容模式（db_compatibility='B'）跑雷点兼容矩阵 + CDC/catalog 验证，做完估算收窄到 ±10%。

## 复用条件

- v2 若评估国产库迁移：直接套扫描基线清单与 Phase 0 兼容矩阵方法；数字结论为 v1 实态不外推。
