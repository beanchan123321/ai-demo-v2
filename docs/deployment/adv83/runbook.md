---
id: deployment-runbook-adv83
task: LOCAL-20261122-DEVOPS-DOCKER-ADV83
parent_epic: ADV-83
status: DRAFT
version: 1.0.0
owner: devops_engineer
date: 2026-11-22
---

# ADV-83 Docker 编排 · 启动 Runbook（未授权不执行）

## 0. 前置

先读 docs/deployment/adv83/preflight.md（前提与端口/网段冲突记录）。凭据就绪（ops/.env 全部必填键已填）。

## 1. 内核前置（每 Docker Desktop 重启后一次）

```powershell
# WSL2 sysctl（ES/Milvus 自检要求 >=262144）
wsl -d docker-desktop -u root sysctl -w vm.max_map_count=262144
# Doris BE 要求 2000000（compose 内 doris-sysctl-init 会自动设，此项为宿主机兜底）
wsl -d docker-desktop -u root sysctl -w vm.max_map_count=2000000
```

## 2. 构建应用镜像

```powershell
# 前置：mvn package -pl api/admin-api,api/admin-auth,api/admin-log,gateway/admin-gateway -am -DskipTests
# data-warehouse/data-bi 模块落地后追加 -pl data-warehouse,data-bi
docker compose -f ops/docker-compose.yml --env-file ops/.env build admin-gateway admin-api admin-auth admin-log
```

注意：六服务在 compose 中均带 build 段（V1 deploy-29 教训：无 build 段时 build 静默空操作）。

## 3. 启动顺序

```powershell
# 第一步：中间件依赖链（mysql → redis/rocketmq → nacos，healthcheck 串联）
docker compose -f ops/docker-compose.yml --env-file ops/.env up -d mysql redis rocketmq-namesrv rocketmq-broker nacos
# 验证：docker compose ps 全部 healthy

# 第二步：数据栈（profile=data-stack）
docker compose -f ops/docker-compose.yml --env-file ops/.env --profile data-stack up -d doris-fe doris-be seatunnel-master elasticsearch milvus-etcd milvus-minio milvus
# 验证：doris-fe/8030 /api/health、doris-be/8040 /api/health、seatunnel 5801 REST、milvus 9091 healthz

# 第三步：微服务
docker compose -f ops/docker-compose.yml --env-file ops/.env up -d admin-gateway admin-api admin-auth admin-log
# data-warehouse/data-bi 模块代码落地后：
docker compose -f ops/docker-compose.yml --env-file ops/.env up -d data-warehouse data-bi

# 第四步：可观测性（profile=optional-observability）
docker compose -f ops/docker-compose.yml --env-file ops/.env --profile optional-observability up -d prometheus grafana zipkin
# Prometheus 抓取目标使用容器名，prometheus.yml 已按 v2-compose 容器名配置；
# 若 prometheus 容器不在 ai-v2-net，将抓不到业务容器（compose 内已按服务名组网）
```

## 4. 验证清单

| 步骤 | 命令 | 通过标准 |
| --- | --- | --- |
| 健康链 | `docker compose ps` | 依赖服务全部 healthy |
| 网关 | `curl http://127.0.0.1:18080/actuator/health` | UP |
| Prometheus | `curl http://127.0.0.1:19090/-/ready` | Prometheus is Ready |
| 目标抓取 | Prometheus UI /targets | v2-compose 组 up |
| Grafana | `curl http://127.0.0.1:13001/api/health` | ok，看板自动加载 |
| Doris | `curl http://127.0.0.1:18030/api/health` | ok |
| Milvus | `curl http://127.0.0.1:19091/healthz` | OK |

## 5. 停止与恢复

```powershell
# 全栈停止（保留数据卷）
docker compose -f ops/docker-compose.yml --env-file ops/.env --profile data-stack --profile optional-observability stop
# 全栈恢复
docker compose -f ops/docker-compose.yml --env-file ops/.env --profile data-stack --profile optional-observability start
```

## 6. 备份（非生产口径）

- MySQL：`docker exec ai-v2-mysql sh -c 'exec mysqldump -uroot -p"$MYSQL_ROOT_PASSWORD" --all-databases' > backup/v2-all-$(date +%F).sql`（宿主机执行，写 ops 外目录）。
- Redis：`docker exec ai-v2-redis redis-cli -a "$REDIS_PASSWORD" --rdb /data/dump.rdb bgsave` 后从卷导出。
- Doris：FE 元数据卷 doris-fe-data、BE 数据卷 doris-be-data 用 `docker run --rm -v doris-fe-data:/data -v <host>:/backup alpine tar czf /backup/fe-meta.tgz /data` 快照。
- Grafana/Prometheus：grafana_data、prometheus_data 卷同法快照。

## 7. promtool 校验（运行时）

```powershell
docker run --rm --entrypoint /bin/promtool -v "${PWD}/ops/prometheus:/etc/prometheus" prom/prometheus:v2.55.1 check config /etc/prometheus/prometheus.yml
```
