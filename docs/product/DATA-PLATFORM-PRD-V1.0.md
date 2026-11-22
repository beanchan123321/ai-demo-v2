# 数据仓与BI看板 · 产品需求文档（PRD）

> **文档码**：PRD-DATA-PLATFORM
> **版本**：v1.0（2026-11-22）
> **状态**：ACTIVE
> **性质**：**V1.0 基线文档（需求+产品方案合并版）**
> **能力锚点**：企业智能中枢六大能力中的「数据治理」与「数据分析」；发布 API 与驾驶舱为「AI 决策」「智能监控」提供数据底座（口径唯一来源：根 AGENTS.md「项目定位」段）
> **合并来源**：本文由 REQ-DATA-PLATFORM v1.0（docs/requirements/DATA-PLATFORM-REQUIREMENTS.md）与 PROD-DATA-PLATFORM v1.0（docs/product/PRODUCT-SCHEME-DATA-PLATFORM.md）合并而成（Bean 2026-11-22 指令，V1.0 迭代基线；项目当前版本定位 V1.0）。合并为整合而非摘要，两源文档全部表格、编号体系、字段字典、验收条款完整保留，编号不变。
> **关联迭代**：ONES ai-demo-v2 项目「V1.0」迭代（4fKEjVjw）；交付单：ONES ADV-15（迭代建立/工单归集/PRD 统筹）、ADV-16（技术文档服务化改写）；历史 Jira（已随 ONES 迁移弃用）：ADV-111（需求与规划）｜ADV-112（服务迁移）｜ADV-113（Docker 部署）｜ADV-114（数据字典）｜ADV-115（文档/Notion 收口）
> **技术方案层**：保持独立，见 docs/architecture/data-warehouse.md 与 docs/architecture/data-bi.md（TECH 章节）
> **实施状态声明**：本域服务模块已随 2026-11-22 DW/BI 迁移批次入库 v2 仓库（api/data-warehouse、api/data-bi，test-compile 通过），功能验收尚未执行；§1.2~1.3 ACC 条款与 §1.4 追踪矩阵结论初始态一律 NEEDS_VERIFICATION，验收执行后按五态结论回填。文档存在不等于验收通过。

---

## 1. 需求基线

本部分承接原需求层 REQ-DATA-PLATFORM v1.0 全部实质内容（业务目标/纳入与不纳入范围/REQ-01~10 全文/ACC 验收标准全文/字段字典/待决项 P-01~P-07/追踪矩阵）。以下除标题编号外的章节编号（1.1、1.2、REQ-01~10、ACC-xx-xx、P-xx）与原需求层一致。

### 1.1 业务目标与范围

#### 1.1.1 目标（SPEC-PRODUCT-REQUIREMENTS-01）

| 项目 | 内容 |
|---|---|
| 业务问题 | v2 仓库缺少数据仓+BI 功能，需从 v1 迁移等价能力 |
| 目标用户 | 数据工程师、BI 分析师、运维、系统管理员（SYS_ADMIN）、数据审计员（DATA_AUDITOR）、业务员 |
| 触发条件 | Bean 2026-11-22 指令：数据仓与BI看板 V1→V2 迁移 |
| 可观察结果 | v2 微服务提供与 v1 等价的数据仓+BI 功能；Doris/SeaTunnel 沿用；微服务 Docker 部署；数据字典与文档/Notion 更新到位 |
| 事实 | v1 已有 data-warehouse（数据源/数据集/同步/物化/发布 API）与 data-bi（看板/图表/分享/权限/模板/驾驶舱）两个服务；v2 已于 2026-11-22 完成同构迁移入库（api/data-warehouse、api/data-bi） |
| 假设 | v2 沿用 v1 的 BIZ-08/09/10 业务口径与 DE-01 四层建模纪律 |
| 待确认 | v2 凭据加密实现是否沿用 Cipher 系列；租户模型是否在 v2 启用（当前 v1 为单租户） |

#### 1.1.2 纳入范围（SPEC-PRODUCT-REQUIREMENTS-02）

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

#### 1.1.3 不纳入范围

PRD v1.1 §1 已下线方向：知识库、RAG、AI Agent 平台、设备管理（独立服务形态）、会议管理、微应用管理；AI 报告功能保持挂起。终端监控、视频检测、监控告警、用户与权限基础域不在本域。

#### 1.1.4 上下游影响

| 方向 | 对象 | 说明 |
|---|---|---|
| 下游 | java_developer ADV-112 | 本文档是服务迁移实现输入 |
| 下游 | devops_engineer ADV-113 | Docker 编排与中间件部署口径 |
| 下游 | data_engineer ADV-114 | DE-01 四层建模与数据字典登记 |
| 下游 | tech_writer ADV-115 | README/Notion 同步 |
| 上游 | Bean 业务目标 | PRD-01/02 事实源 |

### 1.2 需求与验收标准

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
| ACC-01-01 | 已登录有 warehouse:datasource:create 权限的用户 | 提交合法 MySQL 源（host/port/username/password 齐全） | 返回 200/201，新建记录 id 可查，password 出参不回传 | NEEDS_VERIFICATION |
| ACC-01-02 | 已登录有权限的用户 | 提交缺失 host 的 MySQL 源 | 返回校验错误（明确字段），不产生新记录 | NEEDS_VERIFICATION |
| ACC-01-03 | 已登录有权限的用户 | 对同一名称重复提交两次 | 第二次返回重复错误或幂等成功（不产生两条同名记录） | NEEDS_VERIFICATION |
| ACC-01-04 | 已登录有权限的用户 | 提交 API 源指向内网保留地址 | SSRF 守卫拒绝，返回明确错误 | NEEDS_VERIFICATION |
| ACC-01-05 | 无 warehouse:datasource:create 权限的用户 | 调用创建接口 | 返回 401/403，无新记录 | NEEDS_VERIFICATION |
| ACC-01-06 | 未登录请求 | 调用创建接口 | 返回 401，无副作用 | NEEDS_VERIFICATION |
| ACC-01-07 | 已登录有权限的用户 | 点击测试连通 | 返回连通/失败状态与耗时，不修改记录 | NEEDS_VERIFICATION |
| ACC-01-08 | 已登录有权限的用户 | 删除被数据集引用的数据源 | 返回引用冲突错误，软删不生效；无引用时软删成功且列表不再显示 | NEEDS_VERIFICATION |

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
| ACC-02-01 | 有权限用户 + 可用数据源 | 创建 sql 型数据集（合法 SELECT） | 返回成功，预览返回列与行数据，行数不超过上限 | NEEDS_VERIFICATION |
| ACC-02-02 | 有权限用户 | 创建 sql 型数据集（含 DROP/DELETE/UPDATE 关键词） | 返回安全拒绝错误，不执行 SQL | NEEDS_VERIFICATION |
| ACC-02-03 | 有权限用户 | 创建带参数占位符的 SQL 数据集 | 字段提取走 info.fields 回退，不报语法错 | NEEDS_VERIFICATION |
| ACC-02-04 | 有权限用户 | 删除未被引用的数据集 | 软删成功，列表不再显示，引用统计 used_quantity 保持 NULL | NEEDS_VERIFICATION |
| ACC-02-05 | 有权限用户 | 删除已被图表引用的数据集 | 返回引用冲突错误 | NEEDS_VERIFICATION |
| ACC-02-06 | 概览卡请求 | 查询数据集总数 | 总数 = 后端同 WHERE 条件 COUNT（BIZ-09/FPF-01） | NEEDS_VERIFICATION |
| ACC-02-07 | 有权限用户 | 查询数据集列表第 1 页 | 返回默认 20 条（分页默认 10/20 上限 200，BIZ-10），Long ID 为字符串 | NEEDS_VERIFICATION |
| ACC-02-08 | 无权限用户 | 调用数据集创建/预览接口 | 返回 401/403 | NEEDS_VERIFICATION |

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
| ACC-03-01 | 有权限用户 + 引擎可达 | 启动新 CDC 任务 | 作业提交成功，sync_task.seatunnel_job_id 写入，状态 running | NEEDS_VERIFICATION |
| ACC-03-02 | 同表已有活跃作业 | 再次启动同任务 | 接管护栏命中，不重复提交，返回已接管/已有活跃作业 | NEEDS_VERIFICATION |
| ACC-03-03 | 任务 running | 双实例同时触发 restart | 仅一个实例成功，另一个 CAS 失败并告警 | NEEDS_VERIFICATION |
| ACC-03-04 | 作业 RUNNING 但 metrics 零增长 | 连续 miss 达阈值（15min） | 状态置 error，触发退避重启 | NEEDS_VERIFICATION |
| ACC-03-05 | 引擎 REST 挂死 | 轮询状态 | 读超时返回未知，不误判为不存在；连续 miss 计数达阈值才标 error | NEEDS_VERIFICATION |
| ACC-03-06 | 有权限用户 | 批量 stop→start | 全部走 CONTROL_LOCK 串行，无双作业 | NEEDS_VERIFICATION |
| ACC-03-07 | 无权限用户 | 调用启停接口 | 返回 401/403 | NEEDS_VERIFICATION |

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
| ACC-04-01 | 有权限用户 + 可用数据集 | 创建物化表（mat_* 命名） | 表创建成功，字段与数据集对齐 | NEEDS_VERIFICATION |
| ACC-04-02 | 物化表已存在 | 追加新列到 SELECT 末尾并刷新 | schema 新列追加表尾，刷新后数据对齐 | NEEDS_VERIFICATION |
| ACC-04-03 | 物化表已存在 | 追加新列到 SELECT 中间并刷新 | 系统拒绝或明确告警，不发生数据错位 | NEEDS_VERIFICATION |
| ACC-04-04 | 物化表已有数据 | 触发 refresh | 刷新成功，行数与源一致 | NEEDS_VERIFICATION |
| ACC-04-05 | Stream Load 凭据缺失 | 执行 Excel 导入相关物化 | 返回明确错误拒绝执行（SYN-03） | NEEDS_VERIFICATION |
| ACC-04-06 | 无权限用户 | 调用物化表创建/刷新接口 | 返回 401/403 | NEEDS_VERIFICATION |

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
| ACC-05-01 | 有权限用户 | 创建发布 API | 返回成功与令牌（明文仅返回一次，库内存加盐摘要） | NEEDS_VERIFICATION |
| ACC-05-02 | 外部系统持有效令牌 | 调用发布 API | 返回 200 与数据，无需登录态 | NEEDS_VERIFICATION |
| ACC-05-03 | 外部系统持无效令牌 | 调用发布 API | 返回 401/403 | NEEDS_VERIFICATION |
| ACC-05-04 | 有效令牌 + 行列权限策略限制的列 | 调用发布 API | 返回数据不含受限列 | NEEDS_VERIFICATION |
| ACC-05-05 | 有权限用户 | 撤销令牌 | 令牌失效，后续调用返回 401 | NEEDS_VERIFICATION |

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
| ACC-06-01 | 创建者本人 | 编辑自己的草稿看板 | 保存成功，canEdit=true | NEEDS_VERIFICATION |
| ACC-06-02 | 其他用户 | 编辑他人私有草稿 | 返回 403/归属校验失败 | NEEDS_VERIFICATION |
| ACC-06-03 | 有权限用户 | batch-save 提交 201 个图表 | 返回上限错误（上限 200，BIZ-08） | NEEDS_VERIFICATION |
| ACC-06-04 | 有权限用户 | batch-save 提交 200 个图表 | 返回成功 | NEEDS_VERIFICATION |
| ACC-06-05 | 查看者（已发布看板） | 请求图表数据 | 返回数据（sql 型忽略聚合轴，真实总数走 preview，与 v1 一致） | NEEDS_VERIFICATION |
| ACC-06-06 | 未登录用户 | 请求看板编辑接口 | 返回 401 | NEEDS_VERIFICATION |
| ACC-06-07 | 有权限用户 | 删除被看板引用的图表 | 返回引用冲突或级联提示 | NEEDS_VERIFICATION |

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
| ACC-07-01 | 创建者 | 生成带密码的分享链接 | 返回链接 URL，密码 BCrypt 存储，明文密码不落库 | NEEDS_VERIFICATION |
| ACC-07-02 | 外部用户 + 正确密码 | 请求 view 端点（POST body） | 返回 200 与看板数据，URL 无密码明文 | NEEDS_VERIFICATION |
| ACC-07-03 | 外部用户 + 错误密码 | 请求 view 端点 | 返回密码错误，不泄露数据 | NEEDS_VERIFICATION |
| ACC-07-04 | 外部用户 | 在 URL query 带密码 | 系统忽略 query 中的密码，仅接受 POST body | NEEDS_VERIFICATION |
| ACC-07-05 | 数据集含 CURRENT_USER_* 参数的看板 | 创建分享链接 | 链接携带 context_snapshot，公开页正常返回数据（不因无用户身份 500） | NEEDS_VERIFICATION |
| ACC-07-06 | 旧分享链接（快照为空） | 公开访问 | 提示创建者重新生成或重存补快照，不返回 500 | NEEDS_VERIFICATION |
| ACC-07-07 | token 轮换后 | 用旧 URL 访问 | 返回失效提示（设计如此） | NEEDS_VERIFICATION |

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
| ACC-08-01 | 分析师配置行级 DEPT_ONLY | 低权用户查看看板 | 返回数据仅含本部门行 | NEEDS_VERIFICATION |
| ACC-08-02 | 分析师配置列级脱敏（phone/email） | 任意用户查看 | 返回列含掩码（服务端裁剪，不依赖前端隐藏） | NEEDS_VERIFICATION |
| ACC-08-03 | 分析师未配置权限 | 查看者访问 | 按默认策略返回（ALL 或看板归属者范围，以实现为准） | NEEDS_VERIFICATION |
| ACC-08-04 | 无权限用户 | 调用行列权限配置接口 | 返回 401/403 | NEEDS_VERIFICATION |
| ACC-08-05 | 发布 API 绑定行列权限策略 | 外部系统调用 | 返回数据遵守策略 | NEEDS_VERIFICATION |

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
| ACC-09-01 | 有权限用户 | 导入合法 ZIP（≤64 条目 ≤10MB） | 导入成功，生成新看板草稿 | NEEDS_VERIFICATION |
| ACC-09-02 | 有权限用户 | 导入 >64 条目或 >10MB ZIP | 返回上限错误 | NEEDS_VERIFICATION |
| ACC-09-03 | 有权限用户 | 导出看板为 ZIP | 返回 ZIP 文件 | NEEDS_VERIFICATION |
| ACC-09-04 | 其他用户 | 编辑系统默认模板 | 返回只读错误（系统默认模板整条只读口径参照 BIZ-06 模式） | NEEDS_VERIFICATION |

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
| ACC-10-01 | 已登录用户 | 打开首页驾驶舱 | 指标卡返回数据，组织过滤按用户 orgId/orgIds 生效 | NEEDS_VERIFICATION |
| ACC-10-02 | 已登录用户 | 打开会议月看板 | 返回瘦身响应（不含 rooms 明细），按天下钻正常 | NEEDS_VERIFICATION |
| ACC-10-03 | 数据集为空窗口 | 查询占比类指标 | 返回单行 NULL 值（Doris 除零行为），不报错 | NEEDS_VERIFICATION |
| ACC-10-04 | 已登录用户 | 在查看页配置面板过滤 | 过滤在 ViewPanel 生效，Editor 与 ViewPanel 结果一致 | NEEDS_VERIFICATION |
| ACC-10-05 | 未登录用户 | 打开首页驾驶舱 | 返回 401 或跳登录页 | NEEDS_VERIFICATION |

### 1.3 非功能要求（SPEC-PRODUCT-REQUIREMENTS-06）

| 项目 | 要求 | 待确认 |
|---|---|---|
| 响应加密 | v1 使用 SM4 全加密；v2 是否沿用由 Architecture 决定 | 是（P-03） |
| 分页 | 默认 10/20，上限 200（BIZ-10） | 否 |
| ID 传输 | Long 雪花 ID 前端一律字符串（BIZ-10/JAVA-09） | 否 |
| 时间展示 | YYYY-MM-DD HH:mm（BIZ-10） | 否 |
| 性能预算 | v1 实测参考：SM4 全加密时 10MB 响应网关加密 12-14s、浏览器解密约 5s/MB；v2 预算未定 | 是（P-07） |
| 可用性 | 未定 | 是（P-07） |
| 数据保留 | 物化表/CDC 目标表按 DE-01 分层常驻；vqa 数据保留周期由 VqaDataRetentionTask 管理（非本域） | 否 |

### 1.4 需求追踪矩阵（PRD-03）

模块已入库（2026-11-22）但功能验收未执行，全部 REQ 结论初始态 NEEDS_VERIFICATION。验收执行后按五态结论回填：IMPLEMENTED / PARTIALLY_IMPLEMENTED / NOT_IMPLEMENTED / NEEDS_VERIFICATION / NOT_APPLICABLE，结论须落到代码/API/测试证据（QD-06），禁止仅凭文件名或函数名判定已实现。

| REQ | 页面/路由 | 组件 | API（网关路径，v1 参考形态） | 权限码（语义，待 v2 定版） | 测试证据 | 结论 |
|---|---|---|---|---|---|---|
| REQ-01 | 数据源管理页 | 待设计 | /api/warehouse/datasource/** | warehouse:datasource:* | 待设计/待实现 | NEEDS_VERIFICATION |
| REQ-02 | 数据集管理页 | 待设计 | /api/warehouse/dataset/** | warehouse:dataset:* | 待设计/待实现 | NEEDS_VERIFICATION |
| REQ-03 | 同步任务页 | 待设计 | /api/warehouse/sync/** | warehouse:sync:* | 待设计/待实现 | NEEDS_VERIFICATION |
| REQ-04 | 物化表页 | 待设计 | /api/warehouse/materialized/** | warehouse:materialized:* | 待设计/待实现 | NEEDS_VERIFICATION |
| REQ-05 | 发布 API 页 | 待设计 | /api/warehouse/publish/** | warehouse:publish:* | 待设计/待实现 | NEEDS_VERIFICATION |
| REQ-06 | BI 编辑器/查看页 | 待设计 | /api/bi/panel/**, /api/bi/chart/** | bi:panel:*, bi:chart:* | 待设计/待实现 | NEEDS_VERIFICATION |
| REQ-07 | 分享链接页 | 待设计 | /api/bi/link/**, /view/{linkId}/** | bi:link:* | 待设计/待实现 | NEEDS_VERIFICATION |
| REQ-08 | 行列权限配置 | 待设计 | /api/bi/perm/** | bi:perm:* | 待设计/待实现 | NEEDS_VERIFICATION |
| REQ-09 | 模板库 | 待设计 | /api/bi/template/** | bi:template:* | 待设计/待实现 | NEEDS_VERIFICATION |
| REQ-10 | 首页驾驶舱/月看板 | 待设计 | /api/bi/panel/home/**, /api/bi/chart/month/** | bi:panel:home:* | 待设计/待实现 | NEEDS_VERIFICATION |

### 1.5 需求→故事→流程→数据/权限→AC 追踪链

| REQ | 关键故事 | 关键流程 | 数据/权限 | ACC 映射 |
|---|---|---|---|---|
| REQ-01 | 接入四类数据源 | 连通测试→凭据加密→引用校验→软删 | 字段字典 REQ-01 节；角色矩阵 REQ-08 节 | ACC-01-01~08 |
| REQ-02 | 建数据集/SQL 数据集 | SQL 校验→字段提取→预览→引用统计 | 字段字典 REQ-02 节；权限码 warehouse:dataset:* | ACC-02-01~08 |
| REQ-03 | 建/启停 CDC 任务 | 提交→轮询→接管→退避重启→补偿 | 状态表 REQ-03 节；权限码 warehouse:sync:* | ACC-03-01~07 |
| REQ-04 | 建/刷新物化表 | schema 同步→数据刷新→列序对齐 | mat_* 命名（SYN-03） | ACC-04-01~06 |
| REQ-05 | 建发布 API 与令牌 | 令牌生成→自鉴权调用→撤销 | 加盐摘要存储（DGO-01） | ACC-05-01~05 |
| REQ-06 | 建看板/图表/草稿 | 编辑→保存→发布→查看 | assureWriteAccess + canEdit 后端判（BIZ-08） | ACC-06-01~07 |
| REQ-07 | 生成分享链接 | 生成→密码校验→POST body 查数→快照 | BCrypt + context_snapshot | ACC-07-01~07 |
| REQ-08 | 配置行列权限 | 五级行级模型 + 列级脱敏 | RBP-04 + DGO-07 | ACC-08-01~05 |
| REQ-09 | 模板导入导出 | ZIP 校验→导入→生成草稿 | 上限 64 条目/10MB | ACC-09-01~04 |
| REQ-10 | 首页驾驶舱/月看板 | 指标卡→瘦身响应→面板过滤 | 参数化 SQL + orgId/orgIds 注入 | ACC-10-01~05 |

### 1.6 待决项与依赖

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

## 2. 产品方案

本部分承接原产品方案层 PROD-DATA-PLATFORM v1.0 全部实质内容（产品全景/功能地图 PROD-F-01~10/功能明细/角色旅程/角色权限/追溯总表）。功能编号 PROD-F-xx 自持；验收标准全文已在第 1 部分，本部分功能节只保留锚点回指（REQ↔ACC↔PROD-F 在本文内互链，不再跨文件跳转）。

### 2.1 一句话定位

数据仓与BI看板域为企业提供「数据接入 → 数据加工 → 数据分析 → 数据分发」全链路产品能力：数据工程师把异构业务库数据接入数仓并加工为可用数据资产，BI 分析师基于资产搭建看板并按权限分发，管理者通过驾驶舱和发布 API 消费数据。

### 2.2 功能地图（REQ-01~10 全覆盖）

| 功能编号 | 功能名 | 一句话产品价值 | 主入口（V1 页面承接） | 需求层锚点 | 验收锚点 |
|---|---|---|---|---|---|
| PROD-F-01 | 数据源管理 | 四类异构数据源统一接入与连通管理 | 数据仓库 · 数据源（菜单 852） | REQ-01 | ACC-01-01~08 |
| PROD-F-02 | 数据集与 SQL 数据集 | 数据资产层：直连/参数化 SQL 数据集供图表消费 | 数据仓库 · 数据集（菜单 853） | REQ-02 | ACC-02-01~08 |
| PROD-F-03 | 同步任务 | 业务库数据持续同步进 Doris 数仓 | 数据仓库 · 数据同步（菜单 854）+ SeaTunnel 监控（菜单 855） | REQ-03 | ACC-03-01~07 |
| PROD-F-04 | 物化表管理 | 预聚合宽表支撑看板低延迟查询 | 数据仓库 · 物化表配置（菜单 856） | REQ-04 | ACC-04-01~06 |
| PROD-F-05 | 发布 API | 数据/看板以令牌鉴权 API 对外供给 | 数据集页「发布 API」入口（页内功能，无独立菜单） | REQ-05 | ACC-05-01~05 |
| PROD-F-06 | BI 看板与图表 | 可视化画布组装图表形成看板 | 驾驶舱 · 驾驶舱管理（菜单 858）+ 大屏编辑器（菜单 859） | REQ-06 | ACC-06-01~07 |
| PROD-F-07 | 分享链接 | 看板免登录对外分享 | 大屏编辑器「分享」入口 | REQ-07 | ACC-07-01~07 |
| PROD-F-08 | 行列权限 | 同一看板按人/按组织控制可见行列 | 驾驶舱 · 数据权限配置（菜单 364000000010000001） | REQ-08 | ACC-08-01~05 |
| PROD-F-09 | 模板 | 看板结构复用：模板库导入导出 | 驾驶舱 · 模板管理（菜单 860） | REQ-09 | ACC-09-01~04 |
| PROD-F-10 | 驾驶舱与会议看板 | 首页驾驶舱指标卡与会议月看板 | 登录后首页驾驶舱 + 会议月看板 | REQ-10 | ACC-10-01~05 |

菜单编号口径：850 数据仓库（顶级目录）→ 854 数据同步 / 855 SeaTunnel监控 / 856 物化表配置；857 驾驶舱（顶级目录）→ 852 数据源 / 853 数据集（v2 种子现挂 857 下）与 858 驾驶舱管理 / 859 大屏编辑器 / 860 模板管理；另有数据权限配置菜单 364000000010000001。v1 历史上 852/853 曾属 850 体系，v2 种子与 ADV-78 迁移结论为现口径；后续若菜单树重排，以数据字典 sys_menu 为准同步本文。

### 2.3 版本边界

- V1 范围 = 本功能地图 10 项功能（等价迁移）；不纳入：知识库/RAG、AI Agent 平台、设备管理、会议管理、微应用管理、AI 报告（挂起），终端监控/视频检测/监控告警/用户权限基础域也不在本域（第 1 部分 §1.1.3）。
- V2 已完成服务模块迁移入库（2026-11-22）：功能验收尚未执行，验收执行以第 1 部分 ACC 实测结论回填为准。

### 2.4 功能明细（PROD-F-01~10）

每节按「用户故事 / 使用场景 → 核心功能点 → 页面与入口 → 验收标准位置 → 角色权限」组织；验收标准全文在第 1 部分，本部分只给锚点。

#### 2.4.1 PROD-F-01 数据源管理（REQ-01）

**用户故事**：作为数据工程师，我要把 MySQL/PG/Doris/API 四类数据源接入平台并确认连通，以便后续数据集有稳定的取数来源。

**使用场景**：新分析场景立项后第一件事是接入业务库；API 型源对接外部系统接口。

**核心功能点**：

- 四策略新建/编辑（MySQL/PG/Doris 必填 host/port/username/password；API 型填 api_url 与鉴权配置）；
- 凭据加密落库、出参永不回传；API 型源内网地址由 SSRF 守卫拦截；
- 测试连通（返回连通/失败状态与耗时，不改记录）；
- 引用统计与删除保护（被数据集引用的源不可删，软删后列表消失）；
- 访问控制：无权限用户调用创建接口拒绝且无副作用。

**页面与入口**：数据仓库 · 数据源（菜单 852，/warehouse/datasource）。

**验收标准位置**：第 1 部分 REQ-01 节 ACC-01-01~08（正例/缺失校验/重名幂等/SSRF/无权/未登录/连通测试/引用保护 8 条）。

**角色权限**：SYS_ADMIN 查看；业务员（数据管理员）全部 CRUD；BI 分析师无（只能使用已有源）；DATA_AUDITOR 无。

#### 2.4.2 PROD-F-02 数据集与 SQL 数据集（REQ-02）

**用户故事**：作为 BI 分析师，我要基于已有数据源创建直连或参数化 SQL 数据集并预览数据，以便图表有干净的字段和口径可用。

**使用场景**：建图表前先建数据集；SQL 数据集支持固定参数与系统注入参数（如按当前用户部门过滤）。

**核心功能点**：

- 直连数据集与 SQL 数据集两种类型；SQL 仅只读 SELECT，阻断 DDL/DML；
- 预览返回列结构与行数据（受行数上限约束）；字段可维护中文名；
- 带参数占位符的 SQL 走字段回退提取，不报语法错；
- 引用统计 used_quantity 区分「未被引用（NULL）」与「引用数为 0」；
- 删除保护：被图表引用的数据集拒绝删除；列表分页默认 10/20、上限 200，Long ID 前端一律字符串。

**页面与入口**：数据仓库 · 数据集（菜单 853，/warehouse/dataset）。

**验收标准位置**：第 1 部分 REQ-02 节 ACC-02-01~08（正例/关键词阻断/参数回退/软删/引用冲突/概览卡口径/分页与字符串 ID/无权 8 条）。

**角色权限**：SYS_ADMIN 查看；业务员全部 CRUD；BI 分析师可建自己的数据集、读公共数据集；DATA_AUDITOR 只读。

#### 2.4.3 PROD-F-03 同步任务（REQ-03）

**用户故事**：作为数据工程师，我要创建并启停 CDC 同步任务把业务库表持续同步进 Doris，异常自动退避重启，以便数仓数据保持新鲜。

**使用场景**：新表进 Doris；既有链路变更；作业异常排查（看 metrics 而非只看状态字段）。

**核心功能点**：

- CDC 任务创建/启动/停止/重启，状态机覆盖 created/submitting/running/stopped/error/interrupted；
- 活跃作业接管：同目标表已有活跃作业时再次启动不重复提交；
- 双实例并发保护：restart/stop 串行化，仅一个实例成功；
- 守卫判死：作业 RUNNING 但 metrics 零增长连续达阈值判 error 并退避重启（v1 口径 15min）；
- 批量操作走带锁入口；每次启动 TRUNCATE+initial 全量重灌（重启风暴需用户确认）。

状态机与幂等/并发/补偿纪律全文在第 1 部分 REQ-03 节状态表（SPEC-BUSINESS-PROCESS-02/04/05/07）；引擎、护栏与部署形态见技术方案层 docs/architecture/data-warehouse.md §4.1/§4.2。

**页面与入口**：数据仓库 · 数据同步（菜单 854，/warehouse/sync）；SeaTunnel 监控（菜单 855，/warehouse/seatunnel）承接作业运行监控。

**验收标准位置**：第 1 部分 REQ-03 节 ACC-03-01~07（提交成功/接管护栏/双实例竞争/metrics 判死/REST 超时误判/批量串行/无权 7 条）。

**角色权限**：SYS_ADMIN 查看；业务员全部 CRUD；BI 分析师无；DATA_AUDITOR 只读。

#### 2.4.4 PROD-F-04 物化表管理（REQ-04）

**用户故事**：作为数据工程师，我要把数据集物化成 mat_* 预聚合宽表并保持列序一致，以便看板查询低延迟且数据不错位。

**使用场景**：新看板需要宽表；源 SELECT 加列后的 schema 同步与刷新。

**核心功能点**：

- 物化表创建（mat_* 命名）/刷新/修改；
- schema 同步自动 ADD COLUMN，新增列必须放 SELECT 末尾（列序错位防线，中间插列被拒绝或明确告警）；
- 刷新后行数与源一致；Stream Load 凭据缺失时相关导入拒绝执行。

**页面与入口**：数据仓库 · 物化表配置（菜单 856，/warehouse/materialized）。

**验收标准位置**：第 1 部分 REQ-04 节 ACC-04-01~06（创建对齐/末尾加列/中间插列/刷新一致/凭据缺失拒绝/无权 6 条）。

**角色权限**：SYS_ADMIN 查看；业务员全部 CRUD；BI 分析师无；DATA_AUDITOR 只读。

#### 2.4.5 PROD-F-05 发布 API（REQ-05）

**用户故事**：作为 BI 分析师或对接方，我要把数据集或看板数据以带令牌的 API 发布出去，外部系统无需登录即可消费，以便数据供给有安全边界。

**使用场景**：外部系统拉取数据集数据；看板数据定时同步给第三方。

**核心功能点**：

- 创建发布 API 返回令牌（明文仅展示一次，库内加盐摘要）；
- 外部系统持令牌调用免登录返回数据；无效令牌拒绝；
- 令牌可撤销，撤销后立即失效；
- 发布数据受行列权限策略约束（受限列不出现在返回中）。

**页面与入口**：数据集页「发布 API」操作入口（页内功能；v1 形态无独立菜单，v2 迁移沿用）。

**验收标准位置**：第 1 部分 REQ-05 节 ACC-05-01~05（令牌发放/有效调用/无效拒绝/行列权限约束/撤销失效 5 条）。

**角色权限**：SYS_ADMIN 查看；业务员全部 CRUD；BI 分析师可建自己的发布 API；DATA_AUDITOR 只读；未登录外部系统仅可走令牌通道。

#### 2.4.6 PROD-F-06 BI 看板与图表（REQ-06）

**用户故事**：作为 BI 分析师，我要在可视化画布上添加/编辑图表并保存草稿、发布看板，以便业务方能稳定查看分析结果。

**使用场景**：新分析场景搭看板；他人草稿不可动；批量保存图表配置。

**核心功能点**：

- 看板创建、图表添加/编辑/删除、草稿保存、发布查看；
- 归属校验：草稿私有，仅创建者可编辑，canEdit 由后端判定；
- batch-save 批量保存上限 200；
- 查看态数据返回口径与 v1 一致（sql 型忽略聚合轴，真实总数走 preview）；
- 删除被看板引用的图表有引用冲突或级联提示。

**页面与入口**：驾驶舱 · 驾驶舱管理（菜单 858，/bi/dashboard）；大屏编辑器（菜单 859，/bi/dashboard/editor/:id?）承接画布编辑。

**验收标准位置**：第 1 部分 REQ-06 节 ACC-06-01~07（归属编辑/他人草稿拒绝/批量上限/批量成功/查看数据/未登录/引用冲突 7 条）。

**角色权限**：SYS_ADMIN 查看；业务员全部 CRUD；BI 分析师可建自己的看板/图表、读已发布看板；DATA_AUDITOR 只读；未登录无（除分享链接通道）。

#### 2.4.7 PROD-F-07 分享链接（REQ-07）

**用户故事**：作为 BI 分析师，我要给看板生成带密码的分享链接，外部用户凭密码免登录查看，以便数据触达不依赖账号开通。

**使用场景**：对外汇报；跨部门临时查看；旧链接主动轮换作废。

**核心功能点**：

- 生成带密码分享链接（密码 BCrypt 存储，明文不落库）；
- 外部用户凭正确密码经 POST body 查看看板（密码不进 URL query）；
- 含 CURRENT_USER_* 参数的看板，链接自动携带上下文快照保证公开查数可用；
- token 轮换后旧 URL 失效（设计如此）；旧链接快照为空时引导重存补快照，不报 500。

**页面与入口**：大屏编辑器「分享」按钮（页内功能，权限 bi:panel:share；无独立菜单）。

**验收标准位置**：第 1 部分 REQ-07 节 ACC-07-01~07（生成/正确密码/错误密码/query 密码忽略/快照保障/空快照降级/轮换失效 7 条）。

**角色权限**：SYS_ADMIN 查看；业务员全部 CRUD；BI 分析师可为自己看板建分享；DATA_AUDITOR 只读；未登录外部用户仅凭有效链接+密码查看。

#### 2.4.8 PROD-F-08 行列权限（REQ-08）

**用户故事**：作为 BI 分析师，我要为看板配置行级作用域与列级脱敏，让不同用户看到符合其权限的数据视图，以便同一看板安全服务多层级用户。

**使用场景**：部门隔离（只看本部门）；敏感列（手机号/邮箱）按需掩码；发布 API 也要受同一策略约束。

**核心功能点**：

- 行级五级作用域：ALL / DEPT_AND_SUB / DEPT_ONLY / SELF / CUSTOM；
- 列级脱敏在服务端出参完成（前端隐藏不算达标）；
- 权限生效范围覆盖 BI 图表与发布 API；
- 未配置时按默认策略返回（以实现为准，不编造默认口径）。

**页面与入口**：驾驶舱 · 数据权限配置（菜单 364000000010000001，/bi/permission）。

**验收标准位置**：第 1 部分 REQ-08 节 ACC-08-01~05（部门行过滤/列掩码/默认策略/配置无权/发布 API 遵守策略 5 条）。

**角色权限**：SYS_ADMIN 可查看/配置；业务员全部 CRUD；BI 分析师可配置自己看板的行列权限；DATA_AUDITOR 只读；跨租户拒绝（租户模型启用与否见第 1 部分 P-02）。

#### 2.4.9 PROD-F-09 模板（REQ-09）

**用户故事**：作为 BI 分析师，我要从模板库导入看板结构或导出既有看板为 ZIP，以便成熟布局跨团队复用。

**使用场景**：新团队复用总部看板模板；沉淀标准分析版式。

**核心功能点**：

- 模板库导入（ZIP 上限 64 条目/10MB）与导出；
- 导入成功生成新看板草稿；
- 系统默认模板只读（他人不可编辑）。

**页面与入口**：驾驶舱 · 模板管理（菜单 860，/bi/template）。

**验收标准位置**：第 1 部分 REQ-09 节 ACC-09-01~04（合法导入/上限拒绝/导出/系统模板只读 4 条）。

**角色权限**：SYS_ADMIN 查看；业务员全部 CRUD；BI 分析师可导入/导出/应用模板；DATA_AUDITOR 只读。

#### 2.4.10 PROD-F-10 驾驶舱与会议看板（REQ-10）

**用户故事**：作为管理者/运维，我要在登录后直接看到首页驾驶舱指标卡并查看会议月看板，以便关键指标一屏掌握。

**使用场景**：日常首页巡检；月度会议汇报看板；按组织下钻。

**核心功能点**：

- 首页驾驶舱指标卡（54+ 参数化 SQL 数据集，按用户 orgId/orgIds 组织过滤）；
- 会议月看板（响应瘦身：预计算组织名，不下发明细房间；按天下钻）；
- 空窗口占比类指标返回 NULL 行不报错；
- 面板过滤在查看页生效且与编辑器结果一致（v1 三处渲染差异为遗留项，v2 统一渲染路径，对应第 1 部分 P-06）。

**页面与入口**：登录后首页驾驶舱；会议月看板（驾驶舱体系内打开）。

**验收标准位置**：第 1 部分 REQ-10 节 ACC-10-01~05（首页数据与组织过滤/瘦身响应/空窗口/过滤一致性/未登录 5 条）。

**角色权限**：SYS_ADMIN 查看；业务员/BI 分析师/运维按菜单授权查看；DATA_AUDITOR 只读；未登录返回 401 或跳登录页。

### 2.5 角色与权限总览

#### 2.5.1 角色定义（等保三权分立，v2 角色种子口径）

| 角色 | 角色码 | 本域定位 |
|---|---|---|
| 系统管理员 | SYS_ADMIN | 纯系统资源配置：本域各功能页仅查看，不操作业务数据；另可配置行列权限 |
| 业务员（数据管理员） | BUSINESS_USER | 业务操作与数据配置主力：本域全部功能 CRUD（数据源/数据集/同步/物化/发布 API/看板/分享/模板） |
| 数据审计员 | DATA_AUDITOR | 操作日志/异常日志/访问审计只读；本域对象一律只读，不含业务配置操作 |
| BI 分析师 | 作业角色（非固定角色码） | 数据集/看板/发布 API/分享/模板的业务使用者：建自己的、读公共与已发布，不动数据源与同步链路 |
| 未登录 | — | 仅两条通道：发布 API 令牌调用；分享链接凭密码查看 |
| 跨租户 | — | 一律拒绝（租户模型当前假设单租户，启用与否见第 1 部分 P-02） |

#### 2.5.2 角色×功能×动作矩阵（汇总；REQ-08 节对象级矩阵以第 1 部分为准）

| 功能 | SYS_ADMIN | 业务员（数据管理员） | BI 分析师 | DATA_AUDITOR | 未登录 |
|---|---|---|---|---|---|
| 数据源（F-01） | 查看 | 全部 CRUD | 无 | 只读 | 无 |
| 数据集（F-02） | 查看 | 全部 CRUD | 建自己的/读公共 | 只读 | 无 |
| 同步任务（F-03） | 查看 | 全部 CRUD | 无 | 只读 | 无 |
| 物化表（F-04） | 查看 | 全部 CRUD | 无 | 只读 | 无 |
| 发布 API（F-05） | 查看 | 全部 CRUD | 建自己的 | 只读 | 仅令牌通道 |
| 看板/图表（F-06） | 查看 | 全部 CRUD | 建自己的/读已发布 | 只读 | 无 |
| 分享链接（F-07） | 查看 | 全部 CRUD | 建自己看板的 | 只读 | 凭有效链接+密码 |
| 行列权限（F-08） | 查看/配置 | 全部 CRUD | 配置自己看板的 | 只读 | 无 |
| 模板（F-09） | 查看 | 全部 CRUD | 导入/导出/应用 | 只读 | 无 |
| 驾驶舱/月看板（F-10） | 查看 | 查看 | 查看 | 只读 | 无（401/跳登录） |

说明：BI 分析师为作业角色描述，实际授权按角色种子（业务员/BI 用户等）与菜单权限配置落地；本表承接第 1 部分 REQ-08 角色×动作×对象×租户矩阵的业务语义，实现级权限码（warehouse:* / bi:*）以第 1 部分追踪矩阵与技术方案层网关路由契约为准。

### 2.6 角色旅程

#### 2.6.1 数据工程师：建源 → 建集 → 同步 → 物化 → 发布

    登录 → 数据源(852)接入四类源并测连通
         → 数据集(853)建直连/SQL 数据集并预览字段
         → 数据同步(854)创建 CDC 任务、启动并监控(855)
         → 物化表配置(856)创建 mat_* 宽表并刷新
         → 数据集页「发布 API」发布令牌供外部系统消费

旅程要点：每步的失败都有明确出口——源连通失败回步骤 1；SQL 含写关键词被阻断回步骤 2；同步作业判死走退避重启；物化列序错位拒绝保存；发布令牌明文只出现一次需当场保存。

#### 2.6.2 BI 分析师：建板 → 分享

    登录 → 数据集(853)选公共数据集或自建数据集
         → 驾驶舱管理(858)/大屏编辑器(859)搭看板、配图表、存草稿、发布
         → 分享入口生成带密码链接（必要时配置行列权限 364...01）
         → 外部用户凭链接+密码免登录查看

旅程要点：他人草稿不可编辑；批量保存上限 200；分享链接密码走 POST body；含用户上下文参数的看板由快照机制保障公开查数。

#### 2.6.3 管理员（SYS_ADMIN）：配置权限

    登录 → 权限管理(系统管理 100 分区)维护菜单/权限点
         → 驾驶舱 · 数据权限配置(364...01)配置行列权限策略
         → 通过菜单授权控制各角色看到的数据仓库(850)/驾驶舱(857)入口

旅程要点：SYS_ADMIN 不操作业务数据（矩阵 §2.5.2），只做资源配置与权限策略；业务授权走角色-菜单/角色-权限关联落地。

### 2.7 三方编号追溯表（PROD-F → REQ → ACC → TECH）

| PROD-F | REQ | ACC 区间 | 技术层锚点（docs/architecture/data-warehouse.md 与 docs/architecture/data-bi.md） |
|---|---|---|---|
| PROD-F-01 | REQ-01 | ACC-01-01~08 | data-warehouse §4.3（SSRF 守卫/令牌自鉴权邻接）、§2.1 |
| PROD-F-02 | REQ-02 | ACC-02-01~08 | data-warehouse §6（SQL 只读纪律）、§3（建模纪律） |
| PROD-F-03 | REQ-03 | ACC-03-01~07 | data-warehouse §4.1（同步纪律/护栏/判死） |
| PROD-F-04 | REQ-04 | ACC-04-01~06 | data-warehouse §4.2（物化纪律/Stream Load） |
| PROD-F-05 | REQ-05 | ACC-05-01~05 | data-warehouse §4.3（发布链路/网关豁免） |
| PROD-F-06 | REQ-06 | ACC-06-01~07 | data-bi §5（BI 分析面纪律） |
| PROD-F-07 | REQ-07 | ACC-07-01~07 | data-bi §5（分享链接纪律） |
| PROD-F-08 | REQ-08 | ACC-08-01~05 | data-bi §5（行列权限）、§6（治理矩阵） |
| PROD-F-09 | REQ-09 | ACC-09-01~04 | data-bi §5（模板归属校验） |
| PROD-F-10 | REQ-10 | ACC-10-01~05 | data-bi §5（驾驶舱/月看板） |

说明：技术方案层保持独立（见头部技术方案层条目）。原产品方案层 TECH 引用按服务拆分映射到上述两份技术文档（数据仓域 → data-warehouse，BI 域 → data-bi）；技术层文档并行改写完成后，其章节结构若与本文锚点不一致，以技术层实际章节为准同步本表。

### 2.8 下游消费关系

| 消费方 | 用什么 | 去哪查 |
|---|---|---|
| 需求方/验收方 | 功能地图 §2.2 + 各节「验收标准位置」回指第 1 部分 ACC | 本文 §2.4 + 第 1 部分 REQ/ACC 全文 |
| 设计方（Design/Frontend） | 页面与入口、角色矩阵、旅程 | 本文 §2.2/§2.5/§2.6 |
| 实现方（Backend/AI Test） | REQ/ACC 全文 + 技术纪律 | 第 1 部分 + 技术方案层 docs/architecture/data-warehouse.md 与 docs/architecture/data-bi.md |
| 运维/部署 | 部署形态 | 技术方案层（Docker 编排口径） |

### 2.9 待决项引用

需求层 P-01~P-07（凭据加密/租户模型/SM4 加密链/物化 AFTER 子句/网关豁免白名单/渲染统一/性能预算）统一登记于本文 §1.6，产品部分不重复登记、不代答；相关功能节已就地标注（如 PROD-F-08 租户行、PROD-F-10 渲染统一）。

---

## 3. 引用链总则（合并版口径）

引用链：**根 AGENTS.md → 本文档（PRD-DATA-PLATFORM：需求基线 + 产品方案）→ 服务技术文档（docs/architecture/data-warehouse.md / docs/architecture/data-bi.md）→ 数据字典/规范**。原「需求层 → 产品方案层 → 技术方案层」三分离口径在本域调整为：需求与产品两层合并为本文，技术方案层保持独立；REQ↔ACC↔PROD-F 编号在本文内互链，任何外部文档引用本文编号即可，无需跨文件跳转。冲突裁决顺序：根 AGENTS.md → 本文档 → 技术方案层 → 数据字典/规范。

技术方案层引用规则：本文只引用技术文档章节号，不复制技术选型正文；技术文档只引用本文 REQ/ACC/PROD-F 编号，不复制需求/产品内容。

---

## 4. 实施状态声明

本域服务模块已于 2026-11-22 入库 v2 仓库（api/data-warehouse、api/data-bi，test-compile 通过），功能验收尚未执行（第 1 部分 ACC 与追踪矩阵初始态 NEEDS_VERIFICATION）。本文描述的是 V1.0 基线产品形态与需求基线，文档存在不等于验收通过。验收执行后按五态结论（IMPLEMENTED / PARTIALLY_IMPLEMENTED / NOT_IMPLEMENTED / NEEDS_VERIFICATION / NOT_APPLICABLE）回填，结论须落到代码/API/测试证据（QD-06），禁止仅凭文件名或函数名判定已实现。

---

## 5. 编号引用自检（v1.0 落盘时点）

- REQ 覆盖：REQ-01~10 全部有对应 PROD-F-01~10 节（§2.4.1~§2.4.10），无遗漏；
- ACC 锚点：每个功能节引用 ACC 区间与第 1 部分一致（ACC-01-01~08 / 02-01~08 / 03-01~07 / 04-01~06 / 05-01~05 / 06-01~07 / 07-01~07 / 08-01~05 / 09-01~04 / 10-01~05），共 62 条，无悬空引用；
- 技术层引用：§2.7 锚点按服务拆分映射到 data-warehouse / data-bi 两份技术文档，未复制技术内容；
- 菜单承接：850-860 及数据权限配置菜单编号以 v2 种子（ops/mysql/init/02-seed-core.sql sys_menu）与 ADV-78 迁移结论为据，PROD-F-05/07 页内入口形态已核实 v1 形态；
- 合并纪律：第 1 部分保留原需求层全部实质内容（无摘要化删减），第 2 部分保留原产品方案层全部实质内容（功能节仅将「需求层」字样改为本文内互链），原「三分离」中间层身份说明已按合并口径改写，本文无跨层复制内容。

---

## 6. 维护规则

- REQ/ACC/PROD-F 任一编号变更时，同步核对本文 §1.5/§2.2/§2.4/§2.7 锚点；技术层章节号变更时同步 §2.7；
- 菜单树重排以数据字典 sys_menu 为准更新 §2.2；
- 本文实质变更按 SPEC-PRODUCT-REQUIREMENTS-08 记版本、差异、影响 AC、责任人与批准来源。

---

## 7. 版本记录

| 版本 | 日期 | 说明 | 责任人 | 批准来源 |
|---|---|---|---|---|
| v1.0 | 2026-11-22 | 初版基线：REQ-DATA-PLATFORM v1.0 与 PROD-DATA-PLATFORM v1.0 合并为 V1.0 基线文档（Bean 2026-11-22 指令，项目版本定位 V1.0）；需求+产品两层整合，技术方案层保持独立；REQ-01~10/ACC 62 条/字段字典/状态表/追踪矩阵/P-01~07/PROD-F-01~10/角色矩阵/角色旅程完整落盘，编号不变 | tech_writer（prd_merge，主控派发） | Bean 2026-11-22 合并指令（主控派发） |

