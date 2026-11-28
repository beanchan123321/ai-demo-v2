# monitor-service 技术架构（CURRENT）

状态：与代码实态一致（2026-11-29 核对）。追踪：ADV-147（本文档建档）、ADV-116~119（monitor_rule 清理等技术债）、ADV-141（拆库 monitor_db）、ADV-142（Flyway）。决策依据：ADR-005。

## 1. 服务定位与模块边界

企业智能中枢「智能监控」域独立微服务：监控规则、告警通道、告警事件、通知历史、执行日志、系统指标上报、MCP 通知与数据集引用登记。包结构 `com.aidemo.api.monitor`（config/consumer/controller/dto/entity/mapper/service/support）；Controller 只做入参装配，数据边界统一走 Mapper（7 个 XML 配置 `mapper/*.xml`）+ MySQL。 RocketMQ 消费者（consumer 包）承接告警事件与日志汇聚投递。

## 2. 接口契约

网关路由：`lb://monitor-service`，谓词 `Path=/api/monitor/**`。Controller 共 8 个、端点合计 30（代码核对 2026-11-29）：

| Controller | 基路径 | 端点数 | 说明 |
| --- | --- | --- | --- |
| MonitorRuleController | /api/monitor/rule | 8 | 监控规则 CRUD 与启停 |
| AlertChannelController | /api/monitor/channel | 7 | 通知渠道配置 |
| AlertEventController | /api/monitor/alert-event | 8 | 告警事件查询与处置 |
| NotificationHistoryController | /api/monitor/history | 2 | 通知发送历史 |
| MonitorLogController | /api/monitor/log | 1 | 执行记录查询 |
| MetricReportController | /api/monitor/metric | 1 | 系统指标上报 |
| McpNotificationController | /api/monitor/mcp/notification | 2 | MCP 通知接入 |
| DatasetRefController | /api/monitor/refs | 1 | 数据集引用登记 |

## 3. 数据模型

独立库 `monitor_db`（ops/mysql/init/05-monitor.sql，ADV-141 拆库），业务表 7 张：`monitor_rule / monitor_alert_channel / monitor_notification_history / monitor_log / monitor_alert_event / monitor_system_metric / sys_scheduler_job_slot`，另含模块专属 Flyway 历史表 `flyway_schema_history_monitor`（ADV-142，存量全部 baseline V1，首个增量从 V2 起编号）。列定义以 `docs/architecture/data/DICTIONARY.md` 监控域为准；迁移目录 `src/main/resources/db/migration/` 当前仅 README 基线占位，严禁在非归属模块改这些表。

## 4. 配置要点

端口 `${SERVER_PORT:8091}`（与 v2 调用方 data-warehouse 默认 base-url 及 V1 Nacos 口径一致）；运行配置由 Nacos 承载（`monitor-service.yaml` + `nacos-common.yaml`），本地保留最小引导：数据源 `${MYSQL_HOST}/${MYSQL_PORT}/monitor_db`，账号 `${MYSQL_USER:ai_user_monitor}`（凭据走环境变量）；Redis 超时 5000ms；RocketMQ `enabled=true`、producer group `monitor-notification-group`（模板/生产者 Bean 由 RocketMQConfig 手动创建）；email 仅作 SMTP 兜底（真实凭据以发送渠道库配置为准）；`monitor.scheduler.*` 调度参数。日志级别等运行项一律 Nacos 承载。

## 5. 依赖与失败边界

| 依赖 | 用途 | 失败边界 |
| --- | --- | --- |
| MySQL monitor_db | 规则/告警/日志主数据 | 连接失败启动失败（此前缺 config import 曾致 26 环境全接口 500，已修复） |
| RocketMQ | 站内信投递 + 系统告警消费 | name-server 不可用时生产者启动失败（本地联调需可用 nameserver，与 V1 口径一致） |
| Redis | 缓存/任务槽 | 超时 5s，失败降级直查 |
| SMTP 渠道 | 邮件告警兜底 | 真实凭据以库配置为准，配置缺失走渠道失败记录 |

## 6. 部署

compose 服务名 `monitor-service`（profile data-stack，镜像 ai-v2/monitor-service:local，Dockerfile ops/docker/Dockerfile.monitor-service）；健康检查走 actuator；mybatis 开启一级缓存、log-impl 脱敏。

## 7. 前端映射

微应用 `web/apps/monitor`，路由 5 页：monitor/rule（监控规则管理）、monitor/channel（通知渠道配置）、monitor/alert-event（告警管理）、monitor/history（通知历史）、monitor/log（监控执行记录）；权限码 monitor:rule/channel/alert-event:view 对齐 sys_menu 种子。

## 8. 版本记录

| 版本 | 日期 | 说明 | 责任人 | 批准来源 |
| --- | --- | --- | --- | --- |
| v1.0 | 2026-11-29 | ADV-147 建档：按代码实态反推（8 Controller/30 端点/7 业务表/monitor_db 独立库）；对应拆分决策 ADR-005 | solution_architect（主控代执行） | Bean 2026-11-29「待建都要建」指令 |
