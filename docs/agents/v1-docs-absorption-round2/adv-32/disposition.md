# ADV-32 逐份判定：v1 docs/16-project-and-delivery

判定基准：docs/agents/v1-docs-absorption/README.md 第 2 节（16-project-and-delivery 为 C 级候选，发布与配置管理有增量，后续可为 orchestration 域补提案）；v2 现状对照 docs/standards/orchestration/ 4 份细则与关联域细则（2026-11-21 抽读核验）。原则：只提案不直改、剥离 v1 环境绑定、按九项结构重写、领域归属按 registry。

## 1. RELEASE_AND_CONFIG_MANAGEMENT.md（RCM-01~04，共 4 条）

判定：吸收（增量成立）。

| v1 条款 | 内容 | v2 覆盖现状 | 判定 |
| --- | --- | --- | --- |
| RCM-01 | 环境矩阵与配置基线登记；配置中心变更先落 Git 再发布，禁止直改运行态配置与数据库配置表造成漂移 | deployment/environment-config.md 管单服务环境变量分层，无跨环境配置基线登记、无配置中心变更纪律条款 | 增量，吸收 |
| RCM-02 | 强制环境变量 fail-fast 声明 + .env.example 脱敏同步登记 + 禁止真实凭据入库 | deployment/environment-config.md 有环境变量管理；「必填变量缺失时 fail-fast 启动失败」的声明纪律与 example 文件同步无对应条款（凭据红线在 security/code-security 已有） | 增量（限声明纪律），吸收 |
| RCM-03 | 制品可追溯构建元数据（Commit SHA + 时间戳，禁止 latest）；新增/升级依赖走 SBOM → 基线比对 → 扫描门禁 | dependency-security（SBOM 与基线）与 quality baseline（CycloneDX、Trivy）已覆盖依赖侧；制品构建元数据、镜像 tag 纪律在 deployment/docker.md、deployment.md 无对应条款 | 增量（限制品追溯），吸收 |
| RCM-04 | 发版台账留痕：时间、目标环境、Commit/Tag、SQL 脚本、配置变更项、冒烟结果、回滚锚点，任何异常 5 分钟内可定位最近变更 | delivery-acceptance 管 Agent 交付报告，deployment.md 管部署步骤与验证，均无「发版台账」这一发布侧记录载体；回滚锚点无条款 | 增量，吸收 |

理由：4 条中 3 条（环境基线纪律、制品追溯、发版台账）为 v2 orchestration/deployment 均未覆盖的发布治理骨架；1 条与 deployment/environment-config 部分交叠，取其声明纪律部分。这是上一轮 README 判定「有增量」的直接来源。环境绑定（26/29 服务器编号、Nacos config_info 表名、Doris/EasyVQD 专属变量、具体 env 键名）全部剥离为通用规则。

## 2. PROJECT_MANAGEMENT.md（PM-01~04，共 4 条）

判定：部分吸收（PM-04 核心条款并入提案；PM-01/02/03 仍参考）。

| v1 条款 | 内容 | v2 覆盖现状 | 判定 |
| --- | --- | --- | --- |
| PM-01 | 里程碑分解与关键路径管理，同发耦合项标注 | product/business-process、acceptance-criteria 管流程与 AC，无里程碑/关键路径/同发耦合条款；v2 当前阶段（容器尚未业务接入）暂无多服务同发场景 | 仍参考（v2 进入多模块联调与容器化阶段再评估） |
| PM-02 | 范围变更与蔓延控制：迭代锁定后新增需求走范围变更评估，禁止夹带大重构 | task-management SPEC-TASK-MANAGEMENT-07 覆盖任务范围变化（前版本、差异、AC 影响、批准来源），management 侧已有抓手 | 仍参考（已被 SPEC-TASK-MANAGEMENT-07 覆盖） |
| PM-03 | RAID 台账（风险/假设/问题/依赖）治理与升级红线 | 无对应条款；属于项目经理角色方法论，v2 12 单元无 PM 角色，registry 无该写域 | 仍参考（无 owner 承接，不硬塞 orchestration） |
| PM-04 | Go / No-Go 发版放行门禁：质量与安全全绿、数据与配置就绪、同发与回滚预案、文档与交接四项 P0 检查 | delivery-acceptance 管 Agent 交付完整性（命令状态/任务状态/审批状态三分），无发布放行门禁语义；deployment.md 无放行清单 | 核心门禁四项吸收进提案 RC-06（服务器与模板文件名剥离） |

理由：PM-04 是发布管理规则的实际增量，与 RCM-04 台账构成「放行判定 + 留痕」闭环；PM-02 已被 task-management 覆盖，PM-01/PM-03 属项目管理方法论或依赖 v1 PM 角色，本轮不吸收、登记为复核备忘。

## 3. PRODUCT_DISCOVERY_AND_DESIGN.md（PD-01~04，共 4 条）

判定：不迁移（本域）；PD-04 登记为 product 域后续候选。

| v1 条款 | 内容 | v2 覆盖现状 | 判定 |
| --- | --- | --- | --- |
| PD-01 | 新立项必须归属产品主线，偏线需求书面立项 | product/product-requirements 管需求准入与优先级；「主线聚焦」属产品战略口径，v2 产品主线尚未固化 | 不迁移（product 域路线图阶段再评估） |
| PD-02 | MoSCoW / 价值-成本四象限 + MVP 切片 | product/user-stories、product-requirements 已含优先级与切片方法论 | 不迁移（已覆盖） |
| PD-03 | 功能退役评估：迁移方案、下线时间表、资产备份边界 | architecture 域管演进与退役（第一轮 13 分区候选已由 ADV-28 提案治理），重复 | 不迁移（与 ADV-28 范围交叠，避免双头） |
| PD-04 | 发布后 1–2 周轻量效果复盘（使用率、报错率、工单回流） | product 域无上线后度量条款；属产品域而非 orchestration 域 | 本域不迁移；登记 product 域候选（建议主控汇总时转记） |

理由：PD 文档是产品生命周期方法论，域归属在 product 而非 orchestration；其中 PD-02 与 v2 product 现有细则基本同源，PD-03 与 ADV-28 architecture 提案范围交叠，均不重复立条。

## 4. 汇总

| 文档 | 判定 | 去向 |
| --- | --- | --- |
| RELEASE_AND_CONFIG_MANAGEMENT.md | 吸收 | 提案 ADV-32-SC-001（RC-01~04 全部 4 条，环境绑定剥离） |
| PROJECT_MANAGEMENT.md | 部分吸收 | PM-04 四项门禁并入提案 RC-06；PM-01/03 仍参考；PM-02 已被 SPEC-TASK-MANAGEMENT-07 覆盖 |
| PRODUCT_DISCOVERY_AND_DESIGN.md | 不迁移（本域） | PD-04 登记 product 域候选，PD-01~03 留存 v1 只读参考 |

增量结论：成立。v2 orchestration 域管「Agent 协作编排」（调度、任务、工作流、交付验收），发布与配置管理是发布侧过程治理，现有 4 份细则与 deployment 域操作细则之间确有空洞，提案 6 条规则不与任何 APPROVED 条款重复或冲突。
