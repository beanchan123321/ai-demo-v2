---
topic: OpenGauss CDC 同步修复全记录
conclusion: SeaTunnel 对 CDC 任务硬编码 MySQL 驱动是根因；openGauss CDC 代码修复后全部打通，唯 pg_hba 复制连接放行卡 DBA；pgjdbc 假阳性验证法是关键教训
source: opengauss-cdc-sync-29.md
last_verified: 2026-10-30
class: mixed
---

## 现状

v1 数仓 CDC 链路（2026-10-30，29 环境实测）：openGauss→Doris 同步代码修复已部署验证，启动链路全通（作业提交→表发现→快照分片），卡在复制槽创建的 pg_hba 放行（DBA 侧遗留）。

## 根因

多层：①SeaTunnelJobManager 对所有 CDC 任务硬编码 MySQL-CDC → MySQL 驱动连 openGauss 15400 死等握手 → submit-job REST 120s 超时；②SyncTaskServiceImpl 建表/读列同样 MySQL-only；③服务端前置：源表必须 REPLICA IDENTITY FULL；pg_hba.conf 必须有 host replication 条目（含 reload），缺了 Debezium 逻辑复制连接在 startup 阶段被拒。

## 结论

- **代码修复模式**：按数据源类型分发 CDC 作业（opengauss→Opengauss-CDC / postgresql→Postgres-CDC / 默认 MySQL）；PG 系 url 加 loggerLevel=OFF、table-names 三段式 db.public.表名、decoding.plugin.name=pgoutput、slot.name=st_og_<taskId>（防撞槽，max_replication_slots 有限）；批量作业 PG 分支用 org.postgresql.Driver + 双引号限定表名；建表/列读取/主键/DESCRIBE 比对全部方言化，**PG 列名保留混合大小写**；数据源类型白名单防 API 直调绕过。
- **pgjdbc 假阳性**（关键教训）：DriverManager.getConnection(url 含 replication=database) 不进入 walsender 模式，"连接 OK"≠复制连接被放行——真测 getReplicationAPI().createReplicationSlot() 会报 syntax error 才是真验。
- SeaTunnel 容器自带 connector-cdc-opengauss 与 opengauss-jdbc（驱动包名仍是 org.postgresql），无需装插件。
- **前端过滤验证法**：vite 产物用反引号模板字符串，grep 双引号 pattern 会漏；验证链=入口 hash → grep 入口 js 引用的 chunk 名 → HTTP 取 chunk grep 过滤代码。
- **缓存虚惊**：旧 assets 未删导致旧入口仍可用，SPA 页签未刷新就一直旧代码——Ctrl+F5 即解，勿急着怀疑部署。
- 运维相关：29 compose 真身在 /opt/ai-demo/compose-update.json；SeaTunnel 容器日志 UTC(-8h)；RocketMQ broker 磁盘 92%+ → producer 全线 service not available（操作日志丢失可凭 payload 恢复）。

## 复用条件

- v2 若接 openGauss/PG 系 CDC：直接套方言分发+slot 命名+REPLICA IDENTITY 前置+pg_hba 检查清单；凭据解密细节（SM4 配置加密）属环境实态，用前重核。
