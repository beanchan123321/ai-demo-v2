#!/bin/bash
# =============================================================================
# 账号授权：在 01-schema/02-seed/03-log-schema 之后执行（文件名字典序）。
# 必须用 .sh：MySQL 官方镜像只对 .sh 做 shell 展开，.sql 中的环境变量
# 会以字面量入库，导致账号口令错误（V1 init 目录无此场景的前车之鉴）。
# 业务账号 ai_user 由镜像 MYSQL_USER/MYSQL_PASSWORD 自动创建（只授 sys_user）；
# 日志账号 ai_user_log 与 Nacos 账号镜像机制覆盖不到，在此显式创建。
# =============================================================================
set -euo pipefail

mysql -uroot -p"${MYSQL_ROOT_PASSWORD}" <<SQL
CREATE USER IF NOT EXISTS 'ai_user_log'@'%' IDENTIFIED BY '${MYSQL_LOG_PASSWORD}';
GRANT SELECT, INSERT, UPDATE, DELETE ON sys_user_log.* TO 'ai_user_log'@'%';
CREATE USER IF NOT EXISTS 'nacos'@'%' IDENTIFIED BY '${MYSQL_PASSWORD}';
GRANT SELECT, INSERT, UPDATE, DELETE ON nacos_config.* TO 'nacos'@'%';
FLUSH PRIVILEGES;
SQL
