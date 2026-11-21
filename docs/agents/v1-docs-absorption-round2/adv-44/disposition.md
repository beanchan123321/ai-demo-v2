# ADV-44 逐份判定：v1 未覆盖分区补判（08-devops 其余 3 / 15-domain-engineering 3 / 17-delivery 其余 2）

判定口径：吸收（增量成立，条款级或整份进入承接方式）/ 仍参考（有可复用工程经验但 v2 暂无承接场景或触发条件未到）/ 不迁移（v2 已覆盖、环境绑定剥离后无独立增量或与 v2 规划冲突）。对照基线：docs/standards/catalog.json v1.4.1（70 份 APPROVED）、docs/quality/DECISIONS.md、AGENTS.md 技术栈基线与 docs/agents/STANDARDS-CHANGE.md；同轮查重对象为 ADV-28~32 与 ADV-29 的 7 份 DRAFT 提案。v2 已批准规范零修改，仅 DRAFT 与候选登记。

## 1. 逐份判定表

### 1.1 v1 docs/08-devops 其余（3 份；第一轮 MONITORING/INCIDENT 已进 SC-004，本单口径不含）

| # | v1 文档 | 条款 | 判定 | 增量对照 | 去向 |
| --- | --- | --- | --- | --- | --- |
| 1 | CI_CD.md（CIC，3 强制条款 + 结构表） | CIC-01~03 | 吸收（条款级 3 条并入 ADV-44-SC-001） | v2 SPEC-QUALITY-GATES-01~08 已定阈值为正式口径、必需检查三态与修复重跑纪律，但 CIC-01「禁止重跑碰运气、禁止降门禁 + 基线缩量重建基线同批提交」、CIC-02「新模块接线四件套」、CIC-03「CI 秘密走托管 secret + 历史泄密轮换与清史四步」在 v2 无一一对应强制条款 | 提案 SPEC-RELEASE-CONFIG-MANAGEMENT 增补 RC-07~09 |
| 2 | DEPLOYMENT.md（DEP，7 强制条款） | DEP-01~07 | 部分吸收（条款级 2 条并入 ADV-44-SC-001；其余不迁移） | 同发约束（DEP-04）与「同 tag 重推 jar 不热生效须 restart（DEP-02）」在 v2 deployment 域（SPEC-DOCKER 8 条、SPEC-DEPLOYMENT 8 条、SPEC-OBSERVABILITY-OPERATIONS 8 条）均无对应；环境矩阵、SQL 双机交付、jar 直传、回滚档位属 v1 26/29 环境绑定，且 SPEC-DEPLOYMENT-03/04/07 已覆盖制品追溯与健康回退语义 | RC-10 / RC-11；其余条款剥离后无独立增量 |
| 3 | DOCKER_K8S.md（DK8，6 强制条款 + §4/§5） | DK8-01~06 | 仍参考（无整份提案） | SPEC-DOCKER-01~08、SPEC-DEPLOYMENT-03/04、SPEC-PROJECT-SECURITY-06/07、SPEC-OBSERVABILITY-OPERATIONS-08 已覆盖静态 IP 钉位、防火墙与容器网络联动、镜像 tag 唯一与端口收敛语义；daemon 粘性 IP 排查口诀、连字符 docker-compose、buildah/COPY 层缓存三坑为 v1 26 机实测经验；v2 基建方向已收敛为 Docker Compose、K8s 清单留档不演进 | v1 只读参考（K8s 清单维护期经验随 v1 留存）；memory 已有同类实测条目，不重复沉淀 |

### 1.2 v1 docs/15-domain-engineering（3 份，完全未覆盖）

| # | v1 文档 | 条款 | 判定 | 增量对照 | 去向 |
| --- | --- | --- | --- | --- | --- |
| 4 | BUSINESS_ANALYSIS.md（BA，4 强制条款） | BA-01~04 | 吸收（提案 SC） | v2 product 域 4 份细则（SPEC-PRODUCT-REQUIREMENTS / BUSINESS-PROCESS / USER-STORIES / ACCEPTANCE-CRITERIA）覆盖 REQ 结构化、流程状态与 AC 可判定，但业务分析过程本身（跨角色泳道图 + 异常分支表、指标口径书面拍板 + 登记载体、存量迁移四列对照矩阵、NFR 五项显式量化）规则级对照全部缺位 | 新提案 SPEC-BUSINESS-ANALYSIS（ADV-44-SC-001，product 域） |
| 5 | DOMAIN_MODELING.md（DDD，3 强制条款） | DDD-01~03 | 吸收（提案 SC） | v2 空白确认：通用语言词典、聚合根一致性边界、到期收敛在 70 份 APPROVED 中无承载条款；SPEC-JAVA-CODING-02 管 Controller/Service/Mapper 分层，管不到聚合边界；SPEC-ARCH-INTEGRATION-GOVERNANCE-04（DRAFT）管定时任务并发锁，不是生命周期到期收敛；SPEC-DATA-ACCESS-03 分页上限与 DDD-02 CAS 更新交叉但现象不同（查询边界 vs 状态机并发保护） | 新提案 SPEC-DOMAIN-MODELING（ADV-44-SC-001，product 域，DMO-02 引用 DATA-ACCESS-03/06 不重复立条） |
| 6 | RBAC_AND_DATA_PERMISSION.md（RBP，4 强制条款） | RBP-01~04 | 吸收（条款级 3 条；RBP-04 部分吸收） | v2 security 域 7 份 + security/STANDARD.md 均为原则级（服务端校验、授权矩阵、越权处理、角色互斥、二次鉴别），RBP-01 网关+下游双层校验、RBP-02 权限码唯一事实源 + api_path 读写边界、RBP-03 三权互斥双入口 + step-up 动态码为工程级增量；RBP-04 行级五级数据权限为演进方向设计，v2 尚无业务表（AGENTS.md 技术栈基线无 dept_id/created_by 基线表述），全量吸收与 v2 现状冲突 | 提案 SPEC-RBAC-ENGINEERING（ADV-44-SC-001，security 域）+ 行级数据权限候选暂缓 |

### 1.3 v1 docs/17-delivery-and-enablement 其余（2 份；SECOPS 已由 ADV-31 判定）

| # | v1 文档 | 条款 | 判定 | 增量对照 | 去向 |
| --- | --- | --- | --- | --- | --- |
| 7 | FIELD_DELIVERY_AND_PRIVATE_DEPLOY.md（FDL，4 强制条款） | FDL-01~04 | 不迁移（FDL-01 离线包完整性保留为执行资产引用；FDL-02 信创预检模式登记候选暂缓） | v2 无私有化交付阶段（AGENTS.md 部署形态 Docker Compose，K8s 清单留档不演进）；信创环境（麒麟/openEuler、断网介质、现场强随机口令、端口收敛、验收移交）不迁移；SHASUMSUMS 完整性与空库 0 错误初始化链在 v1 对应物为 ADV-34/12 判定的 PRIVATE_DELIVERY_HANDOVER_TEMPLATE（不迁移）与 FDL-04 场景（v2 未规划） | v1 只读参考 + 候选（信创预检清单模式，暂缓） |
| 8 | TECHNICAL_WRITING_AND_API_DOCS.md（TW，3 强制条款） | TW-01~03 | 吸收（提案 SC；TW-01 加密标注要素部分吸收） | v2 documentation 4 份细则为方法论级；TW-01 七要素 Markdown 契约（对应 springdoc/knife4j 保留但默认关闭的 AGENTS.md 口径）、TW-02 双视角 Release Notes、TW-03 排障 Runbook 五段式 + 季度除陈 + 3 个工作日沉淀时限为 v2 完全空白；SM4 加密标注要素属 v1 管线特有，剥离后保留「传输加密与信封要求」占位标注位 | 新提案 SPEC-API-DOC-RELEASE-NOTES（ADV-44-SC-001，documentation 域） |

汇总口径：判定对象 8 份（吸收 5：CI_CD 条款级 3 条、BA/DDD 整份 7 条款、TW 整份 3 条款、RBP 条款级 3 条；部分吸收 2：DEPLOYMENT 条款级 2 条、RBP-04 部分；仍参考 2：DOCKER_K8S、FIELD_DELIVERY；不迁移 1：FDL 正文）。总判定行 8，覆盖登记 10 份文件（第 6、7 行各含 1 份候补文件说明）。

## 2. 与 v2 现有规范的增量对照（逐份摘要）

| v1 文档 | v2 对照规范（已批准 APPROVED） | 结论 |
| --- | --- | --- |
| CI_CD | SPEC-QUALITY-GATES-01~08（阈值口径 / 三态纪律 / 修复重跑）+ docs/quality/TOOLCHAIN.md | 过程纪律未覆盖：门禁失败禁重跑碰运气、基线缩量同批提交、新模块接线四件套、泄密历史处置 |
| DEPLOYMENT | SPEC-DOCKER-01~08 / SPEC-DEPLOYMENT-01~08 / SPEC-OBSERVABILITY-OPERATIONS-01~08 | 操作与验证语义已覆盖（制品追溯 / 健康验证 / 回退 / 静态地址钉位）；缺口为同发约束清单与制品热更新坑 |
| DOCKER_K8S | SPEC-DOCKER / SPEC-DEPLOYMENT-03（K8s 清单留档不演进）/ SPEC-PROJECT-SECURITY-06/07 | 已覆盖语义为主；粘性 IP 等实测陷阱属运维经验，v2 memory/ 已有同类条目 |
| BUSINESS_ANALYSIS | SPEC-PRODUCT-REQUIREMENTS / BUSINESS-PROCESS / USER-STORIES / ACCEPTANCE-CRITERIA（规则级全量对照） | 4 份细则无一份管「需求进入 PRD 之前」的分析过程（泳道建模 / 口径拍板 / 迁移对照 / NFR 提取） |
| DOMAIN_MODELING | SPEC-SYSTEM-ARCHITECTURE-02/03 / SPEC-JAVA-CODING-02 / SPEC-DATA-ACCESS-03/06 / ADV-28 AIG-04（DRAFT） | 限界上下文 / 通用语言 / 聚合根 / 状态机 / 到期收敛全空白；与 DATA-ACCESS-03 分页上限交叉但非同一规则 |
| RBAC_AND_DATA_PERMISSION | SPEC-AUTHORIZATION-01~08 / SPEC-DATA-SECURITY-01~08 / SPEC-PROJECT-SECURITY-03~05 | 双层校验与三权双入口为工程级增量；行级数据权限模型与 v2 当前现状冲突（无业务表） |
| FIELD_DELIVERY_AND_PRIVATE_DEPLOY | AGENTS.md（部署形态）+ ADV-34 模板判定 + docs/quality/TOOLCHAIN.md | v2 无私有化场景，规范不迁移；离线包完整性 / 环境预检 / 强随机口令轮换为可复用方法论，登记候选 |
| TECHNICAL_WRITING_AND_API_DOCS | SPEC-DOCUMENTATION-STRUCTURE / WRITING / VERSIONING / SYNC（规则级全量对照） | 方法论已覆盖（版本 / 双端 / 目录 / 除陈标退役）；七要素契约、双视角 Release Notes、Runbook 五段式无载体条款 |

## 3. 候选清单（与 7 份 DRAFT 提案逐条查重无重复立项）

| 编号 | 来源 | 增量内容 | 建议归属 | 承接方式 |
| --- | --- | --- | --- | --- |
| C8 | DEPLOYMENT.md（DEP-04） | 同发约束清单模式：方法/CORS 收紧、网关-前端加密开关、配置切换类变更必须同批发布并留痕（泛化为「耦合类变更同发清单」） | devops_engineer / deployment 域 | 并入 ADV-44-SC-001 提案 RC-10；v2 多服务联调阶段生效 |
| C9 | FIELD_DELIVERY_AND_PRIVATE_DEPLOY.md（FDL-02） | 信创环境预检清单模式：OS/架构/CPU/内存/独立数据盘（禁根分区）+ Swap 基线 + 脏页写回 + 防火墙-容器联动，进场前逐项核验 | devops_engineer / deployment 域 | 暂缓（v2 进入私有化/信创阶段再提案）；C9 不随本轮 SC 提案 |
| C10 | RBAC_AND_DATA_PERMISSION.md（RBP-04） | 行级数据权限五级模型（ALL / DEPT_AND_SUB / DEPT_ONLY / SELF / CUSTOM）+ 业务主表 dept_id/created_by 预留 | security_engineer / security 域 | 暂缓（v2 业务表建立阶段评估；全量吸收与 v2 现状冲突） |
| C11（弱增量备忘，不占候选编号） | TECHNICAL_WRITING | 契约七要素中「传输加密与信封要求」标注位 | tech_writer / documentation 域 | 已并入 ADV-44-SC-001 DOC-01（第②要素）；标注为可折叠要素 |
| C12（弱增量备忘，不占候选编号） | DOMAIN_MODELING.md（DDD-02） | 状态变更 CAS 更新 + 影响行数校验在 v2 由 SPEC-DATA-ACCESS-03/06 语义承载（查询分页上限 + 更新条件精确性） | java_developer / backend 域 | 不单独立项；DOMAIN-MODELING 提案 DMO-02 引用 SPEC-DATA-ACCESS-03/06，不重复立条 |
| C13（弱增量备忘，不占候选编号） | VUE_STANDARDS.md（VUE-05，ADV-33 仍参考状态） | 图表实例 dispose 时序（销毁先于重绘/卸载） | vue_developer / frontend 域 | 与 SPEC-DESIGN-CHARTING-05（DRAFT，实例监听重绘与卸载销毁）查重后无实质重复，不重复立项；如主控维持原文本，建议在 charting 提案正文补一句 dispose 时序说明 |
| C14（弱增量备忘，不占候选编号） | PRODUCT_REQUIREMENTS.md（PRD-02/03） | 权限种子四件套 + 需求追踪矩阵五态 | product_manager / product 域 | 按 ADV-33 对 01-product/PRODUCT_REQUIREMENTS 的同构判定维持不迁移；若主控在 product 域路线图中需要该模式，与 C1（口径登记模式）合并评估，避免同一分区两个单对同一条款给出冲突结论 |

候选汇总：新增候选 3（C8/C9/C10）+ 弱增量备忘 4（C11~C14）；无一条与 ADV-28~32 及 ADV-29 提案重复立项。

## 4. 完整规范级增量：DRAFT 提案 ADV-44-SC-001

### 4.1 提案清单

| 提案 ID | 标准ID | 目标规范 | 域 | 规则数 | 来源条款 |
| --- | --- | --- | --- | --- | --- |
| ADV-44-SC-001 | SPEC-BUSINESS-ANALYSIS / SPEC-DOMAIN-MODELING / SPEC-RBAC-ENGINEERING / SPEC-API-DOC-RELEASE-NOTES / SPEC-RELEASE-CONFIG-MANAGEMENT | 4 新增规范 + 1 既有 DRAFT 增补 | product / security / documentation / orchestration | 18 | BA-01~04、DDD-01~03、RBP-01~03、TW-01~03、CIC-01~03、DEP-02/04 |

### 4.2 提案正文要点（九项结构完整版见 §5 提案文件）

- SPEC-BUSINESS-ANALYSIS（4 条）：跨角色/跨系统需求泳道图 + 异常分支表（剥离 EasyVQD/视频检测示例）→ BAL-01；指标口径可验证公式 + 书面拍板登记载体 → BAL-02；存量迁移四列对照矩阵（旧功能点 ↔ 新设计 ↔ 有意变更/裁剪 ↔ 数据迁移映射，防「做了但闭环断链」）→ BAL-03；NFR 五项显式量化（数据量级/并发响应/安全合规/外部依赖 SLA/可追溯验收）→ BAL-04。
- SPEC-DOMAIN-MODELING（3 条）：限界上下文与通用语言词典（中英对照、唯一业务定义，防止跨域术语漂移）+ 子域包边界约束（禁止向 commons/util 倾倒业务逻辑）→ DMO-01；状态机全量枚举 + 触发事件 + 前置条件 + 合法流转边 + 终态判定 + 并发保护策略，状态变更收敛到领域服务统一执行，CAS 条件更新引用 SPEC-DATA-ACCESS-03/06，带有效期运行态实体强制到期收敛（扫描兜底）→ DMO-02；聚合根一致性边界（聚合内部经聚合根入口维护，禁止绕过聚合根直接改子表；跨聚合只存业务主键 ID）→ DMO-03。
- SPEC-RBAC-ENGINEERING（3 条）：网关剥离外部身份头 + 下游敏感写接口按钮级二次校验或资源归属校验（fail-closed，不依赖网关单层）→ RBE-01；权限码唯一事实源（前后端同码，禁第二套机器码）+ api_path 读写边界（GET 读前缀 / 写精确端点 / 删除精确通配，根治裸前缀越权）→ RBE-02；三权互斥双入口校验 + 高危操作 step-up 动态码（引用 SPEC-PROJECT-SECURITY-04，不重复立条）→ RBE-03。
- SPEC-API-DOC-RELEASE-NOTES（3 条）：接口契约七要素 Markdown（路径/方法/鉴权级别/参数表/响应示例/错误码/幂等与限流约束/变更兼容性说明；传输加密与信封要求为可折叠标注位，剥离 SM4 管线绑定）→ DOC-01；双视角 Release Notes（业务视角禁内部表名类名，运维视角含同发耦合服务/新增必填变量/SQL 路径/配置变更/回滚顺序）→ DOC-02；排障 Runbook 五段式（现象/排查口诀/根因/修复命令/预防措施）3 个工作日沉淀 + 季度除陈巡检（下线模块文档移入 archive、失效规范标退役指向接替，与 SPEC-DOCUMENTATION-STRUCTURE-07 一致）→ DOC-03。
- SPEC-RELEASE-CONFIG-MANAGEMENT 增补（RC-07~11，5 条；原 DRAFT 6 条不改动）：CI 门禁失败禁重跑碰运气/禁降门禁，基线缩量重建基线并同批提交 → RC-07；新增可部署模块接线四件套（CI 构建列表 + 编排配置 + 配置中心 dataId + 网关路由，同批变更同批发布）→ RC-08；CI 秘密走托管 secret，口令不入库，历史泄密轮换 + 仓库清史（按 Git 写授权机制执行）→ RC-09；同发约束清单（方法/CORS 收紧、网关-前端加密开关、配置切换类变更必须同批发布并留痕）→ RC-10；同版本制品重推不生效时必须执行重启/重建并验证 healthy，禁止「推完即算发布」→ RC-11。

### 4.3 领域归属判定

- SPEC-BUSINESS-ANALYSIS / SPEC-DOMAIN-MODELING → product 域（owner product_manager）：条款对象是需求分析过程与领域建模产物，与 product 4 份细则同责；不拆 architecture 域，避免与 ADV-28 AIG（集成治理）范围交叠。
- SPEC-RBAC-ENGINEERING → security 域（owner security_engineer）：条款对象是权限工程实施红线，与 SPEC-AUTHORIZATION（原则级）与 SPEC-PROJECT-SECURITY（运行安全）形成「原则 → 工程 → 运行」三层；不拆 product 域，避免越权判定。
- SPEC-API-DOC-RELEASE-NOTES → documentation 域（owner tech_writer）：条款对象是文档产物纪律，与 documentation 4 份细则同责；SM4/信封等 v1 管线绑定剥离后归「传输加密标注位」，不迁移具体技术细节。
- SPEC-RELEASE-CONFIG-MANAGEMENT 增补 → orchestration 域（owner main_orchestrator）：CI/发布纪律与 ADV-32 RC-01~06 同责同域；v2 deployment 域管操作与验证，orchestration 域管过程纪律，与 ADV-32 归属判定一致。

## 5. 提案文件

完整提案（提案头 + 九项结构）见本目录 [ADV-44-SC-001-uncovered-partitions.md](./ADV-44-SC-001-uncovered-partitions.md)；一提案多标准结构，五个 standard_id 分节起草，逐节含独立规则表与验证方式，避免主控二次拆分。

## 6. 自测记录

- 命令：py -3 .agents/tools/verify_agents.py（仓库根目录执行，2026-11-21）。
- 结果：退出码 0，status PASS，checks 1607，failed 0，报告 .artifacts/agent-system/design-validation.json。
- 归属说明：本单新增 3 个文件（context.md、disposition.md、ADV-44-SC-001-uncovered-partitions.md）均在本单写域 docs/agents/v1-docs-absorption-round2/adv-44/ 内；ADV-33 同日收尾时全局校验 PASS（1607 项），本单产物不新增失败项。

## 7. 未决点

1. 5 个 standard_id 最终登记与编号去重由主控统一收口；与 ADV-32 提案（RC-01~06）合并评审时确认 RC-07~11 编号顺延。
2. BAL-04 的 NFR 五项枚举沿用 v1 口径，product_manager 若按 v2 阶段调整枚举值（如延迟容忍度单位）不影响条款结构。
3. RBE-03 step-up 动态码默认值沿用 v1 TOTP 口径，security 域 owner 评审时可按 v2 现状调整具体算法。
4. C9/C10 暂缓条款的触发条件（私有化/信创交付阶段、业务表建立阶段）由主控登记；触发前不随任何提案落正文。
5. C13/C14 弱增量备忘如需推进，分别与 SPEC-DESIGN-CHARTING 提案评审、C1 候选合并评估，不在本单重复立项。
