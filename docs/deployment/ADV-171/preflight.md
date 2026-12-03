# ADV-171 MySQL 8.4.8 → 8.4.13 同线补丁升级记录

日期：2026-12-03　执行环境：本地 Docker Compose（`ops/docker-compose.yml`）

## 范围

- 仅升级 MySQL 补丁版本，8.4.8 → 8.4.13，同一 8.4 LTS 线内。
- 未改动 SeaTunnel 版本、未引入 Debezium 替换、未升级到 MySQL 9.x。
- 数据卷 `ai-demo-v2_mysql_data` 保留，未执行 `down -v`、未 DROP/TRUNCATE 任何表。

## 变更

| 文件 | 变更 |
| --- | --- |
| `ops/docker-compose.yml` | `mysql:8.4.8` → `mysql:8.4.13` |
| `ops/README.md` | 端口表版本号同步 |
| `docs/references/tech-stack.md` | 技术栈基线版本号同步 |

镜像 digest：`sha256:dda33f32f0a2dce4cdbf3ffc3ea4db2a99d8f3fa4f22ad41986995f5b9fa46e5`

## 升级前基线

- `SELECT VERSION()`：`8.4.8`
- 备份（不入库，位于 `.artifacts/ADV-171/`）：
  - `mysql-8.4.8-data.sql`（全库逻辑备份，461.3 MB）
  - `device_management-schema-only.sql`（`device_management` 约 3 GB，仅备份 schema，数据依赖卷保留）

关键表行数（升级前 → 升级后）：

| 表 | 前 | 后 |
| --- | ---: | ---: |
| `sys_user.sys_user` | 2 | 2 |
| `sys_user.sys_role` | 3 | 3 |
| `sys_user.sys_menu` | 78 | 78 |
| `kb_service.kb_base` | 1 | 1 |
| `kb_service.kb_document` | 1 | 1 |
| `ai_agent.ai_agent_run` | 32 | 32 |
| `ai_gateway.ai_call_audit` | 102 | 102 |
| `data_warehouse.dw_sync_task` | 23 | 23 |
| `data_warehouse.dw_datasource` | 7 | 7 |
| `data_warehouse.dw_seatunnel_job` | 386 | 386 |
| `data_warehouse.dw_materialized_table` | 17 | 17 |
| `sys_user_log.user_operation_log` | 227300 | 227301 |

## 升级后验证

- `ai-v2-mysql` 容器：`mysql:8.4.13`，healthy；`SELECT VERSION()` 返回 `8.4.13`。
- 5 个业务账号（`ai_user` / `ai_user_log` / `ai_kb_user` / `ai_gw_user` / `ai_agent_user`）
  `SHOW BINARY LOG STATUS` 均成功（exit=0）。
- `data_warehouse.dw_sync_task`：23/23 `running`，`error_message` 全空。
- SeaTunnel `running-jobs`：23/23 `RUNNING`。
- SeaTunnel 日志确认 binlog 客户端在升级后重连成功（`Connected to mysql:3306 at binlog.000022/...`），
  无 `Public Key Retrieval`、`Access denied`、`ERROR 1227`、`Communications link failure`。
- Doris `datahub` 目标表计数与升级前一致并继续增长：

| 表 | 升级前 | 升级后 |
| --- | ---: | ---: |
| `kb_document_cdc_data` | 1 | 1 |
| `sys_user_cdc_data` | 2 | 2 |
| `ai_call_audit_cdc_data` | 102 | 102 |
| `user_operation_log_cdc_data` | 227301 | 227302 |

## 回滚

1. 将 `ops/docker-compose.yml` 镜像改回 `mysql:8.4.8`，`docker compose up -d mysql` 重建容器（保留卷）。
2. 如数据异常，用 `.artifacts/ADV-171/mysql-8.4.8-data.sql` 恢复到新卷后再切回。
3. 8.4.13 与 8.4.8 数据目录兼容，常规回滚不需要重建数据卷。
