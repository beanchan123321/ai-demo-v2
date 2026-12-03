# 数据仓（MySQL）与 Doris 清零重建

- 日期：2026-12-01
- 状态：已完成
- 触发：Bean 明确授权的数据仓（`data_warehouse`）与 Doris 全量清空重建
- 范围：MySQL `data_warehouse` 13 张 `dw_*` 业务表 + `sys_scheduler_job_slot`；Doris FE/BE 持久化卷 `ai-demo-v2_doris-fe-data`、`ai-demo-v2_doris-be-data`

## 现状

清理前基线（MySQL `data_warehouse`）：

| 表名 | 清理前行数 | 清理后行数 |
| --- | --- | --- |
| `dw_dataset_digest` | 1 | 0 |
| `dw_dataset_field` | 1013 | 0 |
| `dw_dataset_field_meta` | 14 | 0 |
| `dw_dataset_group` | 31 | 0 |
| `dw_dataset_join` | 0 | 0 |
| `dw_dataset_recommend` | 1 | 0 |
| `dw_dataset_table` | 154 | 0 |
| `dw_datasource` | 9 | 0 |
| `dw_materialized_table` | 5 | 0 |
| `dw_published_api` | 5 | 0 |
| `dw_seatunnel_job` | 38 | 0 |
| `dw_sync_restart_batch` | 13 | 0 |
| `dw_sync_task` | 38 | 0 |
| `sys_scheduler_job_slot` | 4 | 0 |
| `flyway_schema_history_data_warehouse` | 1 | 1（保留） |

Doris 清理重建：移除 `ai-v2-doris-fe`、`ai-v2-doris-be`、`ai-v2-doris-sysctl-init` 容器及 `ai-demo-v2_doris-fe-data`、`ai-demo-v2_doris-be-data` 卷后重建；`SHOW DATABASES` 仅剩 `__internal_schema`、`information_schema`、`mysql`；BE `172.30.0.101:9060` 自动注册并 `Alive=true`。

## 根因与排障记录

1. **Doris BE 启动阻塞（WSL2 Swap 检查）**：`apache/doris:doris-be-2.1.7` 的 `start_be.sh` 校验 `swapon -s | wc -l > 1` 会报 `Please disable swap memory before installation.` 并退出，而 `ops/docker-compose.yml` 的 `doris-sysctl-init` 仅执行 `sysctl -w vm.max_map_count=2000000` 未关闭 swap。通过 privileged 临时容器执行 `swapoff -a` 后重启 `ai-v2-doris-be` 恢复 healthy。
2. **Doris 运行时配置与密码对齐**：新初始化 Doris 需重新执行 `ops/doris/init-doris-runtime.sql` 中的 `ALTER WORKLOAD GROUP normal PROPERTIES ('memory_limit' = '30%');`，并将 Doris `root` 密码设为 `ops/.env` 的 `DORIS_PASSWORD`。

## 结论

- MySQL `data_warehouse` 13 张 `dw_*` 表与 `sys_scheduler_job_slot` 均已 `TRUNCATE` 清零，保留表结构与 `flyway_schema_history_data_warehouse`；`data_bi` 与旧 V1 卷 `ai-demo_doris-*` 未动。
- Doris FE/BE、SeaTunnel、`data-warehouse` 均已拉起并运行正常。

## 复用条件

后续在 Windows/WSL2 环境重建 Doris 卷时，若 BE 报 `Please disable swap memory before installation.` 循环重启，需先在 Docker VM 内执行 `swapoff -a`；重建后必须同步执行 `ALTER WORKLOAD GROUP normal` 并设置与 `ops/.env` 一致的 `root` 密码（凭据不得写入本笔记）。
