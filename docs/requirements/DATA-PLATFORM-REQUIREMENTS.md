# 数据仓与BI看板 V1→V2 迁移 · 需求文档

> **文档码**：REQ-DATA-PLATFORM（条款编号 REQ-01…，验收编号 ACC-*）
> **版本**：v1.0（2026-11-22）
> **状态**：ACTIVE
> **范围**：ai-demo-v2 数据仓+BI 看板域需求基线（数据源/数据集/同步/物化/发布 API/看板/分享/权限/模板/驾驶舱）
> **来源**：V1 PRD v1.1 docs/01-product/PRODUCT_REQUIREMENTS.md §1/§2 + BUSINESS_RULES v1.0 BIZ-08/09/10 + 06-data-ai 三份规范（SYN v1.0 / DE v1.0 / DGO v1.0）
> **关联 Jira**：ADV-111（需求与规划）｜ADV-112（服务迁移）｜ADV-113（Docker 部署）｜ADV-114（数据字典）｜ADV-115（文档/Notion 收口）
> **性质**：V1→V2 迁移需求规划文档。全部功能域在 v2 仓库尚未实现，追踪矩阵初始态一律 NOT_IMPLEMENTED/规划态，实现交付时按 PRD-03 五态结论回填。

---

## 1. 业务目标与范围

### 1.1 目标（SPEC-PRODUCT-REQUIREMENTS-01）

| 项目 | 内容 |
|---|---|
| 业务问题 | v2 仓库缺少数据仓+BI 功能，需从 v1 迁移等价能力 |
| 目标用户 | 数据工程师、BI 分析师、运维、系统管理员（SYS_ADMIN）、数据审计员（DATA_AUDITOR）、业务员 |
| 触发条件 | Bean 2026-11-22 指令：数据仓与BI看板 V1→V2 迁移 |
| 可观察结果 | v2 微服务提供与 v1 等价的数据仓+BI 功能；Doris/SeaTunnel 沿用；微服务 Docker 部署；数据字典与文档/Notion 更新到位 |
| 事实 | v1 已有 data-warehouse（数据源/数据集/同步/物化/发布 API）与 data-bi（看板/图表/分享/权限/模板/驾驶舱）两个服务；v2 仓库当前无对应模块 |
| 假设 | v2 沿用 v1 的 BIZ-08/09/10 业务口径与 DE-01 四层建模纪律 |
| 待确认 | v2 凭据加密实现是否沿用 Cipher 系列；租户模型是否在 v2 启用（当前 v1 为单租户） |

### 1.2 纳入范围（SPEC-PRODUCT-REQUIREMENTS-02）

| 域 | 对象 | v1 参考 | v2 承接 |
|---|---|---|---|
| 数据源管理 | MySQL/PG/Doris/API 四策略 | data-warehouse | REQ-01 |
| 数据集与 SQL 数据集 | dataset / 参数化 SQL | data-warehouse | REQ-02 |
| 同步任务 | SeaTunnel CDC | data-warehouse | REQ-03 |
| 物化表 | mat_* Doris 物化 | data-warehouse | REQ-04 |
| 发布 API | 令牌自鉴权 | data-warehouse | REQ-05 |
| BI 看板与图表 | 看板/图表/草稿归属 | data-bi | REQ-06 |
| 分享链接 | 密码/上下文快照 | data-bi | REQ-07 |
| 行列权限 | 行级作用域/列级脱敏 | data-bi + RBP-04 | REQ-08 |
| 模板 | 看板模板/ZIP 导入 | data-bi | REQ-09 |
| 驾驶舱与会议看板 | 首页驾驶舱/月看板 | data-bi | REQ-10 |

### 1.3 不纳入范围

PRD v1.1 §1 已下线方向：知识库、RAG、AI Agent 平台、设备管理（独立服务形态）、会议管理、微应用管理；AI 报告功能保持挂起。终端监控、视频检测、监控告警、用户与权限基础域不在本域。

### 1.4 上下游影响

| 方向 | 对象 | 说明 |
|---|---|---|
| 下游 | java_developer ADV-112 | 本文档是服务迁移实现输入 |
| 下游 | devops_engineer ADV-113 | Docker 编排与中间件部署口径 |
| 下游 | data_engineer ADV-114 | DE-01 四层建模与数据字典登记 |
| 下游 | tech_writer ADV-115 | README/Notion 同步 |
| 上游 | Bean 业务目标 | PRD-01/02 事实源 |

---

## 2. 需求与验收标准

### REQ-01 数据源管理（MySQL/PG/Doris/API 四策略）

| 项目 | 内容 |
|---|---|
| 业务问题 | BI 分析需先接入异构数据源；v2 需承接 v1 的 MySQL/PG/Doris/API 四策略接入能力 |
| 目标用户 | 数据工程师、BI 分析师 |
| 触发条件 | 新增 BI 分析场景需先接入数据源 |
| 可观察结果 | 用户完成四类源接入后可测试连通性、维护凭据、查看引用统计与访问控制生效 |
| 事实/假设/待确认 | 事实：v1 已有 DatasourceAccessGuard 与凭据加密落库。假设：v2 沿用。待确认：v2 凭据加密实现 |

字段字典（SPEC-PRODUCT-REQUIREMENTS-05）：

| 字段 | 含义 | 来源 | 必填 | 格式 | 默认 | 保留 | 敏感级 |
|---|---|---|---|---|---|---|---|
| datasource_name | 数据源名称 | 用户输入 | 是 | ≤128 chars | — | 常驻 | 内部 |
| datasource_type | 策略类型 | 用户选择 | 是 | 枚举 MYSQL/PG/DORIS/API | — | 常驻 | 内部 |
| host | 主机地址 | 用户输入 | 除 API 型外必填 | ≤255 | — | 常驻 | 内部 |
| port | 端口 | 用户输入 | 除 API 型外必填 | 1–65535 | MYSQL 3306/PG 5432/DORIS 9030 | 常驻 | 内部 |
| username | 用户名 | 用户输入 | 除 API 型外必填 | ≤64 | — | 常驻 | 内部 |
| password | 凭据 | 用户输入 | 除 API 型外必填 | 加密落库，出参剥离 | — | 常驻 | 凭据类（DGO-01） |
| api_url | API 源地址 | 用户输入 | API 型必填 | 合法 URL，SSRF 守卫校验 | — | 常驻 | 内部 |
| auth_config | API 鉴权配置 | 用户输入 | API 型选填 | JSON，密钥群出参剥离 | — | 常驻 | 凭据类（DGO-01） |

ACC（SPEC-ACCEPTANCE-CRITERIA-01/02/04）：

| AC | Given | When | Then | 状态 |
|---|---|---|---|---|
| ACC-01-01 | 已登录有 warehouse:datasource:create 权限的用户 | 提交合法 MySQL 源（host/port/username/password 齐全） | 返回 200/201，新建记录 id 可查，password 出参不回传 | NOT_IMPLEMENTED |
| ACC-01-02 | 已登录有权限的用户 | 提交缺失 host 的 MySQL 源 | 返回校验错误（明确字段），不产生新记录 | NOT_IMPLEMENTED |
| ACC-01-03 | 已登录有权限的用户 | 对同一名称重复提交两次 | 第二次返回重复错误或幂等成功（不产生两条同名记录） | NOT_IMPLEMENTED |
| ACC-01-04 | 已登录有权限的用户 | 提交 API 源指向内网保留地址 | SSRF 守卫拒绝，返回明确错误 | NOT_IMPLEMENTED |
| ACC-01-05 | 无 warehouse:datasource:create 权限的用户 | 调用创建接口 | 返回 401/403，无新记录 | NOT_IMPLEMENTED |
| ACC-01-06 | 未登录请求 | 调用创建接口 | 返回 401，无副作用 | NOT_IMPLEMENTED |
| ACC-01-07 | 已登录有权限的用户 | 点击测试连通 | 返回连通/失败状态与耗时，不修改记录 | NOT_IMPLEMENTED |
| ACC-01-08 | 已登录有权限的用户 | 删除被数据集引用的数据源 | 返回引用冲突错误，软删不生效；无引用时软删成功且列表不再显示 | NOT_IMPLEMENTED |

### REQ-02 数据集与 SQL 数据集

| 项目 | 内容 |
|---|---|
| 业务问题 | BI 图表需要稳定数据集层承接 SQL/直连数据源查询与参数注入 |
| 目标用户 | 数据工程师、BI 分析师 |
| 触发条件 | 新建图表前需先建数据集 |
| 可观察结果 | 用户可创建直连数据集或参数化 SQL 数据集，预览返回列结构与行数据，字段可维护中文名 |
| 事实/假设/待确认 | 事实：v1 约定分组列表按 create_time DESC，分组树 ORDER BY level,name；带参数 SQL 需字段回退读取；Doris 子查询需末尾 ORDER BY+LIMIT 保序。假设：v2 沿用。待确认：v2 是否引入 schema 校验前置 |

字段字典（核心）：

| 字段 | 含义 | 来源 | 必填 | 格式 | 默认 | 保留 | 敏感级 |
|---|---|---|---|---|---|---|---|
| dataset_name | 数据集名称 | 用户输入 | 是 | ≤128 chars | — | 软删后常驻 | 内部 |
| dataset_type | 类型 | 用户选择 | 是 | 枚举 table/sql | — | 常驻 | 内部 |
| datasource_id | 关联数据源 | 系统生成 | 是 | 雪花 Long，前端字符串（BIZ-10） | — | 软删后常驻 | 内部 |
| sql_text | SQL 语句 | 用户输入 | sql 型必填 | 只读 SELECT（DE-05），阻断 DDL/DML 关键词 | — | 常驻 | 内部 |
| fields | 字段定义 | 系统提取/用户维护 | 是 | displayName/dataType 数组 | 空数组 | 常驻 | 内部 |
| params | 参数定义 | 用户配置 | 选填 | fixed/系统注入（CURRENT_USER_DEPT 等） | 空数组 | 常驻 | 内部 |
| group_id | 分组 ID | 用户选择 | 选填 | 雪花 Long 字符串 | null | 常驻 | 内部 |
| used_quantity | 引用数 | 系统统计 | 系统生成 | 区分 NULL（未被引用）与 0（BIZ-09） | null | 常驻 | 内部 |

ACC：

| AC | Given | When | Then | 状态 |
|---|---|---|---|---|
| ACC-02-01 | 有权限用户 + 可用数据源 | 创建 sql 型数据集（合法 SELECT） | 返回成功，预览返回列与行数据，行数不超过上限 | NOT_IMPLEMENTED |
| ACC-02-02 | 有权限用户 | 创建 sql 型数据集（含 DROP/DELETE/UPDATE 关键词） | 返回安全拒绝错误，不执行 SQL | NOT_IMPLEMENTED |
| ACC-02-03 | 有权限用户 | 创建带参数占位符的 SQL 数据集 | 字段提取走 info.fields 回退，不报语法错 | NOT_IMPLEMENTED |
| ACC-02-04 | 有权限用户 | 删除未被引用的数据集 | 软删成功，列表不再显示，引用统计 used_quantity 保持 NULL | NOT_IMPLEMENTED |
| ACC-02-05 | 有权限用户 | 删除已被图表引用的数据集 | 返回引用冲突错误 | NOT_IMPLEMENTED |
| ACC-02-06 | 概览卡请求 | 查询数据集总数 | 总数 = 后端同 WHERE 条件 COUNT（BIZ-09/FPF-01） | NOT_IMPLEMENTED |
| ACC-02-07 | 有权限用户 | 查询数据集列表第 1 页 | 返回默认 20 条（分页默认 10/20 上限 200，BIZ-10），Long ID 为字符串 | NOT_IMPLEMENTED |
| ACC-02-08 | 无权限用户 | 调用数据集创建/预览接口 | 返回 401/403 | NOT_IMPLEMENTED |

### REQ-03 同步任务（SeaTunnel CDC）

| 项目 | 内容 |
|---|---|
| 业务问题 | 业务库数据需持续同步到 Doris 供 BI 分析；v2 需承接 v1 的 SeaTunnel CDC 同步任务管理能力 |
| 目标用户 | 数据工程师 |
| 触发条件 | 新表需要进入 Doris 或既有同步链路变更 |
| 可观察结果 | 用户可创建/启停/重启 CDC 任务，查看作业状态与 metrics，异常任务自动退避重启 |
| 事实/假设/待确认 | 事实：v1 用三层护栏（活跃作业接管+轮询 CAS+唯一 jobName 后缀）；守卫判死阈值 15min；健康判据看 metrics 增长非 RUNNING 状态。假设：v2 沿用。待确认：v2 是否沿用 MySQL advisory lock 与守护线程池 |

状态表（SPEC-BUSINESS-PROCESS-02，覆盖正常/异常/重复/并发/超时/取消/补偿）：

| 状态 | 允许动作 | 操作者 | 前置 | 持久化数据 | 下一状态 |
|---|---|---|---|---|---|
| created | start | 有权限用户 | 数据源可用 | sync_task 行 + jobName 唯一后缀 | submitting |
| submitting | — | 系统 | 引擎 REST 可达 | sync_task.seatunnel_job_id | running / error |
| running | stop/restart | 有权限用户 | CONTROL_LOCK 持有 | sync_task.status + 作业 metrics | stopped / error |
| stopped | start | 有权限用户 | 引擎无活跃作业 | sync_task.status=stopped | submitting |
| error | restart | 系统（退避 3min×10 上限）或用户 | 锁内重读校验 | sync_task.status + 失败原因 | submitting |
| interrupted | 自动 restart | 系统 | 批次心跳停滞 15min | 批次状态 | submitting |

同步与幂等纪律（SPEC-BUSINESS-PROCESS-04/05/07）：startInternal 先查引擎活跃作业（RUNNING/CREATED/SCHEDULED/STARTING/DOING_SAVEPOINT），命中即接管不重复提交；轮询写库全部 CAS（WHERE status IN (running,syncing) AND seatunnel_job_id=期望值）；批量 restart/stop 走带锁入口；每次启动 TRUNCATE+initial 全量重灌（清幽灵行的取舍，重启风暴需用户确认）。

ACC：

| AC | Given | When | Then | 状态 |
|---|---|---|---|---|
| ACC-03-01 | 有权限用户 + 引擎可达 | 启动新 CDC 任务 | 作业提交成功，sync_task.seatunnel_job_id 写入，状态 running | NOT_IMPLEMENTED |
| ACC-03-02 | 同表已有活跃作业 | 再次启动同任务 | 接管护栏命中，不重复提交，返回已接管/已有活跃作业 | NOT_IMPLEMENTED |
| ACC-03-03 | 任务 running | 双实例同时触发 restart | 仅一个实例成功，另一个 CAS 失败并告警 | NOT_IMPLEMENTED |
| ACC-03-04 | 作业 RUNNING 但 metrics 零增长 | 连续 miss 达阈值（15min） | 状态置 error，触发退避重启 | NOT_IMPLEMENTED |
| ACC-03-05 | 引擎 REST 挂死 | 轮询状态 | 读超时返回未知，不误判为不存在；连续 miss 计数达阈值才标 error | NOT_IMPLEMENTED |
| ACC-03-06 | 有权限用户 | 批量 stop→start | 全部走 CONTROL_LOCK 串行，无双作业 | NOT_IMPLEMENTED |
| ACC-03-07 | 无权限用户 | 调用启停接口 | 返回 401/403 | NOT_IMPLEMENTED |

### REQ-04 物化表管理（mat_*）

| 项目 | 内容 |
|---|---|
| 业务问题 | BI 看板需要预聚合宽表降低查询延迟 |
| 目标用户 | 数据工程师 |
| 触发条件 | 新看板需要新物化表或既有表 schema 变更 |
| 可观察结果 | 用户可创建/刷新/修改物化表，schema 同步与数据刷新成功，列序不发生错位 |
| 事实/假设/待确认 | 事实：v1 新增列必须放 SELECT 末尾；刷新按位置 INSERT SELECT；schema 同步自动 ADD COLUMN（不带 AFTER 会错位）。假设：v2 沿用。待确认：v2 是否统一改用 AFTER 子句 |

ACC：

| AC | Given | When | Then | 状态 |
|---|---|---|---|---|
| ACC-04-01 | 有权限用户 + 可用数据集 | 创建物化表（mat_* 命名） | 表创建成功，字段与数据集对齐 | NOT_IMPLEMENTED |
| ACC-04-02 | 物化表已存在 | 追加新列到 SELECT 末尾并刷新 | schema 新列追加表尾，刷新后数据对齐 | NOT_IMPLEMENTED |
| ACC-04-03 | 物化表已存在 | 追加新列到 SELECT 中间并刷新 | 系统拒绝或明确告警，不发生数据错位 | NOT_IMPLEMENTED |
| ACC-04-04 | 物化表已有数据 | 触发 refresh | 刷新成功，行数与源一致 | NOT_IMPLEMENTED |
| ACC-04-05 | Stream Load 凭据缺失 | 执行 Excel 导入相关物化 | 返回明确错误拒绝执行（SYN-03） | NOT_IMPLEMENTED |
| ACC-04-06 | 无权限用户 | 调用物化表创建/刷新接口 | 返回 401/403 | NOT_IMPLEMENTED |

### REQ-05 发布 API

| 项目 | 内容 |
|---|---|
| 业务问题 | 外部系统需要通过 API 消费数据集或看板数据 |
| 目标用户 | BI 分析师、外部系统对接方 |
| 触发条件 | 数据集或看板需要对外发布 |
| 可观察结果 | 用户可创建发布 API 并获取令牌，外部系统持令牌调用返回数据 |
| 事实/假设/待确认 | 事实：v1 发布 API 令牌自鉴权（加盐摘要存储）；open 端点属 URL 去 ID 豁免清单（API-03）。假设：v2 沿用。待确认：v2 网关豁免白名单同步机制 |

ACC：

| AC | Given | When | Then | 状态 |
|---|---|---|---|---|
| ACC-05-01 | 有权限用户 | 创建发布 API | 返回成功与令牌（明文仅返回一次，库内存加盐摘要） | NOT_IMPLEMENTED |
| ACC-05-02 | 外部系统持有效令牌 | 调用发布 API | 返回 200 与数据，无需登录态 | NOT_IMPLEMENTED |
| ACC-05-03 | 外部系统持无效令牌 | 调用发布 API | 返回 401/403 | NOT_IMPLEMENTED |
| ACC-05-04 | 有效令牌 + 行列权限策略限制的列 | 调用发布 API | 返回数据不含受限列 | NOT_IMPLEMENTED |
| ACC-05-05 | 有权限用户 | 撤销令牌 | 令牌失效，后续调用返回 401 | NOT_IMPLEMENTED |

### REQ-06 BI 看板与图表

| 项目 | 内容 |
|---|---|
| 业务问题 | 分析师需要可视化画布组装图表形成看板 |
| 目标用户 | BI 分析师、查看者 |
| 触发条件 | 新分析场景需建看板 |
| 可观察结果 | 用户可创建看板、添加/编辑/删除图表、保存草稿、发布查看 |
| 事实/假设/待确认 | 事实：v1 图表/模板写操作校验归属（assureWriteAccess）；草稿私有；canEdit 由后端判；batch-save 上限 200。假设：v2 沿用。待确认：v2 是否沿用 SM4 全加密响应链 |

ACC：

| AC | Given | When | Then | 状态 |
|---|---|---|---|---|
| ACC-06-01 | 创建者本人 | 编辑自己的草稿看板 | 保存成功，canEdit=true | NOT_IMPLEMENTED |
| ACC-06-02 | 其他用户 | 编辑他人私有草稿 | 返回 403/归属校验失败 | NOT_IMPLEMENTED |
| ACC-06-03 | 有权限用户 | batch-save 提交 201 个图表 | 返回上限错误（上限 200，BIZ-08） | NOT_IMPLEMENTED |
| ACC-06-04 | 有权限用户 | batch-save 提交 200 个图表 | 返回成功 | NOT_IMPLEMENTED |
| ACC-06-05 | 查看者（已发布看板） | 请求图表数据 | 返回数据（sql 型忽略聚合轴，真实总数走 preview，与 v1 一致） | NOT_IMPLEMENTED |
| ACC-06-06 | 未登录用户 | 请求看板编辑接口 | 返回 401 | NOT_IMPLEMENTED |
| ACC-06-07 | 有权限用户 | 删除被看板引用的图表 | 返回引用冲突或级联提示 | NOT_IMPLEMENTED |

### REQ-07 分享链接

| 项目 | 内容 |
|---|---|
| 业务问题 | 未登录外部用户需要通过链接查看看板 |
| 目标用户 | BI 分析师（创建者）、外部查看者 |
| 触发条件 | 看板需对外分享 |
| 可观察结果 | 创建者生成带密码的分享链接，外部用户输入密码后可查看 |
| 事实/假设/待确认 | 事实：v1 密码 BCrypt；view/chart-data/filters 走 POST body 不进 URL；token 轮换旧 URL 失效（设计如此）；链接存 context_snapshot（CURRENT_USER_ID/NAME/DEPT/DEPT_AND_CHILDREN），公开查数以受信 userContext 传入；旧链接快照为空须重存补快照。假设：v2 沿用。待确认：v2 SM4 加密下链接 token 轮换周期 |

ACC：

| AC | Given | When | Then | 状态 |
|---|---|---|---|---|
| ACC-07-01 | 创建者 | 生成带密码的分享链接 | 返回链接 URL，密码 BCrypt 存储，明文密码不落库 | NOT_IMPLEMENTED |
| ACC-07-02 | 外部用户 + 正确密码 | 请求 view 端点（POST body） | 返回 200 与看板数据，URL 无密码明文 | NOT_IMPLEMENTED |
| ACC-07-03 | 外部用户 + 错误密码 | 请求 view 端点 | 返回密码错误，不泄露数据 | NOT_IMPLEMENTED |
| ACC-07-04 | 外部用户 | 在 URL query 带密码 | 系统忽略 query 中的密码，仅接受 POST body | NOT_IMPLEMENTED |
| ACC-07-05 | 数据集含 CURRENT_USER_* 参数的看板 | 创建分享链接 | 链接携带 context_snapshot，公开页正常返回数据（不因无用户身份 500） | NOT_IMPLEMENTED |
| ACC-07-06 | 旧分享链接（快照为空） | 公开访问 | 提示创建者重新生成或重存补快照，不返回 500 | NOT_IMPLEMENTED |
| ACC-07-07 | token 轮换后 | 用旧 URL 访问 | 返回失效提示（设计如此） | NOT_IMPLEMENTED |

### REQ-08 行列权限

| 项目 | 内容 |
|---|---|
| 业务问题 | 同一看板需按用户/组织维度控制可见行与列 |
| 目标用户 | BI 分析师（配置）、查看者（生效） |
| 触发条件 | 看板含组织/敏感字段维度 |
| 可观察结果 | 配置行列权限后，不同用户看到符合权限的行与列 |
| 事实/假设/待确认 | 事实：RBP-04 行级五级模型 ALL/DEPT_AND_SUB/DEPT_ONLY/SELF/CUSTOM；列级脱敏在服务端 VO 组装层完成；BI 图表与发布 API 必须绑定行列权限策略（DE-05）。假设：v2 沿用。待确认：v2 租户模型是否启用（当前单租户） |

角色×动作×对象×租户矩阵（SPEC-PRODUCT-REQUIREMENTS-03）：

| 角色 | 数据源 | 数据集 | 同步任务 | 物化表 | 发布 API | 看板/图表 | 分享链接 | 行列权限 |
|---|---|---|---|---|---|---|---|---|
| SYS_ADMIN | 查看 | 查看 | 查看 | 查看 | 查看 | 查看 | 查看 | 查看/配置 |
| 业务员（数据管理员） | 全部 CRUD | 全部 CRUD | 全部 CRUD | 全部 CRUD | 全部 CRUD | 全部 CRUD | 全部 CRUD | 全部 CRUD |
| BI 分析师 | 无（使用已有源） | 建自己的数据集/读公共 | 无 | 无 | 建自己的 | 建自己的/读已发布 | 建自己看板的 | 配置自己看板的 |
| DATA_AUDITOR | 无 | 只读 | 只读 | 只读 | 只读 | 只读 | 只读 | 只读 |
| 未登录 | 无 | 无 | 无 | 无 | 仅发布 API 令牌通道 | 无 | 仅凭有效链接+密码 | 无 |
| 跨租户（假设启用） | 拒绝 | 拒绝 | 拒绝 | 拒绝 | 拒绝 | 拒绝 | 拒绝 | 拒绝 |

ACC：

| AC | Given | When | Then | 状态 |
|---|---|---|---|---|
| ACC-08-01 | 分析师配置行级 DEPT_ONLY | 低权用户查看看板 | 返回数据仅含本部门行 | NOT_IMPLEMENTED |
| ACC-08-02 | 分析师配置列级脱敏（phone/email） | 任意用户查看 | 返回列含掩码（服务端裁剪，不依赖前端隐藏） | NOT_IMPLEMENTED |
| ACC-08-03 | 分析师未配置权限 | 查看者访问 | 按默认策略返回（ALL 或看板归属者范围，以实现为准） | NOT_IMPLEMENTED |
| ACC-08-04 | 无权限用户 | 调用行列权限配置接口 | 返回 401/403 | NOT_IMPLEMENTED |
| ACC-08-05 | 发布 API 绑定行列权限策略 | 外部系统调用 | 返回数据遵守策略 | NOT_IMPLEMENTED |

### REQ-09 模板

| 项目 | 内容 |
|---|---|
| 业务问题 | 分析师需要复用既有看板结构 |
| 目标用户 | BI 分析师 |
| 触发条件 | 新看板需基于模板创建 |
| 可观察结果 | 用户可从模板库选择导入或导出 ZIP |
| 事实/假设/待确认 | 事实：v1 模板 ZIP 导入上限 64 条目/10MB；写操作校验归属（BIZ-08）。假设：v2 沿用。待确认：v2 是否沿用 ZIP 结构与加密 |

ACC：

| AC | Given | When | Then | 状态 |
|---|---|---|---|---|
| ACC-09-01 | 有权限用户 | 导入合法 ZIP（≤64 条目 ≤10MB） | 导入成功，生成新看板草稿 | NOT_IMPLEMENTED |
| ACC-09-02 | 有权限用户 | 导入 >64 条目或 >10MB ZIP | 返回上限错误 | NOT_IMPLEMENTED |
| ACC-09-03 | 有权限用户 | 导出看板为 ZIP | 返回 ZIP 文件 | NOT_IMPLEMENTED |
| ACC-09-04 | 其他用户 | 编辑系统默认模板 | 返回只读错误（系统默认模板整条只读口径参照 BIZ-06 模式） | NOT_IMPLEMENTED |

### REQ-10 驾驶舱与会议看板

| 项目 | 内容 |
|---|---|
| 业务问题 | 运维/管理需要首页驾驶舱与月看板汇总关键指标 |
| 目标用户 | 运维、管理者 |
| 触发条件 | 登录进入首页或打开月看板 |
| 可观察结果 | 用户看到首页驾驶舱指标卡与会议月看板，数据与组织过滤一致 |
| 事实/假设/待确认 | 事实：v1 首页驾驶舱 54+ 参数化 SQL 数据集；命名约定首页统计-{指标}-{范围}-{窗口}；输出三列 stat_name/stat_value/stat_unit；月看板响应瘦身（预计算 orgNames，不下发 rooms）；面板过滤在 ViewPanel 与 Editor 两处生效，PanelCanvasRenderer 未覆盖（历史遗留）。假设：v2 沿用口径。待确认：v2 是否统一渲染实现消除三处过滤差异 |

ACC：

| AC | Given | When | Then | 状态 |
|---|---|---|---|---|
| ACC-10-01 | 已登录用户 | 打开首页驾驶舱 | 指标卡返回数据，组织过滤按用户 orgId/orgIds 生效 | NOT_IMPLEMENTED |
| ACC-10-02 | 已登录用户 | 打开会议月看板 | 返回瘦身响应（不含 rooms 明细），按天下钻正常 | NOT_IMPLEMENTED |
| ACC-10-03 | 数据集为空窗口 | 查询占比类指标 | 返回单行 NULL 值（Doris 除零行为），不报错 | NOT_IMPLEMENTED |
| ACC-10-04 | 已登录用户 | 在查看页配置面板过滤 | 过滤在 ViewPanel 生效，Editor 与 ViewPanel 结果一致 | NOT_IMPLEMENTED |
| ACC-10-05 | 未登录用户 | 打开首页驾驶舱 | 返回 401 或跳登录页 | NOT_IMPLEMENTED |

---

## 3. 非功能要求（SPEC-PRODUCT-REQUIREMENTS-06）

| 项目 | 要求 | 待确认 |
|---|---|---|
| 响应加密 | v1 使用 SM4 全加密；v2 是否沿用由 Architecture 决定 | 是（P-03） |
| 分页 | 默认 10/20，上限 200（BIZ-10） | 否 |
| ID 传输 | Long 雪花 ID 前端一律字符串（BIZ-10/JAVA-09） | 否 |
| 时间展示 | YYYY-MM-DD HH:mm（BIZ-10） | 否 |
| 性能预算 | v1 实测参考：SM4 全加密时 10MB 响应网关加密 12-14s、浏览器解密约 5s/MB；v2 预算未定 | 是（P-07） |
| 可用性 | 未定 | 是（P-07） |
| 数据保留 | 物化表/CDC 目标表按 DE-01 分层常驻；vqa 数据保留周期由 VqaDataRetentionTask 管理（非本域） | 否 |

---

## 4. 需求追踪矩阵（PRD-03）

v2 当前全部为规划态（NOT_IMPLEMENTED）。实现交付时按五态结论回填：IMPLEMENTED / PARTIALLY_IMPLEMENTED / NOT_IMPLEMENTED / NEEDS_VERIFICATION / NOT_APPLICABLE，结论须落到代码/API/测试证据（QD-06），禁止仅凭文件名或函数名判定已实现。

| REQ | 页面/路由 | 组件 | API（网关路径，v1 参考形态） | 权限码（语义，待 v2 定版） | 测试证据 | 结论 |
|---|---|---|---|---|---|---|
| REQ-01 | 数据源管理页 | 待设计 | /api/warehouse/datasource/** | warehouse:datasource:* | 待设计/待实现 | NOT_IMPLEMENTED |
| REQ-02 | 数据集管理页 | 待设计 | /api/warehouse/dataset/** | warehouse:dataset:* | 待设计/待实现 | NOT_IMPLEMENTED |
| REQ-03 | 同步任务页 | 待设计 | /api/warehouse/sync/** | warehouse:sync:* | 待设计/待实现 | NOT_IMPLEMENTED |
| REQ-04 | 物化表页 | 待设计 | /api/warehouse/materialized/** | warehouse:materialized:* | 待设计/待实现 | NOT_IMPLEMENTED |
| REQ-05 | 发布 API 页 | 待设计 | /api/warehouse/publish/** | warehouse:publish:* | 待设计/待实现 | NOT_IMPLEMENTED |
| REQ-06 | BI 编辑器/查看页 | 待设计 | /api/bi/panel/**, /api/bi/chart/** | bi:panel:*, bi:chart:* | 待设计/待实现 | NOT_IMPLEMENTED |
| REQ-07 | 分享链接页 | 待设计 | /api/bi/link/**, /view/{linkId}/** | bi:link:* | 待设计/待实现 | NOT_IMPLEMENTED |
| REQ-08 | 行列权限配置 | 待设计 | /api/bi/perm/** | bi:perm:* | 待设计/待实现 | NOT_IMPLEMENTED |
| REQ-09 | 模板库 | 待设计 | /api/bi/template/** | bi:template:* | 待设计/待实现 | NOT_IMPLEMENTED |
| REQ-10 | 首页驾驶舱/月看板 | 待设计 | /api/bi/panel/home/**, /api/bi/chart/month/** | bi:panel:home:* | 待设计/待实现 | NOT_IMPLEMENTED |

---

## 5. 需求→故事→流程→数据/权限→AC 追踪链

| REQ | 关键故事（规划态） | 关键流程 | 数据/权限 | ACC 映射 |
|---|---|---|---|---|
| REQ-01 | 接入四类数据源 | 连通测试→凭据加密→引用校验→软删 | 字段字典 §2；角色矩阵 REQ-08 节 | ACC-01-01~08 |
| REQ-02 | 建数据集/SQL 数据集 | SQL 校验→字段提取→预览→引用统计 | 字段字典 §2；权限码 warehouse:dataset:* | ACC-02-01~08 |
| REQ-03 | 建/启停 CDC 任务 | 提交→轮询→接管→退避重启→补偿 | 状态表 §2；权限码 warehouse:sync:* | ACC-03-01~07 |
| REQ-04 | 建/刷新物化表 | schema 同步→数据刷新→列序对齐 | mat_* 命名（SYN-03） | ACC-04-01~06 |
| REQ-05 | 建发布 API 与令牌 | 令牌生成→自鉴权调用→撤销 | 加盐摘要存储（DGO-01） | ACC-05-01~05 |
| REQ-06 | 建看板/图表/草稿 | 编辑→保存→发布→查看 | assureWriteAccess + canEdit 后端判（BIZ-08） | ACC-06-01~07 |
| REQ-07 | 生成分享链接 | 生成→密码校验→POST body 查数→快照 | BCrypt + context_snapshot | ACC-07-01~07 |
| REQ-08 | 配置行列权限 | 五级行级模型 + 列级脱敏 | RBP-04 + DGO-07 | ACC-08-01~05 |
| REQ-09 | 模板导入导出 | ZIP 校验→导入→生成草稿 | 上限 64 条目/10MB | ACC-09-01~04 |
| REQ-10 | 首页驾驶舱/月看板 | 指标卡→瘦身响应→面板过滤 | 参数化 SQL + orgId/orgIds 注入 | ACC-10-01~05 |

---

## 6. 待决项与依赖

| 编号 | 内容 | 影响 | 责任 | 状态 |
|---|---|---|---|---|
| P-01 | v2 凭据加密实现（是否沿用 Cipher 系列） | REQ-01 字段字典 | java_developer/Architecture | 待确认 |
| P-02 | v2 租户模型是否启用 | REQ-08 矩阵跨租户行 | Architecture/Bean | 待确认（当前假设单租户） |
| P-03 | v2 SM4 全加密响应链是否沿用 | REQ-06/07/10 + 非功能 | Architecture | 待确认 |
| P-04 | 物化表 schema 同步是否统一 AFTER 子句 | REQ-04 | java_developer | 待确认 |
| P-05 | 发布 API 网关豁免白名单同步机制 | REQ-05 | Architecture/devops | 待确认 |
| P-06 | 三处渲染面（Editor/ViewPanel/PanelCanvasRenderer）过滤是否统一 | REQ-10 | 前端/Architecture | 待确认 |
| P-07 | 性能与可用性预算 | 非功能 | Architecture/Bean | 待确认 |

待决项均为技术实现层（P-01~P-07），无业务策略阻塞；未获用户明确前不编造 SLA 或预算数值（SPEC-PRODUCT-REQUIREMENTS-06）。业务规则口径（BIZ-08/09/10）已由 v1 正式文件承袭，不属待决项。

---

## 7. 关联与变更记录

| 版本 | 日期 | 说明 | 责任人 | 批准来源 |
|---|---|---|---|---|
| v1.0 | 2026-11-22 | 初版：数据仓+BI 域 REQ-01~10 与 ACC 基线 | product_manager | Bean 2026-11-22 指令（Jira ADV-111） |

关联文档：

- V1 PRD v1.1：C:/Users/Administrator/IdeaProjects4/ai-demo/docs/01-product/PRODUCT_REQUIREMENTS.md（只读参考）
- V1 BUSINESS_RULES v1.0：C:/Users/Administrator/IdeaProjects4/ai-demo/docs/01-product/BUSINESS_RULES.md（只读参考）
- V1 数据同步规范 SYN v1.0：C:/Users/Administrator/IdeaProjects4/ai-demo/docs/06-data-ai/DATA_SYNC.md（只读参考）
- V1 数据工程规范 DE v1.0：C:/Users/Administrator/IdeaProjects4/ai-demo/docs/06-data-ai/DATA_ENGINEERING_STANDARDS.md（只读参考）
- V1 数据治理规范 DGO v1.0：C:/Users/Administrator/IdeaProjects4/ai-demo/docs/06-data-ai/DATA_GOVERNANCE.md（只读参考）
- V1 RBAC 与数据权限 RBP v1.0：C:/Users/Administrator/IdeaProjects4/ai-demo/docs/15-domain-engineering/RBAC_AND_DATA_PERMISSION.md（只读参考）
- v2 产品规范：docs/standards/product/（STD-PRODUCT v1.0 / SPEC-PRODUCT-REQUIREMENTS v1.0 / SPEC-ACCEPTANCE-CRITERIA v1.0 / SPEC-BUSINESS-PROCESS v1.0 / SPEC-USER-STORIES v1.0，均 APPROVED）

