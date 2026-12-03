#!/bin/bash
# =============================================================================
# 账号授权：在 01-schema/02-seed/03-log-schema 之后执行（文件名字典序）。
# 必须用 .sh：MySQL 官方镜像只对 .sh 做 shell 展开，.sql 中的环境变量
# 会以字面量入库，导致账号口令错误（V1 init 目录无此场景的前车之鉴）。
# 业务账号 ai_user 由镜像 MYSQL_USER/MYSQL_PASSWORD 自动创建（只授 sys_user）；
# 日志账号 ai_user_log 与 Nacos 账号镜像机制覆盖不到，在此显式创建。
# ADV-141 拆库（2026-11-28）：补建监控/知识库/AI 网关三个专用库账号，各库最小授权。
# =============================================================================
set -euo pipefail

mysql -uroot -p"${MYSQL_ROOT_PASSWORD}" <<SQL
CREATE USER IF NOT EXISTS 'ai_user_log'@'%' IDENTIFIED BY '${MYSQL_LOG_PASSWORD}';
GRANT SELECT, INSERT, UPDATE, DELETE, CREATE, ALTER, INDEX, DROP ON sys_user_log.* TO 'ai_user_log'@'%';

-- ADV-143（2026-11-28）：data_bi / data_warehouse 归 ai_user（compose 传同名账号，运行库同授权）。
GRANT ALL PRIVILEGES ON data_bi.* TO 'ai_user'@'%';
GRANT ALL PRIVILEGES ON data_warehouse.* TO 'ai_user'@'%';
CREATE USER IF NOT EXISTS 'nacos'@'%' IDENTIFIED BY '${MYSQL_PASSWORD}';
GRANT SELECT, INSERT, UPDATE, DELETE ON nacos_config.* TO 'nacos'@'%';
CREATE USER IF NOT EXISTS 'ai_user_monitor'@'%' IDENTIFIED BY '${MYSQL_MONITOR_PASSWORD}';
GRANT SELECT, INSERT, UPDATE, DELETE, CREATE, ALTER, INDEX, DROP ON monitor_db.* TO 'ai_user_monitor'@'%';
CREATE USER IF NOT EXISTS 'ai_kb_user'@'%' IDENTIFIED BY '${MYSQL_KB_PASSWORD}';
GRANT SELECT, INSERT, UPDATE, DELETE, CREATE, ALTER, INDEX, DROP ON kb_service.* TO 'ai_kb_user'@'%';
CREATE USER IF NOT EXISTS 'ai_gw_user'@'%' IDENTIFIED BY '${MYSQL_GW_PASSWORD}';
GRANT SELECT, INSERT, UPDATE, DELETE, CREATE, ALTER, INDEX, DROP ON ai_gateway.* TO 'ai_gw_user'@'%';
CREATE USER IF NOT EXISTS 'ai_agent_user'@'%' IDENTIFIED BY '${MYSQL_AGENT_PASSWORD}';
GRANT SELECT, INSERT, UPDATE, DELETE, CREATE, ALTER, INDEX, DROP ON ai_agent.* TO 'ai_agent_user'@'%';

-- ADV-170（2026-12-03）：SeaTunnel MySQL-CDC（Debezium）读取 binlog 位点与副本列表
-- 需要全局复制元数据权限；缺失时 SHOW BINARY LOG STATUS 报 ERROR 1227，
-- 连接器会误判为语法不支持并回退到 MySQL 8.4 已移除的 SHOW MASTER STATUS。
-- 仅授予复制元数据权限，业务库读写仍由上面的库级授权控制；新增 CDC 源库账号须同步登记在此。
GRANT RELOAD, SHOW DATABASES, REPLICATION SLAVE, REPLICATION CLIENT ON *.* TO 'ai_user'@'%';
GRANT RELOAD, SHOW DATABASES, REPLICATION SLAVE, REPLICATION CLIENT ON *.* TO 'ai_user_log'@'%';
GRANT RELOAD, SHOW DATABASES, REPLICATION SLAVE, REPLICATION CLIENT ON *.* TO 'ai_kb_user'@'%';
GRANT RELOAD, SHOW DATABASES, REPLICATION SLAVE, REPLICATION CLIENT ON *.* TO 'ai_gw_user'@'%';
GRANT RELOAD, SHOW DATABASES, REPLICATION SLAVE, REPLICATION CLIENT ON *.* TO 'ai_agent_user'@'%';
FLUSH PRIVILEGES;
SQL
