# 技术栈基线（ai-demo-v2）

唯一事实源：根 `pom.xml` 与根 `package.json`。本文件是给 Agent 的快速索引；**与 pom 冲突时以 pom 为准**，并回报冲突。

| 层次 | 选型 | 版本 |
| --- | --- | --- |
| JDK | OpenJDK | 25 |
| 后端框架 | Spring Boot | 4.1.2 |
| 微服务 | Spring Cloud / Spring Cloud Alibaba | 2025.1.2 / 2025.1.0.0 |
| AI | Spring AI（OpenAI 兼容协议接 DashScope） | 2.0.0 |
| 向量库 | Milvus（服务端 / Java SDK） | 2.4.17 / 2.5.8 |
| 数据访问 | 原生 MyBatis（**禁止** MyBatis-Plus） | 4.0.1 |
| 数据库 | MySQL | 8.4.8 |
| 缓存 | Redis | 7.4 |
| 配置/注册 | Nacos | 3.1.1 |
| 消息 | RocketMQ | 5.3.4 |
| 检索 | Elasticsearch | 9.4.2 |
| 前端 | Vue 3 + Vite + Element Plus + Pinia | 3.5.x / 8.0.x / 2.13.7 / 3.0.x |
| 部署 | Docker Compose | — |

## Agent 使用要点

- 依赖版本只允许在根 `pom.xml` 的 `properties` / `dependencyManagement` 收口；当前为单模块，子模块不写版本。
- 测试：JUnit 5 + Mockito + JaCoCo（`verify` 生效，覆盖率下限 1%）。
- 架构红线：ArchUnit；SBOM：CycloneDX。
- 接口文档：springdoc/knife4j 保留但默认关闭，网关不保留 `/v3/api-docs`、`/doc.html`。
- 可观测性：`spring-boot-starter-actuator` + `micrometer-registry-prometheus`，抓取路径 `/actuator/prometheus`。
- 工程形态：单模块，源码在根 `src/main/java` 的 `ai.demo.v2` 包下，启动类 `ai.demo.v2.AiDemoV2Application`。
