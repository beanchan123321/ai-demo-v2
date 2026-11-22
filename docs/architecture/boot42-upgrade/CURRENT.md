# Spring Boot 4.2 升级记录

状态：升级与回归验证全部完成（2026-11-22）。追踪：LOCAL-ADV-BOOT42-DOC（本任务）、ADV-104（升级主任务）、ADV-107（文档同步，已完成）。

## 1. 版本矩阵（事实源：根 pom.xml，2026-11-22 核对一致）

| 项 | 旧 | 新 |
| --- | --- | --- |
| Spring Boot | 4.1.2 | 4.2.0（2026-11-19 GA） |
| Spring Cloud | 2025.1.2 | 2026.0.0 |
| Spring Cloud Alibaba | 2025.1.0.0 | 2025.1.0.0（不变；无 Boot 4.2 官方适配声明，为已知风险点） |
| Spring AI | 2.0.0 | 2.1.0 |
| Milvus Java SDK | 2.5.8 | 2.6.28 |
| MyBatis spring-boot starter | 4.0.1 | 4.1.0 |
| RocketMQ spring starter | 2.3.2 | 2.3.6 |
| jjwt | 0.12.6 | 0.13.0 |
| springdoc-openapi | 3.0.0 | 3.2.1 |
| swagger-annotations | 2.2.38 | 2.2.56 |
| fastjson2 | 2.0.53 | 2.0.66 |
| bcprov | 1.86 | 1.87 |
| testcontainers | 1.21.4 | 2.0.5 |
| jacoco | 0.8.13 | 0.8.16 |
| cyclonedx-maven-plugin | 2.9.1 | 2.9.3 |
| Jackson | 2.22.4 显式 pin | 删除 pin：JSON 统一 tools.jackson 3.1.8（Boot 4.2 BOM 自管）；com.fasterxml 2.x 传递依赖回落 Boot 自管 2.21.8 |
| grpc-netty | 模块硬编码 | 1.85.1 收口进根 POM dependencyManagement |
| commons-compress | 1.24.0（EasyExcel/POI 传递） | 1.28.0 收口进根 POM dependencyManagement |

不变项：JDK 25、knife4j 4.5.0、archunit 1.5.1、Spring Cloud Alibaba 2025.1.0.0、Milvus 服务端 2.4.17、MySQL 8.4.8、Redis 7.4、Nacos 3.1.1、RocketMQ 服务端 5.3.4、Elasticsearch 9.4.2。

## 2. 变更点

- JSON 统一 Jackson 3：各服务 `Jackson3Config` 使用 tools.jackson 3.x；不再保留 com.fasterxml 显式版本 pin，2.x 仅为 spring-ai / springdoc 等传递依赖，版本由 Boot 4.2 BOM 管理。
- 依赖收口：grpc-netty、commons-compress 由模块硬编码升级收口进根 POM `dependencyManagement`，子模块不写版本。
- SCA 2025.1.0.0 与 Boot 4.2 的官方兼容性无适配声明，为本次升级最大兼容风险点（根 POM 注释与 docs/standards/architecture/technology-selection.md 均已标注）。

## 3. Jackson 3 收口决策

决策：删除 Jackson 2.22.4 显式 pin，JSON 统一 Jackson 3.x（tools.jackson 3.1.8），com.fasterxml 2.x 传递依赖回落 Boot 自管。理由：单一事实源，避免 2.x/3.x 双版本漂移；Boot 4.2 BOM 对 3.x 的托管为官方口径。影响面：`Jackson3Config`、fastjson2（独立库，不受影响）、jjwt-jackson（其 jackson 依赖经 BOM 回落 2.21.8）。

## 4. 验证状态

### 4.1 mvn verify 全量回归（2026-11-22 12:01 完成，总耗时 24:05，证据 .artifacts/boot42-verify.log）

- BUILD SUCCESS：8 个 reactor 模块全部 SUCCESS；379 个测试全绿（0 失败 0 跳过），含 Testcontainers 2.0.5 真实集成测试（认证全链路 8 个、操作日志全链路 6 个）。
- 质量门禁：jacoco 0.8.16 五个有代码模块全部 "All coverage checks have been met"；archunit ArchitectureTest 通过；cyclonedx 2.9.3 生成 16 份 BOM（8 模块 × JSON+XML）。
- 执行期修复 2 处 POM 坐标：testcontainers 2.x 构件改名，junit-jupiter → testcontainers-junit-jupiter（admin-api/admin-auth/admin-log）、mysql → testcontainers-mysql（admin-log）。无 Java 代码改动。

### 4.2 依赖树实证（证据 .artifacts/boot42-deptree.txt / boot42-deptree-sca.txt）

关键解析版本与口径一致、无漂移：Boot 4.2.0、Spring Framework 7.1.0、Spring Security 7.2.0、tools.jackson 3.1.8（Boot 自管）、com.fasterxml 2.21.8（Boot 自管）、nacos-client 3.1.1（SCA 带入）、mybatis 3.5.19 / mybatis-spring 4.1.0、mysql-connector-j 26.10.0（新日历版本线）、jjwt 0.13.0、rocketmq-spring 2.3.6。

### 4.3 SCA 运行冒烟（2026-11-22 12:15 完成，证据 .artifacts/admin-api-smoke.log / gateway-smoke.log）

- 本地四中间件（Nacos 8848 / MySQL 3306 / Redis 6379 / RocketMQ 9876）可用；admin-api 启动 14.8s 注册 Nacos 成功，admin-gateway 启动 24.0s 注册成功；经网关请求 /api/admin/captcha/new 返回 401（鉴权链生效，链路通）。
- 集成事实（SCA 2025.1.0.0 + Boot 4.2）：config 侧凭据前缀从 spring.cloud.nacos.* 迁移为 spring.nacos.*（NacosPropertiesPrefixer 默认值），discovery 侧仍用 spring.cloud.nacos.discovery.*；NACOS_USERNAME/PASSWORD 环境变量在新版不生效，部署口径需按新前缀注入。

### 4.4 文档一致性

根 POM 属性与第 1 节逐项一致；docs/standards 76 份规范文件与 AGENTS.md、references/tech-stack.md 的版本基线已同步（`py -3 .agents/tools/verify_agents.py` 改动前后均 PASS，1737 checks / failed 0）。

## 5. 待办

- ~~mvn verify 回归结果补录~~ 已完成（见 4.1-4.3）。
- ~~deps-baseline.csv 重生成~~ 由主控按 CycloneDX 聚合 BOM 重生成中（生成器口径变更：源从 v1 时代全量树切换为当前多模块聚合 SBOM，含组件数变化，详见 docs/security/README.md）。
- Notion 远端同步 NOT_RUN（未授权触发）。
