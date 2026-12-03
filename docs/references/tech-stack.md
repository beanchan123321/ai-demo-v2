# 技术栈基线（ai-demo-v2）

唯一事实源：根 `pom.xml` 与根 `package.json`。本文件是给 Agent 的快速索引；**与 pom 冲突时以 pom 为准**，并回报冲突。

| 层次 | 选型 | 版本 |
| --- | --- | --- |
| JDK | OpenJDK | 25 |
| 后端框架 | Spring Boot | 4.2.0 |
| 微服务 | Spring Cloud / Spring Cloud Alibaba | 2026.0.0 / 2025.1.0.0（SCA 无 Boot 4.2 官方适配声明，已知风险点） |
| AI | Spring AI（OpenAI 兼容协议接 DashScope） | 2.1.0 |
| 向量库 | Milvus（服务端 / Java SDK） | 2.4.17 / 2.6.28 |
| 数据访问 | 原生 MyBatis（**禁止** MyBatis-Plus） | 4.1.0 |
| 数据库 | MySQL | 8.4.13 |
| 数据库迁移 | Flyway（全连库模块标配，独立历史表 `flyway_schema_history_<module>`，表归属 SSOT） | Boot BOM 管理 |
| 缓存 | Redis | 7.4 |
| 配置/注册 | Nacos | 3.1.1 |
| 消息 | RocketMQ | 5.3.4 |
| 检索 | Elasticsearch | 9.4.2 |
| 前端 | Vue 3 + Vite + Element Plus + Pinia | 3.5.x / 8.0.x / 2.13.7 / 3.0.x |
| 部署 | Docker Compose | — |

## Agent 使用要点

- 依赖版本只允许在根 `pom.xml` 的 `properties` / `dependencyManagement` 收口；多模块工程（common / api / gateway），子模块不写版本。
- 测试：JUnit 5 + Mockito + JaCoCo（`verify` 生效，覆盖率下限 1%）。
- 架构红线：ArchUnit；SBOM：CycloneDX。
- 接口文档：springdoc/knife4j 保留但默认关闭，网关不保留 `/v3/api-docs`、`/doc.html`。
- 可观测性：`spring-boot-starter-actuator` + `micrometer-registry-prometheus`，抓取路径 `/actuator/prometheus`。
- 工程形态：多模块微服务（2026-11-21 起，ADV-13）；根 POM 聚合 `common`、`api/*`、`gateway/admin-gateway`（含 `kb-service` 8092、`ai-gateway-service` 8093、`ai-agent-service` 8094、`ontology-service` 8095），Sonar 按模块路径扫描，启动类为各模块 `*Application` 类。
