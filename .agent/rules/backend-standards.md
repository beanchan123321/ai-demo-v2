---
trigger: glob
globs: "api/**/*.java, common/**/*.java, gateway/**/*.java, **/pom.xml"
---

# 后端领域规范入口

后端 Java / Spring Boot / MyBatis / Maven 相关变更自动挂载。开工前必须通读领域总则与关键细则。

@[后端领域总则](../../docs/standards/backend/STANDARD.md)

## 同域细则索引（按需查阅）

- [Java 编码](../../docs/standards/backend/java-coding.md)
- [Spring Boot 开发](../../docs/standards/backend/spring-boot-development.md)
- [数据访问](../../docs/standards/backend/data-access.md)
- [事务](../../docs/standards/backend/transactions.md)
- [异常与日志](../../docs/standards/backend/exceptions-and-logging.md)

## 本仓强制工程红线（MyBatis XML / 操作日志 / 运行日志）

1. **MyBatis XML 存放 SQL**：严禁在 Mapper 接口中使用 `@Select`/`@Insert`/`@Update`/`@Delete` 注解编写 SQL；所有 SQL 统一存放在 `src/main/resources/mapper/*Mapper.xml`，并在 `application.yaml` 配置 `mybatis.mapper-locations: classpath*:/mapper/**/*.xml`；所有参数统一使用 `#{}`。
2. **操作日志（`user_operation_log`）必达**：所有 Controller 必须标注类级 `@OperationLog` 兜底，且**每个对外端点方法必须标注独立的方法级 `@OperationLog(module = "...", operation = "...", description = "...")`**（禁止仅依赖类级注解导致操作名笼统或描述为空）；微服务必须在 Nacos（`<service>.yaml`）配置独立的 `rocketmq.producer.group`（配合 `nacos-common.yaml` 的 `rocketmq.name-server`），确保 `OperationLogAspect` 能正常装配 `RocketMQTemplate` 并将日志投递至日志服务。
3. **运行日志（`@Slf4j` + Logback 文件落盘）编码习惯与容器闭环**：
   - **编码习惯**：所有 Service / Controller / Job / Listener 统一使用 `@Slf4j`（SLF4J + Logback），严禁使用 `System.out.println`、`e.printStackTrace()` 或静默吞异常不打日志；关键业务节点（状态流转、外部 AI/索引调用、定时补偿、降级兜底）必须输出含 `tenantId`/`traceId`/业务主键的结构化日志；分级使用 `INFO`（关键节点摘要）、`WARN`（降级/重试/业务阻断）、`ERROR`（未预期异常且必须附带异常栈 `log.error("...", id, ex)`）；严禁在日志中打印密钥、Token、密码、Prompt 原文或响应正文。
   - **落盘闭环**：所有 Java 微服务必须自带 `src/main/resources/logback-spring.xml`；容器镜像需提前创建 `/app/logs/rocketmqlogs` 并授权 `appuser`，`docker-compose.yml` 需配置 `LOG_DIR: /app/logs`、`-Drocketmq.client.logRoot=/app/logs/rocketmqlogs` 并挂载宿主机 `../logs/<service>:/app/logs`。
4. **禁止 GET 传参防泄露**：所有业务查询、分页检索、统计看板与操作接口一律使用 `POST` + JSON Body 传参，严禁使用 `GET` 在 URL 查询串中暴露业务 ID、租户、检索词或筛选条件。
