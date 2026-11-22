# 数据仓与BI看板 V1→V2 迁移 · 技术方案

> **文档码**：TECH-DATA-PLATFORM
> **版本**：v1.0（2026-11-22）
> **性质**：**已归档**——本文件为数据仓与 BI 的历史迁移技术方案，实质内容已于 2026-11-22 拆分重写为常规服务技术开发文档，本文仅留档，不再更新。现行事实源：docs/architecture/data-warehouse.md（数据管理面）与 docs/architecture/data-bi.md（BI 分析面）；需求与产品基线见 docs/product/DATA-PLATFORM-PRD-V1.0.md（V1.0，需求+产品合并版）。
> **授权来源**：主控派发（Bean 2026-11-22 批准的数据仓与BI迁移批次，Jira ADV-84 父单 / ADV-115 本单）。docs/architecture/** 常规写域为 solution_architect，本轮经主控授权由 tech_writer 落盘。
> **能力锚点**：企业智能中枢六大能力中的「数据治理」与「数据分析」；发布 API 与驾驶舱为「AI 决策」「智能监控」提供数据底座。
> **关联 Jira**：ADV-84（迁移批次父单）｜ADV-111（需求）｜ADV-112（服务迁移）｜ADV-113（Docker 部署）｜ADV-114（数据字典）｜ADV-115（文档/Notion 收口，本单）
> **实施状态声明**：v2 仓库当前无 data-warehouse / data-bi 模块，本文为迁移技术方案（规划态）；全部功能域实现交付时按需求文档追踪矩阵回填，不因本文存在视为已实现。

## 1. 引用关系与单一事实源（防双源漂移）

| 层 | 内容 | 事实源 | 本文件职责 |
|---|---|---|---|
| 需求层 | REQ-01~10、ACC、角色矩阵、待决项 P-01~P-07 | docs/product/DATA-PLATFORM-PRD-V1.0.md（v1.0 合并版，历史路径 docs/requirements/DATA-PLATFORM-REQUIREMENTS.md 已并入该文档） | 引用，不复制 |
| 技术方案层（本文件） | 服务架构、技术选型、同步/物化/治理链路纪律、v1 经验红线、部署形态 | 本文 | 承载 |
| 数据层 | 表结构、字段枚举、血缘登记 | docs/architecture/data/DICTIONARY.md | 引用，不复制表结构 |
| 规范层 | 16 条数据仓与 BI 强制规则（DW-01~16） | docs/standards/data-warehouse/data-warehouse.md（APPROVED v1.1.0） | 引用，不复制条款 |

冲突裁决顺序：根 AGENTS.md → 上述四层事实源各自领域 → 本文件。本文与规范冲突时以规范为准并按 standards-change-proposal 流程提修订，不就地改规范。

## 2. 服务架构与技术选型

### 2.1 双服务架构（Bean 2026-11-22 指令：data-warehouse + data-bi 双服务）

```text
MySQL/PG/API 源 ──SeaTunnel CDC/批量──→ Apache Doris（ods/dwd/dws/mat 分层）
        │                                        │
        └── 直连数据集 ──→ data-warehouse（数据源/数据集/同步任务/物化表/发布API）
                                   │
                             data-bi（看板/图表/分享/行列权限/模板/驾驶舱）
                                   │
                     admin-gateway 统一路由 /api/warehouse/** 与 /api/bi/**
```

| 项 | 口径 | 依据 |
|---|---|---|
| 服务拆分 | data-warehouse（数据管理平面）与 data-bi（分析呈现平面）两服务，各自独立 Spring Boot 模块 | Bean 2026-11-22 指令；v1 同名服务形态 |
| 网关接入 | 与 admin 四件套（admin-api/admin-auth/admin-log/admin-gateway）同网关体系：v1 网关已有 data-warehouse→/api/warehouse/**、data-bi→/api/bi/** 路由形态（docs/agents/v1-admin-docs/drafts/tech-admin-gateway.md §2），v2 迁移沿用该路由契约 | 网关技术文档路由表 |
| OLAP 引擎 | Apache Doris（服务端版本接入时在部署配置登记） | SPEC-DATA-WAREHOUSE §2 |
| 同步引擎 | SeaTunnel（CDC + 批量） | Bean 2026-11-22 指令「Doris/SeaTunnel 已采用」 |
| 微服务部署 | 全部微服务 Docker 部署（Bean 2026-11-22 指令），含 Doris FE/BE、SeaTunnel、data-warehouse、data-bi 及 admin 四件套依赖中间件 | ADV-113 承接 |

### 2.2 技术栈基线

JDK 25 / Spring Boot 4.2.0 / Spring Cloud 2026.0.0（根 pom.xml 唯一事实源）；数据访问原生 MyBatis；MySQL 8.4.8 业务库 + Doris 分析库；注册/配置 Nacos；中间件版本表以根 AGENTS.md「技术栈基线」为准，本文不另设第二口径。

## 3. 数仓分层与建模纪律（承 V1 DE v1.0）

凡进入 Doris 支撑 BI 的数据按四层划分，禁止 BI 图表直接跨多张源库业务表写复杂实时 JOIN（DW-01）：

| 分层 | 前缀 | 定位 | 关键约束 |
|---|---|---|---|
| ODS 贴源层 | ods_<源库>_<表名> | SeaTunnel CDC/批量落地原始镜像 | 保留原貌；字段长度按源库字符数×4 字节预留；禁止直接供前端图表查询 |
| DWD 明细层 | dwd_<业务域>_<主题> | 清洗/去重/维度补齐/脱敏明细 | 统一时间格式与枚举；按时间分区 |
| DWS 汇总层 | dws_<业务域>_<粒度> | 小时/日/部门等预聚合 | 趋势类看板优先读本层 |
| ADS/物化应用层 | mat_<场景> / ads_<看板> | 看板与发布 API 最终宽表 | 必须登记数据集元数据与血缘 |

指标治理：所有看板指标以「原子指标 + 时间周期 + 修饰词」三元组登记口径；同一指标全站复用同一数据集或同一计算 SQL，禁止各图表自写近似 SQL（DW-04）。

## 4. 同步链路（承 V1 SYN v1.0）

### 4.1 同步任务管理纪律

- 作业 job.name 全局唯一（唯一后缀防撞）；护栏按目标表匹配活跃作业（RUNNING/CREATED/SCHEDULED/STARTING/DOING_SAVEPOINT）+ 轮询写库 CAS + 批量 restart/stop 走带锁入口；新增任务类型必须接入接管护栏，护栏 0 命中视为形同虚设（DW-07）。
- CDC initial 快照对共享存储写入敏感：启用须评估错峰压力并获用户确认（DW-08）；同步链路停用按断环三步（停 data-warehouse → 清 SeaTunnel 作业 → sync_task 置 stopped）并做守卫零复活核验。
- 守卫判死：作业 RUNNING 但 metrics 零增长连续达阈值（v1 口径 15min）判死置 error，退避重启（v1 口径 3min×10 上限）；健康判据看 metrics 增长而非状态字段。
- 数据集引用统计 used_quantity 必须区分 NULL（未被引用）与 0；同一物化数据集多消费者共享 datasetMetaCache 时，fetcher 不得共用 cache key（v1 key 冲突互踩教训）。

### 4.2 Doris 物化纪律

- 物化表统一 mat_* 命名；schema 列序与源 SELECT 严格对齐，新增列必须放 SELECT 末尾（按位置 INSERT SELECT，列错位为 v1 历史陷阱）；分区/分桶设计按 DW-03。
- Stream Load 凭据走环境变量（AIDEMO_DORIS_STREAMLOAD_USERNAME/PASSWORD），缺失时 Excel 导入相关物化拒绝执行；Doris FE/BE 固定 IP 与容器重建后 repin 脚本属部署运维细节，v2 按 ADV-113 Docker 编排口径重新落地，不照抄 v1 静态 IP；bi_app 账号需 ALTER_PRIV。
- 数据集预览/查询走 Doris 连接池；连接池初始化失败先查环境凭据配置。

### 4.3 发布链路

- 发布 API 令牌自鉴权：明文仅返回一次，库内存加盐摘要（DW-11）；对外 open 端点属网关 URL 去 ID 豁免清单，v2 需与网关白名单机制同步（对应需求待决项 P-05）。
- API 类型数据源对接走服务端代理 + 内部令牌头；SSRF 守卫拦截内网地址探测属预期行为。

## 5. BI 分析面（data-bi，承 V1 能力域）

- 图表/看板/模板写操作校验归属，草稿私有，canEdit 由后端判定；batch-save 上限 200（BIZ-08/09/10 承袭自需求层，细则不复制）。
- 分享链接：密码 BCrypt 存储；view/chart-data/filters 走 POST body 不进 URL；链接携带 context_snapshot（CURRENT_USER_ID/NAME/DEPT/DEPT_AND_CHILDREN）保证公开查数可用；token 轮换旧链接失效属设计行为（DW-11/15）。
- 行列权限：行级 ALL/DEPT_AND_SUB/DEPT_ONLY/SELF/CUSTOM 五级模型 + 列级脱敏在服务端 VO 组装层完成，出参裁剪属服务端义务，前端隐藏不算达标（DW-09、DGO-02）。
- 看板健壮性：查看态与编辑态视觉边界明确（DW-15）；单卡片故障隔离，严禁单图表失败导致整板崩溃（DW-16）。
- 首页驾驶舱与月看板：参数化 SQL 数据集 + orgId/orgIds 组织过滤；月看板响应瘦身（预计算组织名，不下发明细房间）；面板过滤在查看面与编辑面行为一致性为 v1 遗留差异，v2 实现时统一渲染路径（对应待决项 P-06）。

## 6. 数据治理与安全纪律（承 V1 DGO v1.0）

- 分类保护矩阵：凭据类加密落库+出参剥离；个人信息日志掩码、展示按需脱敏；口令哈希存储（分享密码 BCrypt、接口令牌加盐摘要）；业务审计哈希链；业务数据按域保留周期清理（DW-09/DW-10）。
- 清理操作四步：备份 → 删除口径可复刻脚本 → 引用检查 → 计数核对；禁止无备份 DELETE（DW-10）。
- 演示/测试数据：演示整形走备份表+批次脚本；测试数据必须走 API 造数，禁止 DB 直插绕过业务链路；测试通道用完即停。
- 血缘登记：新增数据集/物化表/CDC 任务必须登记归属与血缘（登记落数据字典，见 §1 数据层引用）。
- SQL 数据集安全：仅只读 SELECT，阻断 DDL/DML 关键词，强制最大返回行数上限与 queryTimeout（DW 规范 + DE-05）。

## 7. AI/语义层集成约定（承 V1 AII v1.0）

v1 AI Agent/RAG/knowledge-base 服务已下线且不迁移；本域仅承袭以下与数据/BI 相关的 DashScope 集成约定，供数据集 AI 摘要、智能问数类后续能力使用：

- OpenAI 兼容端点 /compatible-mode/v1；chat 用 qwen-turbo 口径、embeddings 用 OpenAI 格式（input 数组）；向量维度与 collection 维度必须一致。
- API Key 走环境变量；占位值会以字面量调出 401 且不自动降级——无 Key 场景必须显式禁用功能。
- 调用设超时且不得在事务内；JVM 需 preferIPv4Stack。
- 重建/新增任何 AI 能力前过「三问准入」（模型选型/护栏/租户隔离）并经用户确认；新能力按现行架构独立模块或并入既有服务，禁止复用已下线服务库。

## 8. 迁移待确认项

技术实现待决项 P-01~P-07（凭据加密实现、租户模型、SM4 加密链、物化 AFTER 子句、网关豁免白名单、三处渲染统一、性能预算）统一登记在 docs/product/DATA-PLATFORM-PRD-V1.0.md §1.6（历史路径 docs/requirements/DATA-PLATFORM-REQUIREMENTS.md §6 已并入），本文不重复登记、不代答；实现交付时按其结论落地并回填对应服务技术文档相应章节。

## 9. 版本记录

| 版本 | 日期 | 说明 | 责任人 | 批准来源 |
|---|---|---|---|---|
| v1.0 | 2026-11-22 | 初版：吸收 V1 DE/DGO/SYN/AII 四份规范为 v2 技术方案；双服务架构、Doris/SeaTunnel、Docker 部署、同网关体系口径落盘 | tech_writer（ADV-115） | Bean 2026-11-22 迁移批次指令（主控派发） |
