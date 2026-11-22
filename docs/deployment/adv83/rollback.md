---
id: deployment-rollback-adv83
task: LOCAL-20261122-DEVOPS-DOCKER-ADV83
parent_epic: ADV-83
status: DRAFT
version: 1.0.0
owner: devops_engineer
date: 2026-11-22
---

# ADV-83 Docker 编排 · 回退与恢复（rollback）

适用范围：v2 本地/非生产编排栈。任何生产操作不适用本文（生产另需单独授权）。

## 1. 回退场景与边界

| 场景 | 动作 | 数据影响 |
| --- | --- | --- |
| 单服务异常 | `docker compose -f ops/docker-compose.yml --env-file ops/.env restart <svc>` | 无 |
| 服务配置错误 | 改 ops/.env 或 compose 后 `up -d --force-recreate <svc>` | 无 |
| 应用镜像回退 | `docker compose build <svc>` 重建或 `docker run` 旧镜像 tag | 无 |
| MySQL schema 错误 | 首启失败场景：`docker compose down -v`（删除全部数据卷）后修 init SQL 再 up；已写入数据场景：按具体 SQL 反向迁移（另建回退脚本，本文不覆盖） | **破坏性：删除所有卷数据** |
| Doris 元数据损坏 | `docker compose --profile data-stack down` 后删除 doris-fe-data/doris-be-data 卷重建（FE 元数据丢失需重跑 init-doris-runtime.sql） | **破坏性：Doris 数据丢失** |
| 编排文件回退 | git checkout ops/docker-compose.yml 到上一提交（本次交付前仓库无此文件，回退=删除该文件） | 无 |

## 2. 标准回退流程（full teardown）

```powershell
# 1) 快照卷数据（可选，见 runbook 第 6 节备份命令）
# 2) 全栈停止并删容器（保留卷）
docker compose -f ops/docker-compose.yml --env-file ops/.env --profile data-stack --profile optional-observability down
# 3) 如需彻底重置（破坏性！删除全部数据卷）
docker compose -f ops/docker-compose.yml --env-file ops/.env --profile data-stack --profile optional-observability down -v
# 4) 重新启动（runbook 第 3 节顺序）
```

## 3. 数据恢复

- MySQL：`docker exec -i ai-v2-mysql sh -c 'exec mysql -uroot -p"$MYSQL_ROOT_PASSWORD"' < backup/v2-all-<date>.sql`。
- Redis：停容器后把备份 RDB 放回 redis_data 卷对应位置再启动（或 `redis-cli --rdb` 在线导出）。
- Doris：FE 元数据卷、BE 数据卷 tar 快照解回对应卷（`docker run --rm -v doris-fe-data:/data -v <host>:/backup alpine tar xzf /backup/fe-meta.tgz -C /`），随后手动执行 init-doris-runtime.sql 恢复运行时配置。
- Grafana/Prometheus：对应卷 tar 快照同法恢复。

## 4. 回退后验证

1. `docker compose ps` 全部 healthy。
2. 网关 `/actuator/health` UP（宿主机 18080）。
3. 数据栈验证：Doris FE /api/health、Milvus /healthz、SeaTunnel 5801 REST（宿主机 18030/19091/15801）。
4. Prometheus targets 全部 up（宿主机 19090）。

## 5. 边界与禁止

- 本文所有 down -v / 卷删除操作均为破坏性动作，执行前须二次确认数据卷已备份或确认可丢弃。
- 生产环境（生产 DB/生产服务器）不适用本文，任何生产回退须单独授权与独立 runbook。
- Git 侧回退遵循仓库既有规则：本次交付改动尚未提交时回退=文件删除；已提交后回退走 git revert，不 reset --hard。
