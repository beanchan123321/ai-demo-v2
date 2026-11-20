# ops/ —— 部署与运维资产

| 子目录 | 内容 | 入口 |
| --- | --- | --- |
| `docker/` | 运行镜像 `Dockerfile`（构建上下文 = 仓库根） | `docker build -f ops/docker/Dockerfile -t ai-demo-v2:local .` |
| `prometheus/` | 抓取配置 `prometheus.yml` + 告警规则 `alert_rules.yml` | `docker run --rm --entrypoint /bin/promtool -v "${PWD}/ops/prometheus:/etc/prometheus" prom/prometheus:v2.55.1 check config /etc/prometheus/prometheus.yml` |

约定：

- 镜像只 COPY 已构建好的 `target/*.jar`，构建在 CI/本机完成，镜像层不重复打包源码。
- 抓取路径固定为 `/actuator/prometheus`（应用已接入 `spring-boot-starter-actuator` + `micrometer-registry-prometheus`）。
- 本地跑：`docker run -d --name ai-demo-v2 -p 8080:8080 ai-demo-v2:local`，随后 `curl http://localhost:8080/actuator/health` 应为 `UP`。
