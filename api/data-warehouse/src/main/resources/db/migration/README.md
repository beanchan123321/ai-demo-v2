# db/migration — data-warehouse

Flyway 迁移目录（ADV-142，2026-11-28 引入）。

## 命名规范

- 文件名：`V<序号>__<YYYYMMDD>_<简述>.sql`，如 `V2__20261128_add_tenant_id.sql`。
- 序号递增，**严禁修改已执行过的 `V*__*.sql`**；发现错误用新脚本纠正。
- 存量表已随 baseline 记为 V1（baseline-existing-schema），首个增量脚本从 V2 起编号。

## 模块专属历史表

- `spring.flyway.table = flyway_schema_history_data_warehouse`（见 src/main/resources/application.yaml）。
- 不得与其他模块共用历史表。

## 表归属 SSOT 红线

- 同一张物理表只能由**唯一一个模块**的 `db/migration/` 创建和修改。
- 严禁跨模块 `ALTER` 其他模块归属的表。
- `ops/mysql/init/*.sql` 仅作为全新空库 Docker 首次建库基线；后续增量一律在本目录追加。

## 闭环提醒

任何新增/修改 Flyway SQL 必须触发 `.agent/rules/db-schema-sync.md` 四步硬闭环：
DDL 落盘 → 数据字典（DICTIONARY.md）→ ER 图（db-er.drawio）→ Notion 索引。
