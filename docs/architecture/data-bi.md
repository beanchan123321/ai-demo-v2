# data-bi 技术开发文档

> 版本：v1.0（2026-11-22） · 文档性质：技术开发文档 · 面向后端开发 · 准确性优先
> 能力锚点：企业智能中枢六大能力中的「数据分析」；看板发布与驾驶舱为「AI 决策」「智能监控」提供数据底座。
> 关联迭代：ONES ai-demo-v2「V1.0」迭代；Jira 关联批次 ADV-84（数据平台迁移父单）。
> 实施状态声明：data-bi 服务模块已于 2026-11-22 随 DW/BI 迁移批次入库 v2 仓库（api/data-bi，8 Controller，与 v1 同构迁移，test-compile 通过）；本文接口与配置清单以 v1 盘点为基准，v2 为同构承接，个别差异以 v2 代码为准。功能验收按 §11 验收锚点执行，文档存在不等于验收通过。
> 事实源：v1 参考仓库（只读）api/data-bi 模块代码盘点（2026-11-22）+ docs/agents/v1-admin-docs/drafts/tech-admin-gateway.md §2 路由表。数据表字段定义与数据分级引用 docs/architecture/data/DICTIONARY.md（dw/bi 域静态段），本文不复制字段。
> 边界声明：数仓分层、SeaTunnel 同步、Doris 物化、发布 API、数据治理等数据管理面纪律由 docs/architecture/data-warehouse.md 承载，本文只承载 BI 分析面（data-bi 服务）；强制规范见 docs/standards/data-warehouse/data-warehouse.md（APPROVED v1.1.0，DW-01~16），本文引用不复制条款。本文与服务技术文档、规范冲突时以规范为准。

## 1. 模块概述

data-bi 是分析呈现平面服务：提供 BI 大屏/仪表板的目录、草稿、发布、公开分享链接、面板级分享、图表配置与取数、过滤组件、行列权限、模板库、首页驾驶舱与会议看板、AI 智能分析（图表推荐/数据洞察/异常检测）能力。服务经 admin-gateway 统一暴露：网关路由 /api/bi/** → lb://data-bi。

| 项 | 值 | 证据 |
| --- | --- | --- |
| 服务名 | spring.application.name=data-bi | v1 参考（只读）api/data-bi/src/main/resources/application.yaml |
| 服务端口 | 9086 | v1 参考（只读）api/data-bi/src/main/resources/application.yaml（server.port） |
| 上下文路径 | 未配置 server.servlet.context-path（经网关 /api/bi/** 转发） | v1 参考（只读）application.yaml、gateway/admin-gateway application.yaml |
| 启动类 | com.aidemo.api.bi.DataBiApplication（@SpringBootApplication 扫描 com.aidemo.api.bi + com.aidemo.common；@EnableDiscoveryClient、@MapperScan("com.aidemo.api.bi.mapper")） | v1 参考（只读）api/data-bi/src/main/java/com/aidemo/api/bi/DataBiApplication.java |
| 包名 | com.aidemo.api.bi（controller/service/mapper/entity/vo/client/filter/config/util 子包） | v1 参考（只读）api/data-bi/src/main/java 目录树 |
| 定位边界 | 图表数据查询不直连 Doris：统一经 data-warehouse 代理取数（连接池、SQL 数据集安全、行权限过滤在 warehouse 侧落地），本服务只做分析面编排与权限控制 | v1 参考（只读）api/data-bi/.../client/DataWarehouseClient.java |

## 2. 架构与依赖

### 2.1 分层结构

请求链路：admin-gateway（JWT 鉴权 + 身份头注入；公开链接路径白名单免登录）→ Controller（VO 校验、@OperationLog 审计、身份头解析）→ Service(+Impl)（业务逻辑、归属与可见性校验）→ Mapper（XML 手写 SQL，下划线转驼峰）→ MySQL(data_bi)。取数类请求由 Service 经 DataWarehouseClient 转发 data-warehouse 完成 Doris 查询。

| 层/包 | 职责 | 证据 |
| --- | --- | --- |
| controller | 8 个 Controller / 67 端点；写操作挂 @OperationLog；操作人统一取网关注入头 X-Operator-Name（兜底 X-Username），用户身份取 X-User-Id | v1 参考（只读）api/data-bi/.../controller/*.java |
| service / service.impl | 10 个域服务：面板、图表、过滤组件、收藏、公开链接、分享、模板、行列权限、会议看板、AI 分析；归属校验（assureWriteAccess / assureDraftReadAccess / ensurePanelReadAccess / ensurePublishedAccess）集中在此层 | v1 参考（只读）api/data-bi/.../service/impl/*.java |
| mapper + resources/mapper/*.xml | 15 个 Mapper 接口 + XML 手写 SQL（表映射由 XML 承载，实体无 @TableName） | v1 参考（只读）api/data-bi/src/main/resources/mapper/*.xml |
| entity / vo | 数据库 POJO 与请求/响应 VO | v1 参考（只读）api/data-bi/.../entity、vo |
| client | DataWarehouseClient：lb://data-warehouse（Nacos 服务发现 + LoadBalancer，warehouse.base-url 可覆盖回直连），连接/读超时 5s/60s，X-Internal-Token 服务间鉴权，出站身份头补签 X-User-Ts/X-User-Sig（HMAC-SHA256，B2-A3 守卫口径） | v1 参考（只读）api/data-bi/.../client/DataWarehouseClient.java、config/LoadBalancedRestClientConfig.java |
| filter | PublicLinkRateLimitFilter：公开链接面按「客户端 IP + 链接 URI」固定窗口限流（Redis Lua INCR+TTL） | v1 参考（只读）api/data-bi/.../filter/PublicLinkRateLimitFilter.java |
| config | BiCacheConfig（Redis 缓存）、Jackson3Config（序列化定制）、LoadBalancedRestClientConfig（@LoadBalanced Builder）、RocketMQConfig（Boot 4.x 下手动装配生产者） | v1 参考（只读）api/data-bi/.../config/*.java |
| util | PanelTemplateZipUtil：大屏模板 zip 打包与解析 | v1 参考（只读）api/data-bi/.../util/PanelTemplateZipUtil.java |

common 模块提供公共件：Result、@OperationLog 切面、JwtService（服务间令牌）、IdUtil 雪花 ID、RestClients 统一超时入口等。

### 2.2 依赖服务与中间件

| 中间件/服务 | 用途 | 证据 |
| --- | --- | --- |
| MySQL（库名 data_bi） | 16 张 bi_* 业务表读写；MyBatis XML 手写 SQL | v1 参考（只读）application.yaml（datasource.url）、resources/mapper/*.xml |
| Doris（间接依赖） | 分析查询不直连：图表/会议看板取数全部经 data-warehouse 统一代理（Doris 连接池、SQL 数据集安全、物化表绑定都在 warehouse 侧） | v1 参考（只读）DataWarehouseClient.java |
| data-warehouse（服务依赖） | 数据集字段/摘要/推荐/AI 查询/图表数据/用户上下文/会议明细查询（/api/warehouse/**） | v1 参考（只读）DataWarehouseClient.java（各 uri） |
| Nacos | 注册中心 + 配置中心（spring.config.import: optional:nacos:data-bi.yaml + nacos-common.yaml，本地 application.yaml 兜底） | v1 参考（只读）application.yaml |
| Redis | ① spring.cache RedisCache：chart-data TTL 5min、ai-analysis TTL 15min（JSON 序列化，disableCachingNullValues）；② StringRedisTemplate Lua 原子计数：公开链接密码失败限流（token+IP）、公开链接访问限流（IP+URI） | v1 参考（只读）config/BiCacheConfig.java、filter/PublicLinkRateLimitFilter.java、service/impl/LinkServiceImpl.java |
| RocketMQ | 生产者组 data-bi-producer；@ConditionalOnProperty(name = "rocketmq.name-server") 未配置时自动跳过（本地无 MQ 可启动）。Boot 4.x 下 rocketmq-spring-boot-starter 自动装配失效，RocketMQConfig 手动创建 DefaultMQProducer/RocketMQTemplate | v1 参考（只读）application.yaml、config/RocketMQConfig.java |
| admin-gateway | 统一入口 /api/bi/**；公开链接 /api/bi/panel/view/** 属免登录白名单（按路径前缀匹配，与 HTTP 方法无关） | v1 参考（只读）gateway/admin-gateway/src/main/resources/application.yaml:47-50；docs/agents/v1-admin-docs/drafts/tech-admin-gateway.md §2 |

鉴权总口径：登录态端点走网关 JWT 鉴权并注入 X-User-Id / X-Username / X-Operator-Name 身份头（网关剥离重写，内网直连伪造不生效）；本服务不做按钮码二次校验（与 admin-api 的 ButtonPermissionChecker 机制不同），资源访问控制靠服务层归属校验（创建者本人 / admin / 历史无主放行口径）；免登录面仅公开链接 /api/bi/panel/view/**，由链接 token + BCrypt 密码 + 有效期 + 双层限流控制。

## 3. 接口清单（8 Controller / 67 端点）

URL 去 ID 口径：v1 已完成「含 ID 类参数的 GET 翻转为 POST + JSON body」改造（契约 .deploy26/CONTRACT-URL-DEID.md），无 ID 类参数的读端点保留 GET 并登记契约豁免；v2 沿用该契约。写请求参数一律走请求体（SM4 上行加密覆盖，目标 ID 不进 URL 查询串）。

### 3.1 PanelController（/api/bi/panel，大屏管理，31 个）

证据：v1 参考（只读）api/data-bi/src/main/java/com/aidemo/api/bi/controller/PanelController.java

| 方法 | 路径 | 功能 | 鉴权/权限要点 |
| --- | --- | --- | --- |
| GET | /api/bi/panel/tree | 大屏目录树（keyword 筛选）；按操作人可见性过滤：草稿仅创建者可见、已发布按发布范围；节点回传 canEdit；无身份头按未登录口径 fail-closed（仅 ALL 范围发布看板可见） | 需登录（缺身份头降级为匿名可见面） |
| POST | /api/bi/panel/detail | 大屏详情；草稿读私有（非创建者 403），回传 canEdit | 需登录 |
| GET | /api/bi/panel/my-published | 当前用户可查看的已发布看板列表 | 需登录（X-User-Id 必填） |
| POST | /api/bi/panel/published | 按授权查看已发布看板（读发布冻结内容） | 需登录（ensurePublishedAccess 发布范围校验） |
| POST | /api/bi/panel/published/chart-data | 发布看板图表取数；图表归属校验；未绑定数据集的图表返回空结果不报错；customAttr.sqlParams 参数透传 | 需登录（发布范围校验 + 图表归属） |
| POST | /api/bi/panel/published/chart-data/drill | 发布态图表下钻（body 覆盖 xAxis/customFilter/resultCount） | 需登录（同上） |
| POST | /api/bi/panel/save | 创建大屏 | 需登录（create_by 记录操作人） |
| POST | /api/bi/panel/update | 更新大屏（画布/配置全量写） | 需登录（服务层所有权校验） |
| POST | /api/bi/panel/rename | 轻量改名（只更名称与审计字段，跳过画布大字段重写） | 需登录（assureWriteAccess + 名称冲突校验） |
| POST | /api/bi/panel/set-home | 设为系统首页驾驶舱 | 需登录（语义等同 publish，所有权校验） |
| POST | /api/bi/panel/set-default | 设为系统内置默认驾驶舱 | 需登录（同上） |
| POST | /api/bi/panel/unset-default | 取消默认驾驶舱 | 需登录（同上） |
| GET | /api/bi/panel/home | 查询当前用户首页驾驶舱（home-scope 三级解析：个人 → 角色组 → 全局默认） | 需登录（X-User-Id 必填） |
| POST | /api/bi/panel/export-template | 导出大屏为模板 zip（含画布/图表完整配置） | 需登录（属主操作，assureWriteAccess） |
| POST | /api/bi/panel/delete | 删除大屏 | 需登录（所有权校验） |
| POST | /api/bi/panel/home-scope | 按作用域设置首页驾驶舱（GLOBAL/ROLE_GROUP/USER） | 需登录（非本人作用域等同 publish，所有权校验；USER 作用域绑本人免校验） |
| GET | /api/bi/panel/home-scope/list | 首页作用域绑定列表；按绑定大屏创建者隔离回传 | 需登录（operator 必填 401） |
| POST | /api/bi/panel/home-scope/delete | 解除首页作用域绑定 | 需登录（ROLE_GROUP 绑定反查大屏所有权；USER 仅本人） |
| POST | /api/bi/panel/publish | 发布大屏（冻结内容落 bi_panel_published + 发布范围 user/role 授权） | 需登录（所有权校验） |
| POST | /api/bi/panel/publish-info | 查询发布范围与授权名单 | 需登录（属主信息，assureWriteAccess） |
| POST | /api/bi/panel/unpublish | 取消发布 | 需登录（所有权校验） |
| POST | /api/bi/panel/link | 获取或创建公开链接（铸造/改写等同发布；携带分享者身份上下文快照） | 需登录（assureWriteAccess + 服务层兜底） |
| POST | /api/bi/panel/link/query | 查询大屏公开链接（含免登录 token） | 需登录（仅大屏创建者或 admin） |
| POST | /api/bi/panel/view | 公开查看大屏（免登录白名单；链接有效性/BCrypt 密码/有效期/失败限流） | 免登录（网关白名单 + 链接凭证） |
| POST | /api/bi/panel/view/chart-data | 通过有效公开链接查询图表数据（受信 userContext 上下文快照取数） | 免登录（链接凭证 + 图表归属链接看板） |
| POST | /api/bi/panel/view/filters | 通过有效公开链接查询过滤组件定义（仅暴露定义，不含看板数据） | 免登录（链接凭证） |
| POST | /api/bi/panel/view/chart-data/drill | 公开链接图表下钻（pwd 取出即从透传 map 剥离，不进下游请求） | 免登录（同 view/chart-data） |
| POST | /api/bi/panel/share/list | 查询大屏分享列表 | 需登录（写权限口径 assureWriteAccess，防越权枚举授权对象） |
| POST | /api/bi/panel/share | 分享大屏（user/role 维度授权） | 需登录（所有权校验） |
| POST | /api/bi/panel/share/delete | 取消分享 | 需登录（反查分享记录所属大屏所有权） |
| POST | /api/bi/panel/refs/by-dataset | 按数据集查询引用大屏（服务间调用入口，供 data-warehouse 引用关系/删除拦截使用） | 服务内网调用，不做用户身份校验；仅返回 id/name/status |

### 3.2 ChartController（/api/bi/chart，图表管理，8 个）

证据：v1 参考（只读）api/data-bi/src/main/java/com/aidemo/api/bi/controller/ChartController.java

| 方法 | 路径 | 功能 | 鉴权/权限要点 |
| --- | --- | --- | --- |
| POST | /api/bi/chart/save | 保存图表（服务层同时校验目标大屏写权限与被更新图表实际所属大屏） | 需登录（写权限校验） |
| POST | /api/bi/chart/batch-save | 批量保存图表（一个请求 + 一个事务 + 一条操作日志；charts/deletedIds 上限 200；删除逐张做所有权校验；批量插入合并单条 foreach） | 需登录（@Valid @Size(max=200)） |
| POST | /api/bi/chart/detail | 图表详情（先反查所属大屏：草稿读私有 + 发布范围口径） | 需登录 |
| POST | /api/bi/chart/list | 大屏下图表列表（草稿大屏仅创建者可读） | 需登录 |
| POST | /api/bi/chart/delete | 删除图表（服务层反查所属大屏所有权） | 需登录 |
| POST | /api/bi/chart/data | 图表取数（ensurePublishedChartDataAccess 后经 warehouse 代理；带用户身份供 SQL 数据集系统参数注入） | 需登录（发布态取数校验） |
| POST | /api/bi/chart/drill | 下钻查询（复用图表数据查询，前端注入替换后维度字段） | 需登录（同上） |
| POST | /api/bi/chart/export | 导出图表数据为 Excel（POI xlsx；走草稿实时行 + 草稿读私有校验；查询仅允许图表绑定数据集） | 需登录（双重读校验 + 数据集匹配 403） |

### 3.3 FilterController（/api/bi/filter，过滤组件，3 个）

证据：v1 参考（只读）api/data-bi/src/main/java/com/aidemo/api/bi/controller/FilterController.java

| 方法 | 路径 | 功能 | 鉴权/权限要点 |
| --- | --- | --- | --- |
| POST | /api/bi/filter/list | 大屏下过滤组件列表（编辑配置读口径取写权限） | 需登录（assureWriteAccess） |
| POST | /api/bi/filter/save | 保存过滤组件 | 需登录（服务层写权限校验） |
| POST | /api/bi/filter/delete | 删除过滤组件（服务层反查所属大屏所有权） | 需登录 |

公开链接查看页不走本端点：经 PanelController /view/filters 直调 filterService，由链接密码校验保护。

### 3.4 FavoriteController（/api/bi/favorite，用户收藏，3 个）

证据：v1 参考（只读）api/data-bi/src/main/java/com/aidemo/api/bi/controller/FavoriteController.java

| 方法 | 路径 | 功能 | 鉴权/权限要点 |
| --- | --- | --- | --- |
| GET | /api/bi/favorite/list | 查询本人收藏列表（targetType 筛选：panel/dataset） | 需登录（X-User-Id 必填 401；按用户隔离） |
| POST | /api/bi/favorite/toggle | 切换收藏状态 | 需登录（同上） |
| POST | /api/bi/favorite/check | 检查是否已收藏 | 需登录（同上） |

### 3.5 TemplateController（/api/bi/template，大屏模板，8 个）

证据：v1 参考（只读）api/data-bi/src/main/java/com/aidemo/api/bi/controller/TemplateController.java

| 方法 | 路径 | 功能 | 鉴权/权限要点 |
| --- | --- | --- | --- |
| GET | /api/bi/template/list | 模板列表 | 需登录 |
| POST | /api/bi/template/detail | 模板详情 | 需登录 |
| POST | /api/bi/template/save | 保存模板（更新分支校验模板归属；新增分支从 sourcePanelId 复制前校验源大屏写权限） | 需登录 |
| POST | /api/bi/template/import | 导入模板 zip 压缩包（multipart） | 需登录（operator 必填） |
| POST | /api/bi/template/use | 使用模板新建大屏并记录使用人 | 需登录 |
| POST | /api/bi/template/usages | 查询模板使用用户清单（暴露模板生成的面板名） | 需登录（仅模板创建者/admin/历史无主） |
| POST | /api/bi/template/delete | 删除模板 | 需登录（仅创建者本人或 admin） |
| POST | /api/bi/template/apply | 应用模板到大屏（覆写画布） | 需登录（目标大屏写权限校验） |

### 3.6 MeetingBoardController（/api/bi/meeting-board，会议看板，5 个）

证据：v1 参考（只读）api/data-bi/src/main/java/com/aidemo/api/bi/controller/MeetingBoardController.java

| 方法 | 路径 | 功能 | 鉴权/权限要点 |
| --- | --- | --- | --- |
| GET | /api/bi/meeting-board/setting | 获取会议看板设置（单配置 default key） | 需登录 |
| POST | /api/bi/meeting-board/setting | 保存会议看板设置（显示模式 basic/large、分辨率、月/日字段 JSON，缺省值兜底） | 需登录 |
| POST | /api/bi/meeting-board/month | 月看板数据（瘦身响应，orgId 不传查全部组织） | 需登录 |
| POST | /api/bi/meeting-board/day | 日看板数据 | 需登录 |
| POST | /api/bi/meeting-board/day-detail | 月看板详情弹窗数据（含会场明细全量，按天取数） | 需登录 |

### 3.7 PermissionController（/api/bi/permission，行列权限配置，6 个）

证据：v1 参考（只读）api/data-bi/src/main/java/com/aidemo/api/bi/controller/PermissionController.java

| 方法 | 路径 | 功能 | 鉴权/权限要点 |
| --- | --- | --- | --- |
| POST | /api/bi/permission/row/list | 查询数据集行级权限规则列表 | 需登录（按创建者隔离；历史 NULL create_by 行 fail-closed 隐藏） |
| POST | /api/bi/permission/row/save | 保存行级权限规则（create_by 强制=operator，覆盖请求体伪造值；更新不改 create_by） | 需登录（operator 缺失 401） |
| POST | /api/bi/permission/row/delete | 删除行级权限规则 | 需登录（先查存量再归属校验，越权 403 零副作用） |
| POST | /api/bi/permission/field/list | 查询数据集字段权限列表 | 需登录（同 row/list 口径） |
| POST | /api/bi/permission/field/save | 保存字段权限（permission=masked 时必须携带脱敏规则 mask_rule，防空规则落库致脱敏失效） | 需登录（同上） |
| POST | /api/bi/permission/field/delete | 删除字段权限 | 需登录（同 row/delete 口径） |

### 3.8 AiAnalysisController（/api/bi/ai，AI 智能分析，3 个）

证据：v1 参考（只读）api/data-bi/src/main/java/com/aidemo/api/bi/controller/AiAnalysisController.java

| 方法 | 路径 | 功能 | 鉴权/权限要点 |
| --- | --- | --- | --- |
| POST | /api/bi/ai/chart-recommend | 图表类型推荐（经 warehouse 数据集字段/摘要接口） | 需登录（assureDatasetAccessible：按 bi_chart_view 反查引用看板，任一看板过草稿读校验放行） |
| POST | /api/bi/ai/data-insights | 数据洞察生成 | 需登录（同上） |
| POST | /api/bi/ai/anomaly-detect | 数据异常检测（可指定 fieldName） | 需登录（同上；datasetId 缺失/格式 400 防御） |

端点合计：67（面板 31 + 图表 8 + 过滤组件 3 + 收藏 3 + 模板 8 + 会议看板 5 + 行列权限 6 + AI 分析 3）。

## 4. 数据模型

实体在 com.aidemo.api.bi.entity（POJO，无 @TableName；表映射由 XML SQL 承载）。data_bi 库共 16 张 bi_* 表，其中 15 张有实体与对应 Mapper；bi_panel_publish_user（发布用户授权）无独立实体，由 BiPanelGroupMapper.xml 直操作（发布时与 bi_panel_publish_target 一并写入）。

字段定义、枚举取值与数据分级统一见 docs/architecture/data/DICTIONARY.md「bi 可视化域（data_bi 库，16 张）」静态段，本文不复制字段。表与职责对照：

| 表 | 实体/Mapper | 职责 |
| --- | --- | --- |
| bi_panel_group | BiPanelGroup / BiPanelGroupMapper | 大屏/仪表板定义（草稿主行，含画布 JSON） |
| bi_chart_view | BiChartView / BiChartViewMapper | 图表视图（轴/样式/过滤/联动/下钻/高级配置） |
| bi_panel_design | BiPanelDesign / BiPanelDesignMapper | 大屏组件布局 |
| bi_panel_filter | BiPanelFilter / BiPanelFilterMapper | 大屏过滤组件 |
| bi_panel_published | BiPanelPublished / BiPanelPublishedMapper | 大屏发布冻结内容（查看端读此表，历史发布无冻结内容时回退实时行） |
| bi_panel_publish_user / bi_panel_publish_target | BiPanelPublishTarget 实体；publish_user 由 XML 直操作 | 发布授权名单（用户/角色、角色组） |
| bi_panel_share | BiPanelShare / BiPanelShareMapper | 面板级分享配置（user/role） |
| bi_panel_link | BiPanelLink / BiPanelLinkMapper | 大屏公开链接（token 唯一、BCrypt 密码、有效期、上下文快照） |
| bi_panel_home_scope | BiPanelHomeScope / BiPanelHomeScopeMapper | 驾驶舱首页作用域绑定（GLOBAL/ROLE_GROUP/USER） |
| bi_meeting_board_setting | BiMeetingBoardSetting / BiMeetingBoardSettingMapper | 会议看板配置（显示模式/分辨率/字段绑定） |
| bi_panel_template | BiPanelTemplate / BiPanelTemplateMapper | 大屏模板（含图表配置 JSON 快照） |
| bi_template_usage | BiTemplateUsage / BiTemplateUsageMapper | 模板使用记录 |
| bi_row_permission | BiRowPermission / BiRowPermissionMapper | 行级权限规则 |
| bi_field_permission | BiFieldPermission / BiFieldPermissionMapper | 字段级权限（visible/hidden/masked + maskRule） |
| bi_user_favorite | BiUserFavorite / BiUserFavoriteMapper | 用户收藏（panel/dataset） |

## 5. 看板与图表链路

### 5.1 草稿/发布分离与归属校验

看板、图表、模板、过滤组件的写操作全部在服务层校验归属：草稿私有（非创建者读他人草稿 403，封编辑器 URL 直达），发布态按发布范围（bi_panel_publish_user/target）授权；canEdit 由后端判定并随 VO 回传，前端只据此隐藏入口、不作为访问控制（DW-08/09 承袭，细则见规范）。发布时冻结画布与图表配置到 bi_panel_published，查看端读冻结内容；历史发布行无冻结内容时回退实时行。batch-save 单请求单事务，charts 与 deletedIds 上限 200，批量插入合并为单条 foreach 语句。

### 5.2 图表配置与取数链路

图表配置（bi_chart_view）承载轴/样式/过滤/联动/下钻/高级配置；取数统一经 DataWarehouseClient 转发 /api/warehouse/chart/data，按用户身份（或公开链接受信上下文）携带。链路纪律：

- 取数请求显式携带用户身份（SQL 数据集系统参数注入需要用户上下文，匿名会被 warehouse 拒绝）；公开链接场景改传受信 userContext（见 §6.2）。
- 未绑定数据集的图表（编辑器新建尚未配置数据源）返回空 fields/data/total 而非报错，避免查看页因单个未配置图表整体加载失败。
- sql/db 型数据集的 /chart/data 完全忽略聚合轴（sql 路径包一层 SELECT * FROM (sql) WHERE customFilter），传聚合轴静默退化为全列原始行；需要指标原始值把指标字段放进 xAxis，真实总数走 preview 接口（服务端 COUNT 包裹子查询，两型数据集都准）。
- 19 位雪花 ID 在 JSON body 中必须以字符串传递，防 JS 精度丢失。
- 客户端出站调用有连接/读超时（5s/60s），warehouse 侧 Doris queryTimeout=30s；读超时留一倍余量，防 warehouse 拥塞时本服务线程被无限挂起逐级传导 503。

### 5.3 大屏编辑器与渲染链路

编辑器画布不发 /chart/data 请求，数据验证走预览弹窗；ViewPanel（查看页）与 Editor（编辑器）是两份独立渲染实现，过滤与取数相关修复必须两边同步。v1 遗留差异：面板过滤在查看面与编辑面行为不完全一致（PanelCanvasRenderer 首页驾驶舱渲染路径曾未覆盖过滤），v2 实现时统一渲染路径（对应需求待决项 P-06）。看板健壮性纪律：查看态与编辑态视觉边界明确（DW-15）；单卡片故障隔离，严禁单图表失败导致整板崩溃（DW-16）。

### 5.4 数据集消费纪律（引用统计与缓存 fetcher）

- 数据集引用统计 used_quantity 必须区分 NULL（未被引用）与 0（引用后被清空），两者语义不同，合并处理会误删/误报。
- 同一物化数据集被多消费者共享 datasetMetaCache 时，各 fetcher 不得共用 cache key（v1 因 key 冲突互踩，一方覆盖另一方元数据）；本服务按数据集引用大屏查询（/refs/by-dataset）即消费侧引用面来源之一。
- 字段显示名批量维护走 warehouse /dataset/fields/batchEdit（自带缓存清理）；AI 中文名回写只在 name 为空或仍等于 origin_name 时发生，已设中文名不会被 schema 同步覆盖。

### 5.5 物化表 schema 对齐纪律（BI 消费侧硬约束）

BI 图表消费的 Doris 物化表（mat_*）按位置 INSERT SELECT 刷新，而 schema 同步的 ADD COLUMN 不带 AFTER → 新列追加表尾。两条链路叠加形成隐式契约：**新增列必须放源 SELECT 末尾**，加中间位置会整体数据错位（v1 历史陷阱）。改物化表流程：GET config/get → 改 refreshSql → POST config/update（自动 schema+字段同步）→ POST refresh/{tableName}；错位修复 = DROP → ADD AFTER → 等 schema FINISHED → refresh；patch 脚本必须幂等（重复 patch 会二次插 JOIN 报 Not unique table/alias）。数据集/物化表血缘登记落数据字典（见 docs/architecture/data/DICTIONARY.md 与迁移方案 §4.2）。

## 6. 分享与安全

### 6.1 公开链接（免登录分享）

公开链接是唯一对外免登录取数面（/api/bi/panel/view/** 网关白名单，按路径前缀匹配）。安全纪律：

- token 唯一索引，即免登录凭证；铸造/改写/查询等同发布操作，先做大屏写权限校验（服务层再兜底一次）。
- 密码 BCrypt 哈希落库（与用户口令同一算法）；历史明文记录在比对通过后透明升级为 BCrypt。
- 有效期默认 30 天、上限 90 天（杜绝永久有效链接）；expireTime 缺失视为已过期（防旧数据永久有效）；每次保存刷新有效期（分享者主动续期）。
- view/chart-data/filters 及密码一律 POST body 不进 URL（密码进 query 会落入访问日志/网关审计，SEC-017 已整改）；下钻透传 map 中 pwd 取出即剥离。
- 旧链接迁移后无创建者上下文：在分享对话框重存一次补齐快照并轮换令牌，旧 URL 失效属设计行为。
- 大屏媒体组件公开页无数据通道，渲染占位；同一看板部分图表有数据部分空白 = 各图表绑定数据集不同，非缺陷。

### 6.2 公开页身份上下文（context_snapshot）

数据集 SQL 带 CURRENT_USER_* 系统注入参数时，公开页无登录身份必然 500。正解：创建链接时把分享者身份冻结为上下文快照存 bi_panel_link.context_snapshot（CURRENT_USER_ID / CURRENT_USER_NAME / CURRENT_USER_DEPT / CURRENT_DEPT_AND_CHILDREN 四参数）；公开查数以受信 userContext 传入 warehouse（getChartDataWithUserContext），SQL 数据集按快照身份完成组织过滤。公开页自身的数据集禁止再依赖 CURRENT_USER_*；按组织过滤的看板走上下文快照或登录态页面。

### 6.3 限流与防爆破

| 机制 | 口径 | 证据 |
| --- | --- | --- |
| 公开链接访问限流 | 按「客户端 IP + 链接 URI」固定窗口 300 次/分钟（bi.public-link.rate-limit-per-minute 可调，≤0 关闭）；Redis Lua INCR+TTL 原子（防 key 永不过期把链接永久限死）；X-Forwarded-For 取最左侧且网关覆盖重写，防客户端伪造分桶 | v1 参考（只读）filter/PublicLinkRateLimitFilter.java |
| 链接密码失败限流 | 按 token + 客户端 IP 维度 5 次/15 分钟；Lua 原子 INCR+TTL；key 为 SHA-256 摘要前 16 字节 | v1 参考（只读）service/impl/LinkServiceImpl.java |
| 限流位置 | 应用侧而非网关 RequestRateLimiter：token 在 path 中，网关 KeyResolver 需额外解析路径段；应用内可精确匹配前缀、生效范围最小 | 同上 |

### 6.4 SM4 时代响应瘦身纪律

网关对响应做 SM4 全加密时代，大响应真瓶颈在加密信封层：网关加密 10MB ≈ 12-14s，浏览器解密 ≈ 5s/MB（Doris/warehouse 本身不慢）。治本纪律：

- 响应瘦身是性能第一杠杆；缓存不省加解密信封层，缓存命中率再高也解决不了信封开销。
- 月看板瘦身响应：预计算参会单位串 orgNames 随月看板下发，会场明细（占响应约 98% 体积）不下发（v1 实测 20.2MB → 556KB）；明细弹窗经 /day-detail 按天取全量。
- 瘦身结果不做服务端缓存（2026-10-26 决策：单次 ~2s 可接受，数据保持物化刷新口径的新鲜度）。
- 新增大屏/看板类接口时按同口径评估响应体积，列表与明细拆分端点，不把全量明细塞进列表响应。

### 6.5 面板级分享（user/role）

面板级分享（bi_panel_share）与公开链接是两条独立通道：前者把看板加入指定用户/角色的工作面（分享列表/取消分享走写权限口径），后者是免登录 token 通道。分享写操作改写可见授权，服务层先做所有权校验；分享列表属创建者管理信息，读列表同样走写权限校验，防越权枚举他人面板的授权对象。

## 7. 行列权限

规范口径（DW-09，关联 RBP-04）：行级权限采用 ALL / DEPT_AND_SUB / DEPT_ONLY / SELF / CUSTOM 五级作用域模型；列级脱敏在服务端 VO 组装层完成——出参裁剪属服务端义务，前端隐藏字段不算达标。规则按数据集维度配置，最终在 warehouse 取数链路的 SQL 组装/结果裁剪层生效。

v1 落地形态（v2 实现时按规范口径对齐）：

- 行级：bi_row_permission 按「目标（user/role）× 过滤字段 × 比较运算符（eq/neq/in/notin/like/between）× 过滤值」的条件规则模型，由 warehouse 侧拼入数据集查询；规则配置 CRUD 在本服务（创建者隔离 + 归属校验，历史 NULL create_by 行 fail-closed 隐藏）。
- 列级：bi_field_permission 支持 visible / hidden / masked 三态，masked 必须携带脱敏规则 mask_rule（JSON，如手机号中段替换 *），空规则直接拒绝落库防脱敏失效。
- 规则配置面（本服务）与规则执行面（warehouse 取数链路）分离：本服务只管规则生命周期，不参与查询改写。

证据：v1 参考（只读）api/data-bi/src/main/java/com/aidemo/api/bi/entity/BiRowPermission.java、BiFieldPermission.java、service/impl/PermissionServiceImpl.java。

## 8. 模板与驾驶舱

### 8.1 模板库导入导出

模板（bi_panel_template + bi_template_usage）承载画布与图表配置快照：从大屏导出为 zip（PanelTemplateZipUtil 打包，属主操作）、zip 导入建档、保存时从 sourcePanelId 复制（先校验源大屏写权限）、应用模板覆写目标大屏画布（目标写权限校验）、使用模板新建大屏并记录使用人；使用清单（含由模板生成的面板名）仅模板创建者/admin 可查。

### 8.2 首页驾驶舱

首页解析三级回落：个人绑定（home-scope USER）→ 角色组绑定（ROLE_GROUP）→ 全局默认（set-default）。set-home / set-default / 非本人作用域绑定语义等同 publish，服务层先做大屏所有权校验；home-scope/list 属管理配置读端点，按绑定大屏的创建者隔离回传。首页驾驶舱渲染走 PanelCanvasRenderer 独立路径（与 Editor/ViewPanel 三处渲染实现统一问题见 §5.3，P-06）。

### 8.3 会议看板（月看板/日看板）

会议看板聚合逻辑在 BI 侧，数据经数据仓库数据集/物化表获取：参数化 SQL 数据集 + orgId/orgIds 组织过滤（orgId 不传查全部组织，与 v1 可空语义一致）。设置项（bi_meeting_board_setting）含显示模式（basic/large）、分辨率、月/日字段 JSON 及按模式的字段绑定，保存时缺省值兜底。响应瘦身纪律见 §6.4（月看板瘦身 + day-detail 明细拆分）。

证据：v1 参考（只读）api/data-bi/.../controller/MeetingBoardController.java、service/impl/MeetingBoardServiceImpl.java。

## 9. 配置要点

| 项 | 说明 | 证据 |
| --- | --- | --- |
| 端口 | 9086；无 context-path；网关路由 /api/bi/** → lb://data-bi | v1 参考（只读）application.yaml |
| Nacos | spring.config.import 加载 data-bi.yaml 与 nacos-common.yaml（optional，Nacos 不可用时本地 application.yaml 兜底启动）；refresh-enabled 开启 | v1 参考（只读）application.yaml |
| 环境变量（连接） | NACOS_SERVER_ADDR、MYSQL_HOST/MYSQL_PORT/MYSQL_USER/MYSQL_PASSWORD（data_bi 库）、ROCKETMQ_NAME_SERVER；均为启动必需连接凭据，值一律走环境变量不落配置文件 | v1 参考（只读）application.yaml |
| 环境变量（安全） | aidemo.internal-token：服务间共享密钥（X-Internal-Token 头 + HMAC 身份头补签），缺失时服务间调用按对端守卫口径 fail-closed；本文只写存在性，不含任何密钥值 | v1 参考（只读）DataWarehouseClient.java |
| warehouse 地址 | warehouse.base-url 默认 lb://data-warehouse（Nacos 服务发现），可覆盖为直连地址做回退，无需改代码 | v1 参考（只读）config/LoadBalancedRestClientConfig.java |
| 公开链接限流 | bi.public-link.rate-limit-per-minute（默认 300，≤0 关闭） | v1 参考（只读）PublicLinkRateLimitFilter.java |
| 缓存 | spring.cache RedisCache：chart-data TTL 5min、ai-analysis TTL 15min；JSON 序列化、disableCachingNullValues | v1 参考（只读）BiCacheConfig.java |
| RocketMQ | name-server + producer.group=data-bi-producer；未配置 name-server 自动跳过装配（本地无 MQ 可启动） | v1 参考（只读）application.yaml、RocketMQConfig.java |
| 可观测 | Actuator /actuator/prometheus + health/info；health show-details=never（等保 B3-13，不暴露组件拓扑） | v1 参考（只读）application.yaml |
| MyBatis | map-underscore-to-camel-case=true；mapper-locations classpath*:/mapper/**/*.xml | v1 参考（只读）application.yaml |
| 序列化 | jackson property-naming-strategy LOWER_CAMEL_CASE；Jackson3Config 做模块级序列化定制 | v1 参考（只读）application.yaml、Jackson3Config.java |
| 网关侧联动 | 公开链接白名单 /api/bi/panel/view/** 与 SM4 加密开关属网关/公共层配置，不在本服务；v2 变更需与网关白名单机制同步（对应需求待决项 P-05） | docs/agents/v1-admin-docs/drafts/tech-admin-gateway.md |

## 10. 部署形态

- 微服务 Docker 部署（Bean 2026-11-22 指令，ADV-113 承接）：data-bi 与 Doris FE/BE、SeaTunnel、data-warehouse 及 admin 四件套依赖中间件（MySQL/Redis/RocketMQ/Nacos）同编排。
- spring-boot-maven-plugin 已启用，package 产出可直接 java -jar 的可执行 jar；Doris 访问经 data-warehouse，本服务镜像不含 Doris 客户端依赖。
- 注册与配置依赖 Nacos：启动前确保 NACOS_SERVER_ADDR 可达或接受本地 application.yaml 兜底；data-bi.yaml / nacos-common.yaml 远端配置覆盖本地值。
- 部署运维细节（Doris FE/BE 编排、Stream Load 凭据、bi_app 账号权限等）见 docs/architecture/data-warehouse.md §10 与 ADV-113 Docker 编排口径，本文不重复。

## 11. 实施状态与验收锚点

实施状态：v2 已有 data-bi 模块（2026-11-22 入库，与 v1 同构迁移，test-compile 通过）；下表为 PRD 验收锚点，验收执行以 ACC 实测结论为准。

| 锚点 | 内容 | 事实源 |
| --- | --- | --- |
| 验收标准 | 数据平台 PRD 验收锚点（ACC 编号，当前 NEEDS_VERIFICATION） | docs/product/DATA-PLATFORM-PRD-V1.0.md（V1.0 基线） |
| 需求层 | REQ-01~10、角色矩阵、待决项 P-01~P-07 | docs/product/DATA-PLATFORM-PRD-V1.0.md §1.6（本文不代答） |
| 规范层 | DW-01~16 强制规则（含行列权限 DW-09、健壮性 DW-15/16、分享安全 DW-11/15） | docs/standards/data-warehouse/data-warehouse.md（APPROVED v1.1.0） |
| 任务追踪 | 迁移批次父单 | Jira ADV-84（父单）；ONES ai-demo-v2「V1.0」迭代 |
| 网关契约 | /api/bi/** 路由 + 公开链接白名单 + URL 去 ID 契约 | docs/agents/v1-admin-docs/drafts/tech-admin-gateway.md §2 |

已知注意点（实现时重点核对）：

1. 三处渲染实现（Editor / ViewPanel / PanelCanvasRenderer）必须统一过滤与身份机制（P-06），只改一处必然漏。
2. 公开链接上下文快照为空的历史链接必须经分享对话框重存补齐，token 轮换旧 URL 失效属设计行为，需在产品层明示。
3. 数据集引用统计与 datasetMetaCache fetcher 约束（§5.4）是跨服务契约，data-warehouse 侧同步实现。
4. RocketMQ 在 Boot 4.x 下自动装配失效，手动装配模式（含 ConditionalOnProperty 降级）需在 v2 模块验证后再依赖。
5. SM4 时代响应瘦身（§6.4）为性能硬纪律，新端点评审需带响应体积预算。

## 变更记录

| 版本 | 日期 | 说明 |
| --- | --- | --- |
| v1.0 | 2026-11-22 | 初版：从迁移文档形态改写为常规服务技术开发文档；BI 分析面按 v1 代码盘点落接口清单与链路纪律，数据管理面留给 docs/architecture/data-warehouse-and-bi.md |

## 事实源

- v1 参考仓库（只读，禁止修改）：C:\Users\Administrator\IdeaProjects4\ai-demo\api\data-bi\（8 个 Controller、10 个 Service、15 实体/Mapper、client/filter/config/util、application.yaml/bootstrap.yml、mapper XML），盘点日期 2026-11-22
- v1 网关路由证据（只读）：gateway/admin-gateway/src/main/resources/application.yaml（data-bi → lb://data-bi，Path=/api/bi/**）
- docs/agents/v1-admin-docs/drafts/tech-admin-api.md（技术开发文档结构基准）、tech-admin-gateway.md §2（路由表）
- docs/architecture/data/DICTIONARY.md（bi 可视化域 16 张表，字段定义唯一事实源）
- docs/architecture/data-warehouse.md（数据管理面纪律与硬纪律承接）、docs/standards/data-warehouse/data-warehouse.md（DW-01~16）
- memory/notes/bi-materialized-doris-traps.md、bi-dataset-conventions.md（BI 实测纪律来源，v1 环境绑定项使用前重新核实）
