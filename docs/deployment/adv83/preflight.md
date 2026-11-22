---
id: deployment-preflight-adv83
task: LOCAL-20261122-DEVOPS-DOCKER-ADV83
parent_epic: ADV-83
status: DRAFT
version: 1.0.0
owner: devops_engineer
date: 2026-11-22
---

# ADV-83 数据仓/BI 中间件与微服务 Docker 编排 · 部署预检（preflight）

> 本文档是静态编排交付的预检记录与部署前提清单。容器启动、镜像拉取、git 提交均未执行（任务边界限定）。

## 1. 交付物清单

| 文件 | 内容 |
| --- | --- |
| `ops/docker-compose.yml` | 统一编排：中间件 + 数据栈（Doris/SeaTunnel/Milvus/ES，profile=data-stack）+ 6 微服务 + 可观测性（profile=optional-observability） |
| `ops/docker/Dockerfile.admin-gateway` / `.admin-api` / `.admin-auth` / `.admin-log` / `.data-warehouse` / `.data-bi` | 六服务运行镜像定义（构建上下文=仓库根，COPY 各模块 target jar） |
| `ops/doris/fe.conf` `be.conf` `init-doris-runtime.sql` `jdbc_drivers/` | Doris 配置（沿用 V1，priority_networks 改 172.30.0.0/24） |
| `ops/seatunnel/config/hazelcast.yaml` `seatunnel.yaml` | SeaTunnel 引擎配置（沿用 V1，checkpoint 60s/600s） |
| `ops/grafana/dashboards/*.json` `provisioning/` | Grafana 看板与自动配置（沿用 V1） |
| `ops/prometheus/prometheus.yml` `my.cnf` | 抓取配置增量追加（v2-compose 服务）+ mysqld-exporter 配置模板 |
| `ops/mysql/init/00-nacos.sql` | Nacos 配置库建表与种子（补 V1 缺失段） |
| `ops/.env.example` | 全部凭据与端口参数键名模板（无真实值） |

## 2. 部署前提（本机实测 2026-11-22）

| 检查项 | 结果 |
| --- | --- |
| Docker daemon | v29.1.2 运行中（CLI 29.1.3，Compose v2.40.3） |
| 宿主机端口冲突 | 3306/8080/8082/9000 已被本机 v1 栈占用 → compose 默认 host 端口全部改用 1xxxx 段并绑 127.0.0.1，可用 ops/.env 覆盖 |
| Docker 网段冲突 | 172.20.0.0/16 被本机 sonarqube_sonar-net 占用 → V2 用 172.30.0.0/24，ops/doris/fe.conf 与 be.conf 的 priority_networks 已同步 |
| 磁盘 | C 盘剩余约 340GB，充足 |
| 镜像 | mysql/redis/rocketmq/nacos/es/milvus/doris-fe+doris-be/seatunnel/etcd/minio/prometheus/alpine 已在本地；grafana:12.0.2 与 eclipse-temurin:25-jre 需运行时拉取（tag 已核验存在） |
| Milvus/ES 内核前置 | Docker Desktop WSL2 需 vm.max_map_count>=262144，启动前见 ops/README.md |

## 3. 凭据准备

1. `Copy-Item ops/.env.example ops/.env`，填入全部必填键（compose 中以 `${VAR:?required}` 语法标注的键）。
2. 全部密钥不落仓库；`ops/prometheus/my.cnf` 填真实口令后不得入库。
3. 首启 MySQL 会执行 `ops/mysql/init/` 初始化链：00-nacos.sql → 01-schema.sql → 02-seed-core.sql → 03-log-schema.sql（字母序），nacos_config/sys_user/sys_user_log 建库建表由 entrypoint 完成。

## 4. 静态校验记录（2026-11-22）

| 校验 | 结果 |
| --- | --- |
| YAML 解析（compose/prometheus/seatunnel/grafana 共 7 个文件） | pyyaml 全部通过 |
| `docker compose config`（哑值 env 干跑） | exit=0，基础服务 9 个 + data-stack 8 个 + 可观测性 7 个 |
| 镜像 tag 注册表核验 | 14/16 直接核验存在；elasticsearch 9.4.2 与 etcd v3.5.18 以 V1 实跑记录+本地镜像存在性佐证 |
| promtool | 本机无 promtool；用 prom/prometheus:v2.55.1 镜像内 promtool 核验见 runbook（未执行，容器启动留待授权） |

## 5. 已知边界与风险

- 172.30.0.0/24 若与其他部署环境冲突，改 compose 网段后必须同步改 ops/doris/fe.conf、be.conf 的 priority_networks 与 compose 内 FE/BE 固定 IP。
- data-warehouse/data-bi 模块尚不在根 pom 聚合中（等待并行单元落码），镜像构建前置条件暂缺。
- compose 有 build 段的服务执行 `docker compose build` 才会真构建（V1 deploy-29 教训）；CI 侧构建流程由部署 runbook 约束。
- admin-* 四个服务的最终 Dockerfile 形态以主控合并裁决为准（root 简版 vs 非 root 版，SPEC-DOCKER-03 差距披露见交付报告）。
