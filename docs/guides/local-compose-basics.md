# 本地基础服务启动指南（Docker Compose）

状态：生效口径（2026-11-22，ADV-126 产出）；编排实现任务：ADV-125（父单 ADV-124）。

## 1. 目的与适用范围

面向需要在本地用 Docker Compose 启动 ai-demo-v2 基础服务（中间件 + 四个后端服务）的执行者。本指南是项目「企业智能中枢」定位下的运行底座文档，支撑智能监控与自动化执行能力的本地验证环境。

输入：仓库根目录、ops/ 编排资产（由 ADV-125 维护）。输出：本机可用的中间件与应用服务实例。

| 服务 | 容器内端口 | 宿主机默认映射 | 说明 |
| --- | --- | --- |
| admin-gateway | 8080 | 127.0.0.1:18080 | 网关，外部入口 |
| admin-api | 8082 | 127.0.0.1:18082 | 管理端 API |
| admin-auth | 8084 | 127.0.0.1:18084 | 认证服务 |
| admin-log | 8085 | 127.0.0.1:18085 | 操作日志服务 |
| mysql | 3306 | 127.0.0.1:13306 | 业务库 sys_user + 日志库 sys_user_log |
| nacos | 8848 / 9848 | 127.0.0.1:18848 / 19848 | 注册与配置中心（9848 为 gRPC 客户端端口） |
| redis | 6379 | 127.0.0.1:16379 | 缓存 |
| rocketmq-namesrv / rocketmq-broker | 9876 / 10911 | 127.0.0.1:19876 / 10911 | 消息 |
| prometheus | 9090 | 127.0.0.1:19090 | 指标抓取（optional-observability profile，配置复用 ops/prometheus/） |

## 2. 前置条件

| 依赖 | 用途 | 缺失时的处理 |
| --- | --- | --- |
| Docker Desktop（含 compose v2） | 启动编排 | 只验证编排可先装 Docker；命令缺失时按 docs/references/commands.md 记 BLOCKED |
| JDK 25 + Maven 3.9+ | 构建应用服务镜像 | 只启动中间件可不装；构建命令见第 4 节 |
| 仓库根目录执行 | 所有命令默认在仓库根执行 | -f 参数已固定为 ops/docker-compose.yml |

## 3. 环境变量准备

~~~powershell
Copy-Item ops/.env.example ops/.env
~~~

然后编辑 ops/.env 填入占位变量对应的真实值。模板只含占位符，不含任何真实密钥；ops/.env 不入库。docker compose 从编排文件所在目录读取 .env，因此放在 ops/ 下而不是仓库根。

核心变量（以 ops/.env.example 实际清单为准）：

- MYSQL_ROOT_PASSWORD、MYSQL_PASSWORD：MySQL root 与业务账号 ai_user（Nacos 配置库账号 nacos 复用 MYSQL_PASSWORD，由 04-users.sh 创建）。
- MYSQL_LOG_PASSWORD：日志库独立账号 ai_user_log 的口令（账号由 04-users.sh 创建，等保最小权限）。
- NACOS_AUTH_TOKEN、NACOS_PASSWORD：Nacos 服务间认证令牌与客户端账号口令。
- JWT_SECRET、SM4_KEY、AIDEMO_INTERNAL_TOKEN：应用运行密钥（长度不足会导致服务启动失败）。
- 完整清单以 ops/.env.example 为准；GRAFANA_ADMIN_PASSWORD、ELASTIC_PASSWORD 仅在对应 profile 启用时需要。

## 4. 构建应用镜像（可选，仅应用服务需要）

镜像只打包已构建的 jar（约定见 ops/README.md）。首次启动应用服务前先出包：

~~~powershell
mvn -s .mvn/settings-v2.xml -pl gateway/admin-gateway,api/admin-api,api/admin-auth,api/admin-log -am package -DskipTests
~~~

- -DskipTests 仅用于出包提速；质量门禁以 mvn -s .mvn/settings-v2.xml verify 为准（2026-11-22 Boot 4.2 全量回归 379 测试全绿的基线）。
- 缺 jar 时应用服务的 compose build 会失败，属预期失败，先执行本节命令。

## 5. 启动顺序

先校验编排配置，再分两步启动（一次全量 up -d 也可以，depends_on 会按健康检查等中间件就绪；分步便于观察中间件健康）：

~~~powershell
docker compose -f ops/docker-compose.yml config --quiet
 docker compose -f ops/docker-compose.yml up -d mysql nacos redis rocketmq-namesrv rocketmq-broker
docker compose -f ops/docker-compose.yml ps
~~~

ps 输出中间件全部 healthy 后启动应用服务：

~~~powershell
docker compose -f ops/docker-compose.yml up -d admin-gateway admin-api admin-auth admin-log
~~~

反例：跳过健康等待直接把应用与中间件一起强拉，或手动绕过 depends_on，会得到应用反复重启（等不到 MySQL/Nacos）；此时先看 docker compose -f ops/docker-compose.yml logs <服务名>，不要立即重启整组。

## 6. 验证

~~~powershell
docker compose -f ops/docker-compose.yml ps
curl http://localhost:8080/actuator/health
curl http://localhost:8082/actuator/health
curl http://localhost:8084/actuator/health
curl http://localhost:8085/actuator/health
~~~

期望：ps 中全部服务 Up/healthy；四个 health 返回 {"status":"UP"}（admin-api/admin-gateway 的 actuator 已显式暴露 health；admin-auth/admin-log 未在 application.yaml 配置 management 段，health 依赖 Boot 默认暴露，404 时先核对 actuator 依赖，不自行改门禁）。Prometheus（optional-observability profile，需先 --profile optional-observability up -d prometheus）自查：curl http://localhost:19090/-/ready 返回 Ready。

## 7. 停止与数据

~~~powershell
docker compose -f ops/docker-compose.yml down
~~~

down 保留数据卷（MySQL 数据不丢）。down -v 会删除全部本地数据卷，属于破坏性操作，仅在明确确认不再需要本地数据后使用；MySQL 密码重置等场景见第 8 节。

## 8. 常见问题

| 现象 | 根因 | 处理 |
| --- | --- | --- |
| 网关短暂 503，稍后恢复 | 容器重建后 Nacos 注册空窗（数秒到数十秒，V1 实证经验） | 等待后重试健康检查；不要立即重建容器 |
| 端口占用启动失败 | 8080/8082/8084/8085/3306/8848/9876 已被占用 | 用 netstat -ano 定位占用进程后先停冲突服务；避免两个 compose 项目并行拉起同一组端口 |
| MySQL 改密后旧密码仍生效 | ops/mysql/init 脚本只在空数据卷首次启动时执行 | 重置需 down -v 删卷重建（删除本地全部数据，确认后执行）；业务库 sys_user 账号 ai_user，日志库 sys_user_log 账号 ai_user_log |
| RocketMQ broker 启动即退出/OOM | broker 默认堆偏大 | 参照 V1 实证：broker 以 JAVA_OPT_EXT=-Xms128m -Xmx128m 可小内存起步；编排内以实际配置为准，内存不足优先调小 broker 堆 |
| Nacos 客户端连不上 9848 | 9848 是 gRPC 客户端端口，映射或防火墙缺失 | 保留 9848 端口映射（V1 同时映射 8848/8849/9848/9849）；公司网络注意放行 |

## 9. 事实来源与局限

- 端口、环境变量名、初始化库名核验于 2026-11-22：来源 gateway/admin-gateway、api/admin-api、api/admin-auth、api/admin-log 各自 application.yaml 与 ops/mysql/init/*.sql；中间件镜像与端口对照 V1 docker-compose.yml（只读参考）。
- ops/docker-compose.yml 与 ops/.env.example 由 ADV-125 维护，是其运行事实源；本文与编排文件不一致时以编排文件为准，并按 documentation-sync 回修本文。MySQL 日志/Nacos 账号由 ops/mysql/init/04-users.sh 创建（.sql 文件不做环境变量展开，授权脚本必须用 .sh）。
- 本文未同步 Notion（本轮未获同步授权，待主控统一安排）；本地 Git 未提交状态不代表远端已更新。
