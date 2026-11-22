# data-warehouse 技术开发文档

> 版本：v1.0（2026-11-22） · 文档性质：技术开发文档 · 面向后端开发 · 准确性优先。
> 能力锚点：企业智能中枢六大能力中的「数据治理」与「数据分析」；发布 API 为「AI 决策」「智能监控」提供数据底座。
> 关联迭代：ONES ai-demo-v2「V1.0」迭代。
> 实施状态声明：data-warehouse 服务模块已于 2026-11-22 随 DW/BI 迁移批次入库 v2 仓库（api/data-warehouse，10 Controller，与 v1 同构迁移，test-compile 通过）；本文接口与配置清单以 v1 盘点为基准，v2 为同构承接，个别差异以 v2 代码为准。功能验收按 docs/product/DATA-PLATFORM-PRD-V1.0.md 验收标准执行，文档存在不等于验收通过。
> 事实源：v1 仓库代码盘点（2026-11-22）+ docs/architecture/data-warehouse-and-bi.md（迁移技术方案，技术纪律承接口径）。数据表字段说明引用 docs/architecture/data/DICTIONARY.md（dw/bi 静态维护段），本文不复制字段定义。

## 1. 模块概述

data-warehouse 是数据管理平面服务，负责数据源接入、数据集定义与管理、SeaTunnel 同步任务编排、Doris 物化表刷新，以及数据集发布为对外 API。数据经 SeaTunnel CDC/批量从业务库进入 Apache Doris（ods/dwd/dws/mat 四层），本服务对数据集做统一元数据管理与查询出口；BI 看板/图表/分享等分析呈现能力由 data-bi 服务承载（路由 /api/bi/**，不在本文范围）。服务经 admin-gateway 暴露：网关路由 /api/warehouse/** → lb://data-warehouse。

| 项 | 值 | 证据 |
| --- | --- | --- |
| 服务名 | spring.application.name=data-warehouse | v1 参考（只读）api/data-warehouse/src/main/resources/application.yaml |
| 服务端口 | 9087（v2 沿用该端口口径，实施时以部署配置为准） | 同上 server.port |
| 网关路由 | /api/warehouse/** → lb://data-warehouse | v1 参考（只读）nacos-config/admin-gateway.yaml |
| 启动类 | com.aidemo.api.warehouse.DataWarehouseApplication（@SpringBootApplication 扫描 com.aidemo.api.warehouse + com.aidemo.common；@EnableDiscoveryClient、@MapperScan("com.aidemo.api.warehouse.mapper")、@EnableScheduling） | v1 参考（只读）api/data-warehouse/src/main/java/com/aidemo/api/warehouse/DataWarehouseApplication.java |
| 包名 | com.aidemo.api.warehouse（controller/service/mapper/entity/vo/config/provider/seatunnel/client/support/tools/util 子包） | v1 参考（只读）目录树 |
| 业务库 | MySQL data_warehouse（v1 为单库 13 张 dw_* 表） | v1 参考（只读）application.yaml、docs/architecture/data/DICTIONARY.md |

## 2. 架构与依赖

技术栈基线：JDK 25 / Spring Boot 4.2.0 / Spring Cloud 2026.0.0（根 pom.xml 唯一事实源）；数据访问原生 MyBatis；中间件版本以根 AGENTS.md「技术栈基线」为准，本文不另设第二口径。

### 2.1 分层结构

请求链路：admin-gateway（JWT 鉴权 + 身份头注入）→ Controller（VO 校验 + @OperationLog 审计）→ Service(+Impl)（业务逻辑、归属/引用校验）→ 双数据访问面：MySQL（MyBatis XML，业务元数据）与 Doris（专用连接池，数据集查询/物化）。SeaTunnel 经 REST API 提交/接管同步作业，不直连引擎内部状态。

| 层/包 | 职责 |
| --- | --- |
| controller | 10 个 Controller / 78 个端点（见 §3） |
| service / service.impl | 数据源、数据集、字段、JOIN、同步任务（含调度器与集群锁）、SeaTunnel 作业、物化刷新、图表查询、发布 API、AI 数据查询等业务实现 |
| provider | 多引擎数据源适配：MysqlProvider / PostgreSQLProvider / DorisProvider / ApiProvider（OkHttp）+ ProviderFactory、JdbcUrlSanitizer、SshTunnelManager、SqlErrorTranslator |
| seatunnel | SeaTunnelJobManager（REST 作业管理）+ CdcSyncJobBuilder / EtlTransformJobBuilder（HOCON 作业配置生成） |
| mapper + resources/mapper/*.xml | MyBatis 接口 + XML SQL（表映射由 XML 承载，实体无 @TableName） |
| entity / vo | dw_* 表 POJO 与请求/响应 VO（查询规格 Spec 族） |
| config | DorisConfig / SeaTunnelConfig / DorisStreamLoadProperties、DatasourceConfigCipher（SM4）与 TypeHandler、PublishedApiTokenCodec、CdcRestartExecutorConfig、NacosWhitelistListener、RocketMQConfig 等 |
| client | DataBiClient / MonitorRefClient（服务间引用统计，带内部令牌头） |
| support / tools / util | DatasourceAccessGuard（SSRF 守卫）、BiSqlValidator + SqlColumnExtractor、DB 修复与密钥重加密运维工具 |

### 2.2 依赖服务与中间件

| 中间件 | 用途 | 关键证据 |
| --- | --- | --- |
| MySQL（库 data_warehouse） | 数据源/数据集/同步任务/物化配置/发布 API 等业务元数据读写 | v1 参考（只读）application.yaml、resources/mapper/*.xml |
| Apache Doris | OLAP 分析库：ods/dwd/dws/mat 分层数据落地，数据集预览/图表查询/物化刷新（JDBC + Stream Load 双通道） | v1 参考（只读）application.yaml warehouse.doris、DorisConfig.java |
| SeaTunnel | CDC + 批量同步引擎（REST 端口 5801，作业提交/停止/重启） | v1 参考（只读）application.yaml warehouse.seatunnel、SeaTunnelJobManager.java |
| Nacos | 注册中心 + 配置中心（spring.config.import: data-warehouse.yaml + nacos-common.yaml，optional 导入，本地兜底） | v1 参考（只读）application.yaml |
| Redis | 缓存（datasetMetaCache 等数据集元数据缓存；spring.cache type=redis） | v1 参考（只读）nacos-config/data-warehouse.yaml |
| RocketMQ | 审计 Producer（data-warehouse-producer，配合 common @OperationLog 切面投递操作日志） | v1 参考（只读）application.yaml、RocketMQConfig.java |
| data-bi 服务 | 数据集被看板/图表引用关系统计（HTTP，base-url 可配，data-bi 未启动时降级为空） | v1 参考（只读）application.yaml warehouse.bi、DataBiClient.java |
| monitor-service 服务 | 监控规则/AI 报告任务对数据集的引用统计（HTTP） | v1 参考（只读）application.yaml warehouse.monitor、MonitorRefClient.java |

### 2.3 关键依赖组件

| 组件 | 用途 |
| --- | --- |
| JSqlParser + BiSqlValidator | SQL 数据集只读校验（仅 SELECT，阻断 DDL/DML）与列提取 |
| Druid | 动态多数据源连接池（按数据源实例建池，超时/池尺寸可配） |
| JSch（mwiede 版） | SSH 隧道数据源接入（SshTunnelManager） |
| OkHttp + JsonPath + Caffeine | API 类型数据源请求、数据提取与 OAuth2 Token 有界缓存 |
| EasyExcel | Excel/CSV 导入造源与数据集导出 |
| Spring AI（OpenAI 兼容） | 数据集 AI 摘要/字段元数据/查询推荐的配置生成（DashScope 接入，见 §8） |
| Actuator + Micrometer | health/info/prometheus 端点与同步指标上报（WarehouseMetricReporter） |

## 3. 接口清单（10 Controller / 78 端点）

鉴权总口径：管理端点全部需登录（网关 JWT 鉴权 + X-User-Id 身份头，v1 未接按钮码二次校验体系）；发布 API 开放端点走令牌自鉴权（见 §7），属网关白名单豁免。审计口径：写操作与高危查询挂 @OperationLog（RocketMQ 投递），匿名 open 端点不记审计（无用户身份）。

### 3.1 DatasourceController（/api/warehouse/datasource，数据源管理，17 个）

| 方法 | 路径 | 功能 | 权限要求 |
| --- | --- | --- | --- |
| GET | /api/warehouse/datasource/list | 分页查询数据源 | 需登录 |
| POST | /api/warehouse/datasource/base | 数据源基础详情（不含凭据） | 需登录 |
| POST | /api/warehouse/datasource/detail | 数据源详情（元信息 + 引用数据集清单） | 需登录 |
| POST | /api/warehouse/datasource/copy | 复制数据源配置生成副本 | 需登录 |
| POST | /api/warehouse/datasource/add | 新增数据源（凭据 SM4 加密落库） | 需登录 |
| POST | /api/warehouse/datasource/update | 编辑数据源 | 需登录 |
| POST | /api/warehouse/datasource/delete | 删除数据源（被数据集引用时拒绝） | 需登录 |
| POST | /api/warehouse/datasource/api-test-all | API 数据源批量测试链接 | 需登录 |
| POST | /api/warehouse/datasource/api-structure | API 数据源数据结构查看 | 需登录 |
| POST | /api/warehouse/datasource/api-refresh | API 数据源立即刷新（全量物化 Doris） | 需登录 |
| POST | /api/warehouse/datasource/validate | 测试连接（表单未保存） | 需登录 |
| POST | /api/warehouse/datasource/validate/saved | 测试连接（已保存） | 需登录 |
| POST | /api/warehouse/datasource/tables | 获取数据源下的表列表 | 需登录 |
| POST | /api/warehouse/datasource/tableFields | 获取表字段列表 | 需登录 |
| GET | /api/warehouse/datasource/import-template | 下载 Excel 导入模板 | 需登录 |
| POST | /api/warehouse/datasource/import-excel | 导入 Excel/CSV 文件作为数据源 | 需登录 |
| GET | /api/warehouse/datasource/types | 支持的数据源类型 | 需登录 |

### 3.2 DatasetController（/api/warehouse/dataset，数据集管理，16 个）

| 方法 | 路径 | 功能 | 权限要求 |
| --- | --- | --- | --- |
| POST | /api/warehouse/dataset/list | 分页查询数据集 | 需登录 |
| POST | /api/warehouse/dataset/detail | 数据集详情 | 需登录 |
| POST | /api/warehouse/dataset/listByGroup | 分组下数据集列表 | 需登录 |
| POST | /api/warehouse/dataset/save | 创建数据集（db/sql/api 三型，自动提取字段） | 需登录 |
| POST | /api/warehouse/dataset/update | 编辑数据集 | 需登录 |
| POST | /api/warehouse/dataset/fields/copy | 复制字段为引用字段（extField=2，查询时解引用） | 需登录 |
| POST | /api/warehouse/dataset/refs | 数据集引用关系（panels=引用大屏，publishedApi=已发布接口；跨服务统计） | 需登录 |
| POST | /api/warehouse/dataset/delete | 删除数据集及字段（引用保护） | 需登录 |
| POST | /api/warehouse/dataset/preview | 数据预览（走 Doris/源库连接池） | 需登录 |
| POST | /api/warehouse/dataset/export | 导出数据集预览为 Excel | 需登录 |
| POST | /api/warehouse/dataset/fields/calc/save | 保存计算字段 | 需登录 |
| POST | /api/warehouse/dataset/fields/calc/validate | 试算计算字段表达式 | 需登录 |
| POST | /api/warehouse/dataset/fields | 获取数据集字段列表 | 需登录 |
| POST | /api/warehouse/dataset/fields/batchEdit | 批量编辑字段（维度/度量/启用） | 需登录 |
| POST | /api/warehouse/dataset/fields/delete | 删除数据集字段 | 需登录 |
| POST | /api/warehouse/dataset/syncToDoris | 同步数据集到 Doris（建表，为 CDC 同步铺路） | 需登录 |

### 3.3 DatasetGroupController（/api/warehouse/dataset/group，数据集分组，4 个）

| 方法 | 路径 | 功能 | 权限要求 |
| --- | --- | --- | --- |
| GET | /api/warehouse/dataset/group/tree | 获取数据集分组树 | 需登录 |
| POST | /api/warehouse/dataset/group/save | 新增数据集分组 | 需登录 |
| POST | /api/warehouse/dataset/group/update | 编辑数据集分组 | 需登录 |
| POST | /api/warehouse/dataset/group/delete | 删除数据集分组 | 需登录 |

### 3.4 ChartDataController（/api/warehouse/chart，图表数据查询，2 个）

| 方法 | 路径 | 功能 | 权限要求 |
| --- | --- | --- | --- |
| POST | /api/warehouse/chart/user-context | 获取当前用户数据上下文（行级权限口径输入） | 需登录 |
| POST | /api/warehouse/chart/data | 执行图表数据查询（供 data-bi 图表取数） | 需登录 |

### 3.5 MaterializedTableController（/api/warehouse/materialized，物化表管理，7 个）

| 方法 | 路径 | 功能 | 权限要求 |
| --- | --- | --- | --- |
| POST | /api/warehouse/materialized/refresh-all | 刷新全部物化表 | 需登录 |
| POST | /api/warehouse/materialized/refresh | 刷新单张物化表 | 需登录 |
| GET | /api/warehouse/materialized/config/list | 查询全部物化表配置 | 需登录 |
| POST | /api/warehouse/materialized/config/detail | 查询物化表配置详情 | 需登录 |
| POST | /api/warehouse/materialized/config/add | 新增物化表配置 | 需登录 |
| POST | /api/warehouse/materialized/config/update | 修改物化表配置 | 需登录 |
| POST | /api/warehouse/materialized/config/delete | 删除物化表配置 | 需登录 |

### 3.6 SyncTaskController（/api/warehouse/sync，同步任务，10 个）

| 方法 | 路径 | 功能 | 权限要求 |
| --- | --- | --- | --- |
| GET | /api/warehouse/sync/list | 分页查询同步任务 | 需登录 |
| POST | /api/warehouse/sync/detail | 同步任务详情 | 需登录 |
| POST | /api/warehouse/sync/create | 创建同步任务（cdc/batch） | 需登录 |
| POST | /api/warehouse/sync/update | 修改同步任务 | 需登录 |
| POST | /api/warehouse/sync/start | 启动同步 | 需登录 |
| POST | /api/warehouse/sync/stop | 停止同步 | 需登录 |
| POST | /api/warehouse/sync/delete | 删除同步任务 | 需登录 |
| POST | /api/warehouse/sync/restart-all-cdc | 提交 CDC 批量重启任务（异步批次） | 需登录 |
| POST | /api/warehouse/sync/restart-all-cdc/status | 查询 CDC 批量重启进度 | 需登录 |
| POST | /api/warehouse/sync/status | 查询同步任务实时状态（进度/行数/错误） | 需登录 |

### 3.7 SeaTunnelJobController（/api/warehouse/seatunnel，SeaTunnel 作业，4 个）

| 方法 | 路径 | 功能 | 权限要求 |
| --- | --- | --- | --- |
| GET | /api/warehouse/seatunnel/jobs | 作业列表 | 需登录 |
| POST | /api/warehouse/seatunnel/jobs/detail | 作业详情 | 需登录 |
| POST | /api/warehouse/seatunnel/jobs/stop | 停止作业 | 需登录 |
| POST | /api/warehouse/seatunnel/jobs/restart | 重启作业 | 需登录 |

### 3.8 PublishedApiController（/api/warehouse/publish-api，发布 API 管理，6 个）

| 方法 | 路径 | 功能 | 权限要求 |
| --- | --- | --- | --- |
| POST | /api/warehouse/publish-api | 发布数据集为对外 API（返回令牌，明文仅一次） | 需登录 |
| POST | /api/warehouse/publish-api/by-dataset | 查询数据集已发布的接口 | 需登录 |
| POST | /api/warehouse/publish-api/update | 更新接口（名称/描述/启用停用） | 需登录 |
| POST | /api/warehouse/publish-api/refresh-token | 重新生成访问令牌 | 需登录 |
| POST | /api/warehouse/publish-api/delete | 删除发布接口 | 需登录 |
| GET | /api/warehouse/publish-api/open | 开放访问端点（api_code + 令牌自鉴权） | 免登录（网关白名单） |

### 3.9 OpenApiController（/api/warehouse/open，开放数据获取，2 个）

| 方法 | 路径 | 功能 | 权限要求 |
| --- | --- | --- | --- |
| GET | /api/warehouse/open/open | 按令牌获取数据集数据 | 免登录（令牌自鉴权） |
| GET | /api/warehouse/open/{code} | 按令牌获取数据集数据（兼容旧路径，已标 deprecated） | 免登录（令牌自鉴权） |

### 3.10 AiDataQueryController（/api/warehouse/ai，AI 数据查询，10 个）

| 方法 | 路径 | 功能 | 权限要求 |
| --- | --- | --- | --- |
| POST | /api/warehouse/ai/query | 统一数据查询（分页/过滤/裁剪/排序/聚合/TopN/分组/时间窗口/抽样/游标/摘要/执行计划） | 需登录 |
| GET | /api/warehouse/ai/datasets | 获取数据集清单 | 需登录 |
| POST | /api/warehouse/ai/datasets/fields | 获取数据集字段定义 | 需登录 |
| POST | /api/warehouse/ai/digest | 获取数据摘要（Data Digest） | 需登录 |
| POST | /api/warehouse/ai/schema | 获取字段扩展元数据（Schema Discovery） | 需登录 |
| POST | /api/warehouse/ai/recommend | 获取查询推荐（Recommendation） | 需登录 |
| POST | /api/warehouse/ai/digest/save | 保存数据摘要 | 需登录 |
| POST | /api/warehouse/ai/schema/save | 保存字段扩展元数据（批量覆盖） | 需登录 |
| POST | /api/warehouse/ai/recommend/save | 保存查询推荐 | 需登录 |
| POST | /api/warehouse/ai/generate-config | AI 生成数据集配置（摘要 + 字段元数据 + 查询推荐） | 需登录 |

端点合计：78（数据源 17 + 数据集 16 + 分组 4 + 图表数据 2 + 物化表 7 + 同步任务 10 + SeaTunnel 作业 4 + 发布 API 6 + 开放获取 2 + AI 数据查询 10）。

## 4. 数据模型

业务元数据落在 MySQL data_warehouse 库（v1 为 13 张 dw_* 表：数据源 1、数据集族 8、发布 API 1、物化配置 1、SeaTunnel 作业 1、同步任务 2）。字段定义、引用关系与数据分级统一见 docs/architecture/data/DICTIONARY.md「数据仓与 BI 域字典（静态维护段）」，本文不复制表结构。

核心对象走向：

- dw_datasource（数据源配置，连接信息 JSON 加密存储）→ dw_dataset_table（db/sql/api 三型数据集，doris_sync/doris_table 绑定 Doris 物化表）→ dw_dataset_field / dw_dataset_field_meta / dw_dataset_digest / dw_dataset_recommend / dw_dataset_join（字段、扩展元数据、AI 摘要、查询推荐、JOIN 配置）。
- dw_sync_task（同步任务：CDC/批量、水位线、seatunnel_job_id 登记）→ dw_seatunnel_job（作业执行记录与 metrics）→ dw_sync_restart_batch（CDC 批量重启批次进度，多实例共享）。
- dw_materialized_table（Doris 物化刷新配置：refresh_sql、refresh_interval）与 dw_published_api（发布 API：api_code、token_hash/token_salt 加盐摘要存储）。
- Doris 侧的 ods_*/dwd_*/dws_*/mat_* 数据表不在 MySQL 字典登记范围，分层与命名纪律见 §5；SeaTunnel 引擎侧作业状态经 REST 读取，不落 dw_* 表。

## 5. 数仓分层与建模纪律（承 V1 DE v1.0）

凡进入 Doris 支撑 BI 的数据按四层划分，禁止 BI 图表直接跨多张源库业务表写复杂实时 JOIN（DW-01）：

| 分层 | 前缀 | 定位 | 关键约束 |
| --- | --- | --- | --- |
| ODS 贴源层 | ods_<源库>_<表名> | SeaTunnel CDC/批量落地原始镜像 | 保留原貌；字段长度按源库字符数×4 字节预留；禁止直接供前端图表查询 |
| DWD 明细层 | dwd_<业务域>_<主题> | 清洗/去重/维度补齐/脱敏明细 | 统一时间格式与枚举；按时间分区 |
| DWS 汇总层 | dws_<业务域>_<粒度> | 小时/日/部门等预聚合 | 趋势类看板优先读本层 |
| ADS/物化应用层 | mat_<场景> / ads_<看板> | 看板与发布 API 最终宽表 | 必须登记数据集元数据与血缘 |

指标治理：所有看板指标以「原子指标 + 时间周期 + 修饰词」三元组登记口径；同一指标全站复用同一数据集或同一计算 SQL，禁止各图表自写近似 SQL（DW-04）。

数据集引用统计 used_quantity 必须区分 NULL（未被引用）与 0（引用已清空）；同一物化数据集多消费者共享 datasetMetaCache 时，fetcher 不得共用 cache key（v1 cache key 冲突互踩教训）。新增数据集/物化表/CDC 任务必须登记归属与血缘（登记落数据字典，见 §4 数据层引用）。

## 6. 同步链路与运维纪律（承 V1 SYN v1.0）

### 6.1 同步任务管理纪律

- 作业 job.name 全局唯一（唯一后缀防撞）；护栏按目标表匹配活跃作业（RUNNING/CREATED/SCHEDULED/STARTING/DOING_SAVEPOINT）+ 轮询写库 CAS + 批量 restart/stop 走带锁入口；新增任务类型必须接入接管护栏，护栏 0 命中视为形同虚设（DW-07）。
- CDC initial 快照对共享存储写入敏感：启用须评估错峰压力并获用户确认（DW-08）。
- 同步链路停用按断环三步执行：停 data-warehouse → 清 SeaTunnel 作业 → sync_task 置 stopped，并做守卫零复活核验。
- 守卫判死：作业 RUNNING 但 metrics 零增长连续达阈值（v1 口径 15min）判死置 error，退避重启（v1 口径 3min×10 上限）；健康判据看 metrics 增长而非状态字段。
- CDC 批量重启走异步批次（restart-all-cdc 提交批次 ID → 批次状态接口轮询），批次进度落 dw_sync_restart_batch 多实例共享，单实例执行走 CDC CONTROL_LOCK 串行。

### 6.2 Doris 物化纪律

- 物化表统一 mat_* 命名；schema 列序与源 SELECT 严格对齐，新增列必须放 SELECT 末尾（按位置 INSERT SELECT，列错位为 v1 历史陷阱）；分区/分桶设计按 DW-03。
- Stream Load 凭据走环境变量（AIDEMO_DORIS_STREAMLOAD_USERNAME/PASSWORD），缺失时 Excel 导入相关物化拒绝执行；bi_app 账号需 ALTER_PRIV。Doris FE/BE 固定 IP 与容器重建后 repin 脚本属部署运维细节，v2 按 Docker 编排口径重新落地，不照抄 v1 静态 IP。
- 数据集预览/查询走 Doris 连接池；连接池初始化失败先查环境凭据配置。

### 6.3 SQL 数据集安全与 API 数据源代理

SQL 数据集仅允许只读 SELECT（JSqlParser + BiSqlValidator 阻断 DDL/DML 关键词），强制最大返回行数上限与 queryTimeout（DW 规范 + DE-05）；API 类型数据源经服务端代理请求并携带内部令牌头，SSRF 守卫（DatasourceAccessGuard）拦截内网地址探测，内网放行清单走 Nacos 热更新。

### 6.4 数据治理与清理纪律（承 V1 DGO v1.0）

- 分类保护矩阵：凭据类加密落库 + 出参剥离；个人信息日志掩码、展示按需脱敏；口令哈希存储（接口令牌加盐摘要）；业务审计哈希链；业务数据按域保留周期清理（DW-09/DW-10）。BI 侧分享密码 BCrypt 等呈现面口径归 data-bi 文档。
- 清理操作四步：备份 → 删除口径可复刻脚本 → 引用检查 → 计数核对；禁止无备份 DELETE（DW-10）。
- 演示/测试数据：演示整形走备份表 + 批次脚本；测试数据必须走 API 造数，禁止 DB 直插绕过业务链路；测试通道用完即停。

## 7. 发布 API（令牌鉴权）

发布链路以数据集为源，令牌自鉴权，不经网关登录态：

- 令牌发放：发布时返回明文令牌且仅此一次；库内仅存加盐摘要（token_salt + token_hash，SHA-256(salt+明文)，DW-11）。历史 token 列（明文/ENCv1）已废弃，v1 经 PublishedApiTokenMigration / PublishedApiTokenCodec 完成摘要化迁移。
- 开放端点：GET /api/warehouse/publish-api/open（api_code 定位）为网关 AuthFilter 白名单路径（token 自鉴权，前缀匹配）；开放访问失败限流按 api_code 计数，达阈值（v1 口径 10 次）锁定 lock-seconds（v1 口径 60s）。v2 落地时需与网关白名单机制同步（对应需求待决项 P-05）。
- 行列权限约束：发布 API 出参同样受数据集行列权限策略裁剪，受限列不得出现在响应中（ACC-05-04 口径）。
- API 类型数据源对接走服务端代理 + 内部令牌头（AIDEMO_INTERNAL_TOKEN）；SSRF 守卫拦截内网地址探测属预期行为。

## 8. AI/语义层集成约定（承 V1 AII v1.0）

v1 AI Agent/RAG/knowledge-base 服务已下线且不迁移；本域仅承袭与数据集 AI 能力相关的 DashScope 集成约定（AI 摘要、字段元数据、查询推荐的配置生成）：

- OpenAI 兼容端点 /compatible-mode/v1；chat 模型 v1 口径 qwen-plus（temperature 0.7、max-tokens 4096），embeddings 用 OpenAI 格式（input 数组）；向量维度与 collection 维度必须一致。
- API Key 走环境变量；占位值会以字面量调出 401 且不自动降级——无 Key 场景必须显式禁用功能（v1 缺省 disabled 时 AiConfigGenerationServiceImpl 自动降级并给出友好提示）。
- 调用设超时且不得在事务内；JVM 需 preferIPv4Stack。
- 重建/新增任何 AI 能力前过「三问准入」（模型选型/护栏/租户隔离）并经用户确认；新能力按现行架构独立模块或并入既有服务，禁止复用已下线服务库。

## 9. 配置要点

### 9.1 Nacos 配置项（data-warehouse.yaml，v1 口径）

| 配置项 | 说明 | 默认/兜底 |
| --- | --- | --- |
| warehouse.doris.* | Doris JDBC（database/max-pool-size/query-timeout） | datahub / 20 / 30s |
| warehouse.seatunnel.* | SeaTunnel REST 地址与超时 | seatunnel-master:5801，connect 10s / read 120s（Nacos） |
| warehouse.datasource.pool.* | 动态数据源 Druid 池（initial/min-idle/max-active/query-timeout） | 5/5/50/30s |
| warehouse.datasource.internal-whitelist | SSRF 内网放行清单（精确主机/网段前缀/通配，Nacos 热更新 10s 内生效） | 空=禁止所有内网 |
| warehouse.chart.* | 图表查询返回行数（default/max） | 1000 / 10000 |
| warehouse.api.* | API 数据源超时（connect/read） | 10s / 120s（Nacos） |
| warehouse.open-api.* | 发布 API 开放端点失败限流（fail-threshold/lock-seconds） | 10 次 / 60s |
| warehouse.cdc.control-enabled | CDC 控制面开关（多实例防重复管理作业；生产开启） | true |
| warehouse.materialized.refresh.enabled | 物化表定时刷新开关 | true |
| warehouse.bi.base-url / warehouse.monitor.base-url | data-bi 与 monitor-service 引用统计地址 | data-bi:9086 / monitor-service:8091 |
| aidemo.doris.streamload.* | Stream Load 凭据（独立于 JDBC 凭据；Nacos 动态刷新不可靠，改动需重启） | 环境变量注入 |
| spring.task.scheduling.pool.size | 调度线程池（物化刷新与同步状态轮询隔离，防单线程饿死） | 4 |

### 9.2 环境变量

| 变量 | 必填 | 说明 |
| --- | --- | --- |
| DATASOURCE_SECRET_KEY | 是（缺失启动失败） | 数据源凭据 SM4 加密密钥（16 字节 hex/Base64/原文）；更换后历史密文无法解密，须与本地一致（monitor-service 同密钥便于统一轮换） |
| DORIS_HOST / DORIS_PORT / DORIS_DATABASE / DORIS_USER / DORIS_PASSWORD | 是 | Doris FE JDBC 连接（v1 默认 doris-fe:9030/datahub） |
| AIDEMO_DORIS_STREAMLOAD_USERNAME / AIDEMO_DORIS_STREAMLOAD_PASSWORD | 是（物化必需） | Stream Load 凭据，与 JDBC 凭据分离（PRJ-CRY-04） |
| SEATUNNEL_HOST / SEATUNNEL_PORT | 是 | SeaTunnel REST（v1 默认 seatunnel-master:5801） |
| MYSQL_HOST / MYSQL_PORT / MYSQL_USER / MYSQL_PASSWORD | 是 | MySQL 业务库连接 |
| REDIS_HOST / REDIS_PORT / REDIS_PASSWORD | 是 | Redis 缓存连接 |
| ROCKETMQ_NAME_SERVER | 否 | RocketMQ NameServer（默认 rocketmq-namesrv:9876） |
| NACOS_SERVER_ADDR | 否 | Nacos 地址（默认 localhost:8848） |
| WAREHOUSE_CDC_CONTROL_ENABLED / WAREHOUSE_MATERIALIZED_REFRESH_ENABLED | 否 | 覆盖 CDC 控制面/物化刷新开关 |
| AI_API_KEY（SPRING_AI_OPENAI_API_KEY 兜底） | 否 | DashScope API Key；缺省 disabled 时 AI 配置生成自动降级 |
| AIDEMO_INTERNAL_TOKEN / AIDEMO_INTERNAL_AUTH_ENABLED | 是（v1 部署口径） | 服务间调用共享密钥（DataBiClient/MonitorRefClient 引用统计） |
| BI_SERVICE_URL / MONITOR_SERVICE_URL | 否 | 覆盖引用统计服务地址 |

## 10. 部署形态

v1 为 Docker Compose 微服务部署（Dockerfile-data-warehouse 构建镜像 ai-demo-data-warehouse），v2 沿用 Docker 部署口径（全微服务容器化，含 Doris FE/BE、SeaTunnel、本服务及 admin 四件套依赖中间件）：

| 项 | v1 口径 | v2 落地要求 |
| --- | --- | --- |
| 容器 | ai-data-warehouse，expose 9087，healthcheck /actuator/health，restart unless-stopped | 沿用健康检查与自愈口径 |
| 内存 | 容器 5g / JVM -Xms1g -Xmx3g（ZGC；历史 3g 容器堆触顶导致全接口间歇卡死教训） | 按部署环境重估，保留堆外余量 |
| 时区 | TZ=Asia/Shanghai 且 JVM user.timezone 一致（守卫退避时间比较错位 8 小时的历史教训） | 必须保持与 DB 一致 |
| 依赖启动顺序 | depends_on healthy：nacos / mysql / rocketmq-namesrv / doris-fe / seatunnel-master | 编排时保持就绪依赖 |
| 可观测 | Actuator health,info,prometheus（show-details=never，等保口径）+ Prometheus 抓取 | 沿用 |
| 日志 | logback 文件日志挂载宿主机 ./logs/data-warehouse | 沿用 |
| 可执行产物 | spring-boot-maven-plugin 已启用，package 产出可直接 java -jar 的 jar | 沿用 |

## 11. 实施状态与验收锚点

v2 已有 data-warehouse 模块（2026-11-22 入库，与 v1 同构迁移，test-compile 通过）；下表为 PRD 验收锚点与本文章节的映射，验收执行以 ACC 实测结论为准：

| 功能域 | 验收区间 | 对应章节 |
| --- | --- | --- |
| 数据源管理 | ACC-01-01~08 | §3.1、§6.3（SSRF/凭据） |
| 数据集与 SQL 数据集 | ACC-02-01~08 | §3.2、§5（建模）、§6.3（SQL 只读） |
| 同步任务 | ACC-03-01~07 | §3.6、§6.1（护栏/判死/批量串行） |
| 物化表管理 | ACC-04-01~06 | §3.5、§6.2（列序/Stream Load） |
| 发布 API | ACC-05-01~05 | §3.8、§7 |

BI 看板与分享（ACC-06/07-xx）、行列权限（ACC-08-xx）、模板（ACC-09-xx）、驾驶舱（ACC-10-xx）归 data-bi 服务文档，不在本文范围。

## 12. 已知缺口与注意点

| 编号 | 内容 | 影响/建议方向 |
| --- | --- | --- |
| 1 | v2 尚无模块与部署编排；本文接口/配置为 v1 盘点口径 | 实现时按根 pom.xml 技术栈基线（Boot 4.2）落模块，接口契约可在实现评审时收敛 |
| 2 | 技术实现待决项 P-01~P-07（凭据加密实现、租户模型、SM4 加密链、物化 AFTER 子句、网关豁免白名单、三处渲染统一、性能预算）统一登记在 docs/product/DATA-PLATFORM-PRD-V1.0.md §6，本文不代答 | 实现交付时按其结论落地并回填相应章节 |
| 3 | 数据集/图表/看板查看态与编辑态渲染路径一致性为 v1 遗留差异（对应 P-06） | v2 实现时统一渲染路径 |
| 4 | v1 /api/warehouse/datasource/detail、/types 及数据集 /refs 无方法级审计注解 | 实现时按 v1 @OperationLog 全覆盖口径补齐 |
| 5 | application.yaml 与运行时行为以 Nacos data-warehouse.yaml / nacos-common.yaml 为准 | 排查配置问题需同时核对 Nacos |

## 13. 版本记录

| 版本 | 日期 | 说明 |
| --- | --- | --- |
| v1.0 | 2026-11-22 | 初版：由迁移技术方案（docs/architecture/data-warehouse-and-bi.md）改写为常规服务技术开发文档；接口/配置/部署按 v1 代码盘点落证 |

## 14. 事实源

- v1 代码盘点（只读参考）：api/data-warehouse（10 个 Controller、application.yaml、bootstrap.yml、pom.xml、DataWarehouseApplication.java、config/seatunnel/provider 包抽查）
- v1 配置与编排（只读参考）：nacos-config/data-warehouse.yaml、nacos-config/admin-gateway.yaml（路由与白名单）、docker-compose.yml（data-warehouse/doris-fe/seatunnel-master 服务）
- docs/architecture/data-warehouse-and-bi.md（迁移技术方案：数仓分层/同步/物化/发布/治理/AI 纪律承接口径）
- docs/architecture/data/DICTIONARY.md（dw/bi 静态维护段：13 张 dw_* 表）
- docs/product/DATA-PLATFORM-PRD-V1.0.md（ACC 验收区间与 P-01~P-07 待决项，并行合并中，直接写路径引用）
- docs/standards/data-warehouse/data-warehouse.md（DW-01~16 强制规则，APPROVED v1.1.0）

事实源冲突裁决顺序：根 AGENTS.md → 上述各事实源各自领域 → 本文件。本文与规范冲突时以规范为准并按 standards-change-proposal 流程提修订，不就地改规范。
