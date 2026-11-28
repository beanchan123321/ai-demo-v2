# ADV-143 服务重启与 MySQL 治理（2026-11-28）

- **状态**：已交付，Jira Done；提交 `b56e8fe`。

## 现状

7 个连库服务（admin-api/admin-log/kb-service/ai-gateway-service/data-bi/data-warehouse/monitor-service）全部以新镜像重启且 healthy；Flyway 历史表 7/7 落对专属库；容器数据源连接全部对齐；全新空库 init 链端到端验证通过。

## 根因（三个坑）

1. **镜像缓存复制旧 jar**：Dockerfile 用 `COPY target/*.jar`，代码改后必须先 `mvn package` 刷新本地 jar 再 `docker compose build`，否则 build 缓存照旧复制旧产物，服务"重启了但跑的是旧代码"。
2. **init 文件名字典序陷阱**：`docker-entrypoint-initdb.d` 按字典序执行。data_bi/data_warehouse 建库脚本若命名 12/13 排在 07-demo-data（跨库种子）之后，会报 `Unknown database`；正确做法是命名使其先于依赖方（本轮改为 06a/06b）。
3. **02-seed-core.sql 拼接丢换行**：历史拼接把数千行 SQL 压成 13 物理行，行首 `--` 注释吞掉后续语句，导致 `SET TIME_ZONE` 未执行且静默丢种子数据。全量导出文件拼接后必须校验行数与 `SET` 语句完整性。

## 结论

- Flyway 账号需要 DDL 权限先行：`CREATE/ALTER/INDEX/DROP` 缺一会启动失败，权限变更要同步落 `ops/mysql/init/04-users.sh`。
- init 链验证标准法：临时 `docker run mysql:8.4.8` 挂 `ops/mysql/init` 只读 + 完整 compose 同款环境变量（`MYSQL_USER` 不可漏，否则 04-users.sh GRANT 报 1410），日志确认全脚本 running 且 0 ERROR，再抽查各库表数与种子行数。
- 每库一份 `sys_scheduler_job_slot` 为设计约定（非错放），跨库同名表以 DICTIONARY.md 归属口径为准。

## 复用条件

新增连库微服务、调整 init 脚本顺序、重建种子数据或排查"服务重启后行为未变"时，按上述三条根因清单先行核查。
