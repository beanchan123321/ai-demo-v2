---
proposal_id: ADV-44-SC-001
status: DRAFT
source_agent: adv44_uncovered_partitions（主控补建单，父 Epic ADV-27）
task_id: ADV-44
standard_id: SPEC-BUSINESS-ANALYSIS / SPEC-DOMAIN-MODELING / SPEC-RBAC-ENGINEERING / SPEC-API-DOC-RELEASE-NOTES / SPEC-RELEASE-CONFIG-MANAGEMENT
current_version: 1.0.0（前四者为新增规范，无现行版本；SPEC-RELEASE-CONFIG-MANAGEMENT 基于同轮 DRAFT 提案 ADV-32-SC-001 v1.0.0）
current_status: DRAFT（新增标准与既有 DRAFT 增补均未获批准；不修改任何 APPROVED 规范）
problem: v1 docs 三个分区（08-devops 其余、15-domain-engineering、17-delivery 其余）中 5 份文件构成 v2 规范的真实增量（业务分析过程、领域建模、RBAC 工程红线、离线契约文档与发布说明、CI/发布过程纪律），v2 现有 70 份 APPROVED 规则级对照确认无承载条款；本提案一提案多标准，避免主控二次拆分
evidence: 本单逐份判定见同目录 disposition.md；v1 源 10 份逐份抽读；v2 对照基线 docs/standards/catalog.json v1.4.1（70 份 APPROVED）、docs/quality/DECISIONS.md、AGENTS.md 技术栈基线；环境绑定剥离记录见各条款括注；运行验证未涉及（规划任务），标注 NOT_RUN
old_text: 无（新增规范无现行正文；SPEC-RELEASE-CONFIG-MANAGEMENT 增补部分引用同轮 DRAFT 提案 ADV-32-SC-001 的 RC-01~06 原文，见 §4.5 节注）
proposed_text: 五节九项结构正文（见下文 §4 各节）
impact: product 域（product_manager 需求评审与 PRD 前置分析）、security 域（security_engineer 权限工程审查）、documentation 域（tech_writer 文档产物纪律）、orchestration 域（main_orchestrator CI/发布纪律）；批准后 catalog/index/批准记录/领域总则引用行需同步；不影响任何已生效规则
alternatives: ① 五节拆为五个独立提案（成本：主控登记与评审轮次 ×5，无内容差异）；② 仅登记候选不做提案（成本：product/security/documentation 三个域的规范空洞持续存在，v1 经验随时间失散）；③ SPEC-RELEASE-CONFIG-MANAGEMENT 改为独立新提案（成本：与 ADV-32-SC-001 域归属重复，评审冲突）
verification: 条款级验证方式见各节规则表第 3 列；本任务为规划任务，条款运行验证 NOT_RUN，待 v2 业务/基建对应阶段按各域 workflow 执行
migration: 批准后新增 4 份规范落 docs/standards/{product,security,documentation}/ 对应文件、SPEC-RELEASE-CONFIG-MANAGEMENT 增补节并入 ADV-32-SC-001 的 DRAFT 正文（编号顺延 RC-07~11）、catalog/index/批准记录/领域总则引用行同步；无代码迁移、无接口变更；回退路径为删除新增文件并回滚 catalog/index，正式规范零修改
owner_review: 待 product_manager / security_engineer / tech_writer / main_orchestrator（域 owner）评审
approval: null
---

# ADV-44-SC-001：未覆盖分区补判规范提案（一提案多标准）

> 提案头见 YAML frontmatter；正文按 STANDARDS-CHANGE.md 九项结构分节起草，五个 standard_id 各成节，规则表含规则 ID / 级别 / 执行要求 / 核验方法。

## §1 目的和范围

本提案承接 v1 docs 三个分区中 5 份规范级增量来源（BUSINESS_ANALYSIS、DOMAIN_MODELING、RBAC_AND_DATA_PERMISSION、TECHNICAL_WRITING_AND_API_DOCS、CI_CD + DEPLOYMENT 条款级），为 v2 补齐四个域的规范空洞：需求进入 PRD 之前的过程纪律（business-analysis）、领域建模与状态机约束（domain-modeling）、权限工程实施红线（rbac-engineering）、离线契约文档与发布说明纪律（api-doc-release-notes）、CI/发布过程纪律（release-config-management 增补）。

## §2 事实源

v1 源文件 10 份（只读）：CI_CD.md（CIC v1.2）、DEPLOYMENT.md（DEP v1.2）、BUSINESS_ANALYSIS.md（BA v1.0）、DOMAIN_MODELING.md（DDD v1.0）、RBAC_AND_DATA_PERMISSION.md（RBP v1.0）、TECHNICAL_WRITING_AND_API_DOCS.md（TW v1.0）、FIELD_DELIVERY_AND_PRIVATE_DEPLOY.md（FDL v1.0，候选 C9 不随本提案）、DOCKER_K8S.md（DK8 v1.0，仍参考不随本提案）。v2 对照基线：docs/standards/catalog.json v1.4.1（70 份 APPROVED）、docs/quality/DECISIONS.md、AGENTS.md 技术栈基线与部署形态约定。环境绑定剥离记录：26/29 服务器、EasyVQD、SM4 管线、具体 IP/表名/路径不迁移，剥离标注见各条款括注。

## §3 设计原则

1. 只提案不直改：v2 已批准规范一律不动；本提案含五个 standard_id，批准后按节落库。
2. 剥离环境绑定：v1 条款中的服务器编号、具体系统名（EasyVQD、terminal-*、admin-api）、加密管线细节（SM4 开关序列、密钥字段名）、具体表/目录/脚本路径全部剥离，保留可迁移工程规则。
3. 九项结构：每节按「目的范围 / 事实源 / 设计原则 / 规则表 / 实施步骤 / 禁止例外 / 正反例 / 验证交付 / 版本维护」组织，规则表含规则 ID / 级别 / 执行要求 / 核验方法。
4. 增量边界：同一现象多约束时取更严者并在条款内标注引用（如 SPEC-DATA-ACCESS-03/06、SPEC-CODE-SECURITY、SPEC-PROJECT-SECURITY、SPEC-AUTHORIZATION、SPEC-DOCUMENTATION-STRUCTURE-07、SPEC-DEPLOYMENT-05），不重复立条。

## §4 规则表

### 4.1 SPEC-BUSINESS-ANALYSIS（business-analysis，product 域，4 条）

| 规则 ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-BUSINESS-ANALYSIS-01 | MUST | 跨角色或跨系统复杂需求进入 PRD 编写前必须产出端到端业务泳道图与异常分支表：每一环节明确触发角色、输入前置条件、业务规则、输出产物、异常兜底与回退路径；严禁只画理想正向路径而遗漏并发占用冲突、外部引擎超时、数据权限拦截、数据留存清理等边界场景（v1 EasyVQD/视频检测示例剥离为泛化枚举） | PRD 评审记录含泳道图与异常分支表；逐环节核对七要素齐备 |
| SPEC-BUSINESS-ANALYSIS-02 | MUST | 所有统计看板、报表、告警规则中的计算口径必须写成可验证的数学公式或精确过滤条件；存在多方口径歧义时由业务方书面拍板并登记唯一载体，禁止研发或 AI 代理凭主观猜测补全口径（v1 BUSINESS_RULES.md 载体改为 v2 候选 C1 口径登记模式落地后的承接文件） | 口径条款逐条核对公式/过滤条件；歧义登记记录与承接文件核对 |
| SPEC-BUSINESS-ANALYSIS-03 | MUST | 从旧系统或第三方参考实现迁移功能时必须产出四列对照矩阵：旧系统功能点 ↔ 新系统设计 ↔ 有意变更/裁剪说明 ↔ 数据迁移映射；显式识别旧系统隐式依赖（大数值精度、引擎字段形状、隐藏菜单/按钮权限），防止迁移后「功能看似做了但业务闭环断链」（v1 C# demo/vqa 迁移案例背景剥离为一句话注记） | 对照矩阵四列齐备；隐式依赖清单逐项有处置结论 |
| SPEC-BUSINESS-ANALYSIS-04 | MUST | 业务分析规格书必须显式量化五项非功能约束，禁止留白给开发阶段临时拍板：①数据量级与保留期（日增量/累计量/归档清理周期）；②并发与响应目标（峰值并发/延迟容忍度）；③安全与合规边界（敏感字段/角色隔离/审计留痕）；④外部依赖 SLA（第三方断连时的降级容忍度）；⑤可追溯验收标准（每条业务规则映射可测试的 Given-When-Then 用例，对齐 SPEC-ACCEPTANCE-CRITERIA-01） | 规格书五项逐条量化核对；任一项留白即不合格 |

### 4.2 SPEC-DOMAIN-MODELING（domain-modeling，product 域，3 条）

| 规则 ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-DOMAIN-MODELING-01 | MUST | 每个微服务或核心业务域维护通用语言词典（核心概念、中英文对照、唯一业务定义），产品/BA/交互/前后端/数据角色使用同一术语；概念更名全链路同步，相似概念显式区分；单服务包含多个差异显著子域时，新增功能必须先明确归属子域与包边界，禁止向 commons/util 等通用包倾倒业务逻辑 | 词典文件存在且与代码/文档抽查一致；新增功能归属子域记录核对 |
| SPEC-DOMAIN-MODELING-02 | MUST | 生命周期流转的核心实体设计阶段必须交付状态转换矩阵：全量状态枚举、触发事件、前置条件、合法流转边、终态判定、并发保护策略；状态变更收敛到领域服务或状态机类统一执行，禁止在多个 Controller/Service 散落 setStatus；数据库更新使用 CAS 条件更新（WHERE id=? AND status=?）并校验影响行数（实现细节引用 SPEC-DATA-ACCESS-03/06，不重复立条）；带有效期的运行态实体必须具备到期自动收敛机制（定时扫描 + 查询/触发兜底），杜绝僵尸运行态 | 状态矩阵齐备性核对；setStatus 散落扫描；到期收敛机制代码走查 |
| SPEC-DOMAIN-MODELING-03 | MUST | 聚合内部强一致性通过同一聚合根入口维护，禁止绕过聚合根直接删改子表；跨聚合、跨服务引用只存业务主键 ID，不建跨库物理外键，最终一致性由事件或异步同步维护（与 ADV-28 AIG-03 对账闭环互补：AIG 管跨存储对账流程，本条管建模层边界） | 聚合边界走查；跨库外键扫描为零 |

### 4.3 SPEC-RBAC-ENGINEERING（rbac-engineering，security 域，3 条）

| 规则 ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-RBAC-ENGINEERING-01 | MUST | 认证授权纵深防御双层校验：网关层剥离外部传入身份头后经统一认证校验并写入可信鉴权头（实现细节引用 SPEC-AUTHORIZATION-02，不重复立条）；所有下游服务敏感写接口必须实施服务内按钮级二次校验或资源归属校验（fail-closed），不得仅依赖网关单层；新建服务上线前必须补齐，存量缺口按活跃清单逐批收敛 | 双层校验走查；新增服务上线前校验齐备性核对 |
| SPEC-RBAC-ENGINEERING-02 | MUST | 权限码唯一事实源：全仓权限以按钮语义权限码为唯一事实源，与前端渲染条件同码，禁止再维护第二套机器接口码；api_path 区分 HTTP 方法与读写边界（读=GET 模块前缀，写=精确端点，删除=POST 精确通配），根治「勾选查看权限即可调写接口」的裸前缀越权面（v1 vqa 双套权限合并事故压缩为一句话注记） | 权限码唯一性核对；api_path 读写边界抽查 |
| SPEC-RBAC-ENGINEERING-03 | MUST | 三权互斥在用户分配角色与角色改绑用户双入口同步校验，禁止单账号同时持有互斥角色（角色集合配置化，禁代码硬编码；红线引用 SPEC-PROJECT-SECURITY-04）；高危操作（重置他人密码、删除用户、修改角色绑定等）启用 step-up 校验时必须强制校验操作人动态码 | 双入口互斥校验代码走查；高危操作 step-up 配置与实测 |

### 4.4 SPEC-API-DOC-RELEASE-NOTES（api-doc-release-notes，documentation 域，3 条）

| 规则 ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-API-DOC-RELEASE-NOTES-01 | MUST | 接口契约文档为受控 Markdown（对应接口文档依赖保留但默认关闭的项目口径），严禁为出文档临时打开线上 Swagger；每条接口包含七要素：①路径/HTTP 方法/鉴权级别；②传输加密与信封要求标注位（剥离 v1 SM4 管线绑定，保留可折叠要素；管线落地后按 SPEC-DATA-SECURITY-03 引用）；③请求参数表（字段名/类型/必填/长度上限对齐数据字典、枚举说明）；④响应体示例（统一信封与分页结构，大数值 ID 以字符串返回口径标注）；⑤错误码与业务异常说明；⑥幂等与限流/上限约束；⑦变更日期与兼容性说明（对齐 SPEC-API-DESIGN-08 兼容评估） | 契约文档七要素齐备性抽查；无临时开 Swagger 操作记录 |
| SPEC-API-DOC-RELEASE-NOTES-02 | MUST | 重要版本发布时产出双视角 Release Notes：业务/用户视角（新增功能、交互优化、问题修复、已知限制，统一业务术语，禁贴内部表名与类名）；运维/升级视角（同发耦合服务、新增必填环境变量、必跑迁移 SQL 路径、需重发布的配置项、行为变更与回滚顺序） | Release Notes 双视角结构核对；运维视角逐项与实际发布物对照 |
| SPEC-API-DOC-RELEASE-NOTES-03 | MUST | 排障 Runbook 与知识库除陈：每次解决 P0/P1 故障或踩到隐蔽技术陷阱，在 3 个工作日内按「现象→排查口诀→根因→修复命令→预防措施」五段式沉淀至约定知识库载体；每季度文档除陈巡检：下线模块文档移入 archive，失效规范标注退役并指向接替文档（与 SPEC-DOCUMENTATION-STRUCTURE-07 一致，不重复立条） | 沉淀记录日期与五段结构核对；季度巡检记录与死链扫描 |

### 4.5 SPEC-RELEASE-CONFIG-MANAGEMENT 增补（RC-07~11，orchestration 域，5 条）

> 基线：同轮 DRAFT 提案 ADV-32-SC-001 的 SPEC-RELEASE-CONFIG-MANAGEMENT-01~06（当前 DRAFT，批准后按本文增补节并入；若 ADV-32 提案先获批，本节走 APPROVED 修改流程出新一轮 DRAFT）。本节不改动 RC-01~06 原文。

| 规则 ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-RELEASE-CONFIG-MANAGEMENT-07 | MUST | CI 门禁失败处置：必须归因修复，禁止重跑碰运气、禁止降门禁或扩大忽略；基线缩量后重建基线文件并随代码同批提交（v2 口径：docs/quality/DECISIONS.md 为正式阈值事实源，基线文件更新与门禁阈值变更同批走评审） | CI 失败归因记录与重跑次数核对；基线文件变更与代码提交同批核对 |
| SPEC-RELEASE-CONFIG-MANAGEMENT-08 | MUST | 新增可部署模块接线四件套同批交付：CI 构建/发布清单、编排配置（Compose 服务段）、配置中心 dataId、网关路由；任一件缺失视为模块未接线完成，禁止带残缺配置发布 | 模块接线清单逐项核对；发布物含四件套证据 |
| SPEC-RELEASE-CONFIG-MANAGEMENT-09 | MUST | CI 秘密走托管 secret 机制，口令不入库（凭据红线引用 SPEC-CODE-SECURITY-01，此处只管 CI 侧声明纪律）；发现历史泄密凭据按轮换 → 审计核查 → 仓库历史清理（按 Git 写授权机制执行）→ 补充拦截规则四步处置 | secret 声明清单核对；历史泄密处置四步留痕 |
| SPEC-RELEASE-CONFIG-MANAGEMENT-10 | MUST | 同发约束清单：方法/CORS 收紧、网关与前端加密开关切换、配置项联动切换等耦合类变更必须同批发布并逐项留痕，禁止拆开发布造成版本窗口不一致（v1 26/29 环境枚举剥离，泛化为「耦合变更同发清单」） | 同发清单逐项与实际发布批次对照 |
| SPEC-RELEASE-CONFIG-MANAGEMENT-11 | MUST | 同版本制品重推不生效时（如挂载直传更新）必须执行重启/重建并验证 healthy；验证口径沿用 SPEC-DEPLOYMENT-05（健康检查 + 关键 API + 指标），禁止「推完即算发布」 | 重启/重建操作记录与 healthy 验证证据核对 |

## §5 实施步骤

1. 批准后按节落库：4 份新规范分别落 docs/standards/product/business-analysis.md、docs/standards/product/domain-modeling.md、docs/standards/security/rbac-engineering.md、docs/standards/documentation/api-doc-release-notes.md；SPEC-RELEASE-CONFIG-MANAGEMENT 增补节随 ADV-32-SC-001 DRAFT 正文并入。
2. catalog/index/批准记录/领域总则引用行同步（documentation/STANDARD.md、security/STANDARD.md、product/STANDARD.md 增引用行；orchestration/STANDARD.md 现有 SPEC-RELEASE-CONFIG-MANAGEMENT 行标注规则数变化）。
3. 候选 C8（同发约束清单模式）随 RC-10 落地即吸收；C9（信创预检）/C10（行级数据权限）保留暂缓状态，触发条件由主控登记。
4. v1 源文件保持只读；本提案为规划产物，条款运行验证按各域 workflow 在对应阶段执行，规划期 NOT_RUN。

## §6 禁止例外

1. 禁止为绕过 BAL-04 而把 NFR 五项留白给开发阶段；禁止以「后续补」为由跳过泳道图与异常分支表（BAL-01）。
2. 禁止在多个 Controller/Service 散落 setStatus；禁止向 commons/util 倾倒业务逻辑（DMO-01/02）。
3. 禁止以网关单层校验替代下游服务内二次校验（RBE-01）；禁止绕过权限码唯一事实源维护第二套机器码（RBE-02）。
4. 禁止为出文档临时打开线上 Swagger（DOC-01）；禁止把 v1 环境绑定细节（26/29、EasyVQD、SM4 密钥字段名等）写入任何新规范正文。
5. 禁止 CI 失败重跑碰运气或降门禁（RC-07）；禁止带残缺接线四件套发布（RC-08）；禁止耦合类变更拆开发布（RC-10）。
6. 例外必须限范围/期限/责任人并有用户批准，与 CONTRACT.md 例外口径一致。

## §7 正反例

### 正例

- BAL-01：跨系统需求 PRD 评审记录含泳道图，每个环节标注触发角色/前置条件/异常兜底，并发占用冲突在异常分支表有对应行。
- DMO-02：分析任务类实体状态机收敛到单一领域服务，CAS 更新带影响行数校验，到期扫描任务兜底收敛僵尸运行态。
- RBE-02：新端点按按钮语义权限码登记，前端渲染条件与后端校验同码，api_path 写操作用精确端点而非模块前缀。
- RC-08：新模块合入同批提交 CI 构建清单、Compose 服务段、配置中心 dataId、网关路由四项，发布物有四件套证据。

### 反例

- BAL-01：PRD 只画理想正向路径，并发占用冲突与外部引擎超时全部留白。
- DMO-02：状态变更在 3 个 Service 中各自 setStatus，无 CAS 条件，并发操作击穿状态不变式。
- RBE-02：权限码与机器接口码两套并行，勾选查看权限即可调写接口（裸前缀越权面）。
- DOC-01：为生成接口文档临时打开线上 Swagger，暴露内部接口明细。
- RC-07：CI 失败后直接重跑 3 次碰运气通过，未归因未记录，门禁形同虚设。

## §8 验证交付

| 标准ID | 域 | 文件 | 规则数 | 核验责任 |
| --- | --- | --- | --- | --- |
| SPEC-BUSINESS-ANALYSIS | product | docs/standards/product/business-analysis.md | 4 | product_manager |
| SPEC-DOMAIN-MODELING | product | docs/standards/product/domain-modeling.md | 3 | product_manager |
| SPEC-RBAC-ENGINEERING | security | docs/standards/security/rbac-engineering.md | 3 | security_engineer |
| SPEC-API-DOC-RELEASE-NOTES | documentation | docs/standards/documentation/api-doc-release-notes.md | 3 | tech_writer |
| SPEC-RELEASE-CONFIG-MANAGEMENT（增补） | orchestration | 并入 ADV-32-SC-001 DRAFT 正文（RC-07~11） | 5 | main_orchestrator |

运行验证（NOT_RUN）：BAL-01~04、DMO-01~03、RBE-01~03、DOC-01~03、RC-07~11 待 v2 对应阶段按各域 workflow 执行，本任务为规划任务不运行业务验证。

## §9 版本维护

- 本提案 status DRAFT；经域 owner 评审 + Bean 批准后按节落库，批准记录登记各 standard_id、version、file、content_sha256、approved_by、approved_at、source、scope（STANDARDS-CHANGE.md 批准对象口径）。
- SPEC-RELEASE-CONFIG-MANAGEMENT 增补节随 ADV-32-SC-001 合并评审：若 ADV-32 先获批，本节以 APPROVED 修改流程出新一轮 DRAFT；若两节同批批准，合并落库并顺延编号。
- 候选 C9/C10 保留暂缓状态，触发条件登记在主控候选台账；触发前不随任何提案落正文。
- v1 源文件只读；本提案正文与 v1 条款的映射关系以本文件与 disposition.md 为准，后续修订走 STANDARDS-CHANGE.md 流程。
