# ops/ —— 部署与运维资产

任务口径：ADV-124（基础服务编排搭建）/ ADV-125（编排实现）/ ADV-126（启动指南）。

| 子目录 / 文件 | 内容 | 入口 |
| --- | --- | --- |
| `docker-compose.yml` | 基础服务编排：中间件（MySQL/Nacos/Redis/RocketMQ）+ 四个后端微服务（gateway/api/auth/log） | `docker compose -f ops/docker-compose.yml up -d` |
| `.env.example` | 环境变量占位模板（真实值写入 `ops/.env`，不入库） | `Copy-Item ops/.env.example ops/.env` |
| `docker/` | 服务镜像 Dockerfile（公共 `Dockerfile` 打包 admin-api；`Dockerfile.admin-*` 按模块打包四个服务） | `docker compose -f ops/docker-compose.yml build <服务名>` |
| `mysql/init/` | 首次建库初始化（`00-nacos`...`03-log-schema`.sql + `04-users.sh` 账号授权） | 仅空数据卷首次启动时由 MySQL 入口自动执行 |
| `prometheus/` | 抓取配置 + 告警规则（`optional-observability` profile）+ mysqld-exporter 凭据模板 | prometheus 容器挂载 |
| `grafana/` | 数据源/仪表盘 provision（`optional-observability` profile） | grafana 容器挂载 |
| `doris/` | Doris FE/BE 配置（`fe.conf`/`be.conf`/`init-doris-runtime.sql`/`jdbc_drivers/`，沿用 V1，priority_networks=172.30.0.0/24） | `data-stack` profile 启动 |
| `seatunnel/config/` | `hazelcast.yaml`/`seatunnel.yaml`（沿用 V1，checkpoint 60s/600s，REST 5801） | `data-stack` profile 启动 |
| `docs/deployment/adv83/` | ADV-83 部署预检/runbook/rollback 三件套（数据仓/BI 接入口径） | 见该目录 |

## 基础服务清单（默认 profiles）

| 服务 | 容器内端口 | 宿主机默认映射 |
| --- | --- | --- |
| mysql 8.4.13 | 3306 | 127.0.0.1:13306 |
| nacos 3.1.1 | 8848/9848/9849 | 127.0.0.1:18848/19848/19849 |
| redis 7.4 | 6379 | 127.0.0.1:16379 |
| rocketmq-namesrv / broker 5.3.4 | 9876 / 10911 | 127.0.0.1:19876 / 10911 |
| admin-gateway | 8080 | 127.0.0.1:18080 |
| admin-api | 8082 | 127.0.0.1:18082 |
| admin-auth | 8084 | 127.0.0.1:18084 |
| admin-log | 8085 | 127.0.0.1:18085 |

数据栈（Elasticsearch/Milvus/Doris/SeaTunnel）与可观测性（Prometheus/Grafana/exporters/Zipkin）挂 profiles，默认不启动：

~~~powershell
docker compose -f ops/docker-compose.yml --profile data-stack up -d                # 数据栈
docker compose -f ops/docker-compose.yml --profile optional-observability up -d    # 监控
~~~

## 启动与验证

详细流程（env 准备、镜像构建、分步启动、健康验证、常见问题）见 [docs/guides/local-compose-basics.md](../docs/guides/local-compose-basics.md)；本文只列最小闭环：

~~~powershell
Copy-Item ops/.env.example ops/.env          # 首次：填真实值
docker compose -f ops/docker-compose.yml config --quiet   # 静态校验（应无输出）
mvn -s .mvn/settings-v2.xml -pl gateway/admin-gateway,api/admin-api,api/admin-auth,api/admin-log -am package -DskipTests
docker compose -f ops/docker-compose.yml up -d --build
docker compose -f ops/docker-compose.yml ps  # 全部 healthy
curl http://localhost:18080/actuator/health
~~~

健康端点在宿主机经 1808x 端口访问（容器内 8080/8082/8084/8085 只绑 127.0.0.1）。

## 数据仓/BI 依赖链（ADV-83）

```
data-warehouse → MySQL + Doris(FE:9030) + SeaTunnel(5801) + RocketMQ + Nacos + Redis
data-bi       → MySQL + RocketMQ + Nacos + Redis（BI 看板数据源可指向 data-warehouse API）
```

- Doris：FE 固定 172.30.0.100 / BE 172.30.0.101（V2 独立网段，原 V1 172.20.0.0/24 已被本机 sonarqube 网络占用）；FE 挂 `doris/fe.conf`（-Xmx4g），BE 挂 `be.conf`（mem_limit=6144M）+ privileged 自愈 sysctl；`init-doris-runtime.sql` 为运行时配置（workload group 内存 30% 等），重建环境后手动执行一次；JDBC 驱动挂载 `doris/jdbc_drivers/`。
- SeaTunnel：`seatunnel.yaml` checkpoint 60s/timeout 600s（防多作业并发 Checkpoint expired）；REST 5801/5800；启动命令不含 install-plugin.sh（V1 教训：离线 127 crash-loop，connector jar 镜像内自带）。
- data-warehouse 连接：`DORIS_HOST=doris-fe:9030`、`SEATUNNEL_HOST=seatunnel-master:5801`，凭据从 ops/.env 注入（DORIS_USER/DORIS_PASSWORD/AIDEMO_DORIS_STREAMLOAD_*）；镜像构建前置为 data-warehouse/data-bi 模块代码落地后 `mvn package -pl data-warehouse,data-bi -am`。
- Prometheus 抓取：prometheus.yml 已增量追加 v2-compose 容器名目标（admin-*、data-warehouse/data-bi、milvus/doris-fe/doris-be/seatunnel），原 host.docker.internal 条目保留未动。

## 约定与边界

- 应用镜像只 COPY 已构建的 jar（`ops/docker/Dockerfile.*`），构建在 CI/本机完成，镜像层不重复打包源码；缺 jar 时 compose build 失败属预期，先执行 `mvn package`。
- 中间件凭据全部经 `ops/.env` 注入；仓库只有键名模板，任何文档不出现真实口令。`ops/.env` 与 `ops/prometheus/my.cnf` 已入 .gitignore。
- MySQL 初始化只在空数据卷首次启动执行；改密/重置需 `down -v`（破坏性，删除本地全部数据卷，执行前确认）。
- 抓取路径固定 `/actuator/prometheus`；`prometheus.yml` 同时保留 host.docker.internal 单容器条目与 v2-compose 容器名组网条目，两套目标并存（单容器冒烟与编排栈各自适用）。
- `doris/`、`seatunnel/` 配置已接入 `data-stack` profile 编排（ADV-83 数据仓/BI 批次），默认不启动，按需 `--profile data-stack up -d`。
- ADV-83 三件套（preflight/runbook/rollback）与写冲突收敛记录见 `docs/deployment/adv83/`。
