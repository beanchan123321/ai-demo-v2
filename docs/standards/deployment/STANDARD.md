---
id: STD-DEPLOYMENT
status: APPROVED
content_status: COMPLETE
version: 1.0.4
owner: devops_engineer
---

# 部署运维领域总则

## 1. 目的和适用范围

Docker Compose / 本地构建运行 / 监控。此总则提供跨条款应用顺序，具体执行以同领域独立规范为准；本版已由Bean明确批准并生效，批准记录见 docs/agents/approvals/ADV-12-approved.json；既有正式规则继续适用。

### 细则速查路由表

| 适用场景 | 必读细则路径 | 核心关注点 |
| --- | --- | --- |
| 发布与回滚 | `docs/standards/deployment/deployment.md` | 环境制品摘要与生产授权 |
| Docker 构建 | `docs/standards/deployment/docker.md` | 上下文最小与非root运行 |
| 环境配置管理 | `docs/standards/deployment/environment-config.md` | 变量登记敏感值与fail-fast |
| 监控指标 | `docs/standards/deployment/monitoring-logging.md` | Prometheus 指标与抓取核验 |
| 备份恢复 | `docs/standards/deployment/backup-restore.md` | RPO/RTO 与可恢复性验证 |
| 可观测运维 | `docs/standards/deployment/observability-operations.md` | 三类日志贯通与审计排障 |

## 2. 适用技术栈与事实源

根pom.xml、package.json、AGENTS.md与docs/quality/DECISIONS.md是当前唯一技术栈基线入口；工程现状以 AGENTS.md 技术栈基线为准（多模块微服务 + web/apps/* 前端工作区，Spring Boot 4.2.0）。外部来源本轮无法访问的事实注明未核验，见../SOURCES.md。

## 3. 设计原则

按风险选择适用规则；通用执行流程见 agents/CONTRACT.md；规范拥有权不自动授予业务写权。

## 4. 强制执行细则

| 规则 | 要求 | 复核 |
| --- | --- | --- |
| SPEC-DOCKER-01 | 构建上下文最小且.dockerignore排除凭证/仓库/产物冗余 | 实际context无敏感文件 |
| SPEC-DOCKER-02 | 基础镜像来源可信、版本可追溯；digest锁定作为待审改进，当前mutable tag列缺口 | 记录tag/digest与更新策略 |
| SPEC-DEPLOYMENT-01 | 明确环境、目标、制品摘要、变更窗口和负责人，生产执行须用户明确授权 | 目标与批准一致 |
| SPEC-DEPLOYMENT-02 | 部署前检查依赖、端口、磁盘、配置、备份和工具可用 | 预检逐项状态 |
| SPEC-ENVIRONMENT-CONFIG-01 | 版本以项目事实源和实际命令核验，记录PATH/JAVA_HOME等不同来源 | 有效执行路径与版本可查 |
| SPEC-ENVIRONMENT-CONFIG-02 | 每项配置定义名称、用途、类型、默认、必填、敏感性和环境差异 | 缺配置可定位 |
| SPEC-MONITORING-LOGGING-01 | 指标围绕请求量、错误率、延迟、资源与外部依赖，标签低基数 | 不把userId/docId作为无限标签 |
| SPEC-MONITORING-LOGGING-02 | /actuator/prometheus实际返回指标，health与可用性边界明确 | HTTP及指标样本验证 |
| SPEC-BACKUP-RESTORE-01 | 定义数据源、副本、依赖与一致性时间点，索引可重建性需验证 | 所有关键数据有备份/重建归属 |
| SPEC-BACKUP-RESTORE-02 | RPO/RTO由业务批准，示例数字不直接成为生产承诺 | 有批准来源和测量定义 |

## 5. 推荐实施顺序与依赖

任务包读取与执行流程见 agents/CONTRACT.md 与 docs/references/task-contract.md；开工前固定范围、版本、环境、责任和AC。

独立细则：

- [Docker 规范](docker.md)：8条规则，devops_engineer，deployment-verification
- [部署规范](deployment.md)：8条规则，devops_engineer，deployment-verification
- [环境配置规范](environment-config.md)：8条规则，devops_engineer，deployment-verification
- [监控日志规范](monitoring-logging.md)：8条规则，devops_engineer，deployment-verification
- [备份恢复规范](backup-restore.md)：8条规则，devops_engineer，deployment-verification

## 6. 禁止事项与例外

质量红线与例外登记以 AGENTS.md 与 docs/quality/DECISIONS.md 为准；不得以空输入、零用例或配置存在替代业务完成，不降正式门槛。

## 7. 实施示例与失败例

正常：明确 JDK 的 java -jar 运行本地骨架，检查 /actuator/health=200/UP、/actuator/prometheus 可用。

反例：只建立文档或报告“完成”却无输入、实现文件、实际命令与失败证据；这不能满足本领域验收。

## 8. 工具、验证和证据

java-verify、镜像构建或本地 jar 运行、健康/指标和回滚说明；无 Compose 文件不假装 config 通过。。调用方法、版本探测、许可证和失败语义见../../../agents/tools/README.md及../../../docs/references/commands.md；工具不可用标BLOCKED，不虚构命令。

交付证据字段统一见 docs/references/task-contract.md；规则ID→AC→原始报告、工具退出码与未执行依据不可缺。

## 9. 版本和变更记录

总则版本历史见 docs/standards/LIFECYCLE.md；本节只保留当前生效版本与批准链入口。


