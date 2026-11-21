---
proposal_id: ADV-32-SC-001
status: DRAFT
source_agent: main_orchestrator
task_id: ADV-32
standard_id: SPEC-RELEASE-CONFIG-MANAGEMENT
kind: 新增规范（orchestration 领域，owner main_orchestrator）
current_version: 无（领域新增细则；orchestration 域 agent-dispatch、task-management、workflow-management、delivery-acceptance 及总则均保持不变）
source_docs: v1 docs/16-project-and-delivery/RELEASE_AND_CONFIG_MANAGEMENT.md（RCM-01~04，共 4 条）与 PROJECT_MANAGEMENT.md（PM-04，共 1 条；文档码 RCM/PM，v1.0，2026-11-18）
problem: v2 orchestration 域 4 份细则覆盖 Agent 协作编排（调度、任务包、工作流、交付验收），deployment 域覆盖部署操作与环境变量分层，但发布侧过程治理存在空洞：①无跨环境配置基线登记与配置中心变更纪律（禁止直改运行态配置造成漂移）；②无强制环境变量 fail-fast 声明与 example 文件同步纪律；③无制品可追溯构建元数据与镜像 tag 纪律；④无发版台账留痕与回滚锚点约定；⑤无发布放行门禁判定。v1 RCM 四条强制条款与 PM-04 放行门禁正是这块骨架，且属编排层过程规则而非部署操作细节。
evidence: v1 RCM-01~04、PM-04 逐条抽读核验（2026-11-21）；v2 交叠对照 docs/standards/orchestration/ 全部 4 份细则、docs/standards/deployment/ 6 份（environment-config、deployment、docker 逐份抽读）、docs/standards/security/dependency-security（SBOM/基线）与 docs/quality/DECISIONS.md、TOOLCHAIN.md（CycloneDX、Trivy 门禁现状）同日核验；逐条对照明细见同目录 disposition.md。运行时验证未执行，本提案阶段 NOT_RUN。
impact: main_orchestrator 新增配置基线登记、发版台账与放行门禁三项编排动作；devops_engineer 在实施发布时执行制品元数据、变量声明与台账登记义务（随批准生效）；不修改任何 APPROVED 规范正文；orchestration/STANDARD.md 独立细则清单批准后补一行引用。
alternatives: ①规则拆入 deployment 域 environment-config/deployment 修订（成本：两份 APPROVED 正文实质修改需重新批准绑定摘要，且配置基线登记与放行门禁属编排层跨域过程规则，归部署操作细则造成职责错位，与第一轮 SC-004 归 deployment 的划分逻辑不一致）；②不立提案仅作参考（成本：回到第一轮 C 级候选待决状态，发布漂移与放行无复核抓手）；本提案选 ③ 单份新增细则归 orchestration 域（owner main_orchestrator，与 delivery-acceptance 同 owner，衔接自然）。
verification: 配置基线登记与差异清单齐备性核对；环境变量声明扫描（部署清单中必填变量 fail-fast 形式 + .env.example 同步）；制品构建元数据字段核对；发版台账逐字段核对；放行门禁逐项判定留痕核对。运行时验证按实施任务实际执行，本提案阶段 NOT_RUN。
migration: 批准后写入 docs/standards/orchestration/release-config-management.md，更新 catalog/index 与批准记录；orchestration/STANDARD.md 独立细则清单增加引用行；docs/workflows/deployment-verification.md 如需引用放行门禁口径按其生命周期另行提案；无代码迁移，无接口变更。
owner_review: 待 main_orchestrator 域 owner 复核
approval: null
---

# 候选正文：发布与配置管理规范（DRAFT 1.0.0）

---
id: SPEC-RELEASE-CONFIG-MANAGEMENT
status: DRAFT
content_status: COMPLETE
version: 1.0.0
owner: main_orchestrator
---

# 发布与配置管理规范

规划对象：Main Orchestrator；来源：v1 docs/16-project-and-delivery/RELEASE_AND_CONFIG_MANAGEMENT.md（RCM-01~04）与 PROJECT_MANAGEMENT.md PM-04。v1 环境绑定（服务器编号与四环境矩阵命名、配置中心具体数据表、Doris/EasyVQD 等专属变量名、具体 CI Stage 编号与外部流水线地址、发版清单模板文件名）已剥离；事故背景压缩为一句话注记，只保留可迁移发布治理规则。与既有 orchestration 四份细则及 deployment 域细则冲突取更严者。

## 1. 目的和适用范围

跨环境配置基线、环境变量声明纪律、制品追溯、发版台账与发布放行门禁五项发布侧过程治理。触发：新增或变更部署环境、变更配置中心或环境变量清单、新增或升级依赖/镜像、执行服务发版、SQL 迁移或配置变更、重要版本放行评审。责任单元：main_orchestrator（基线登记、台账与门禁主持）；执行协作：devops_engineer（制品构建、变量声明、台账登记）、java_developer 与 vue_developer（交付可追溯制品与变更说明）、security_engineer（凭据红线交叉引用）。

输入：环境清单与差异说明、配置中心变更记录、构建产物元数据、SQL 迁移脚本清单、冒烟结果、回滚方案。

输出：配置基线登记、环境变量清单与 example 同步记录、发版台账、放行门禁判定记录。

## 2. 适用技术栈与事实源

根 pom.xml、package.json、AGENTS.md 与 docs/quality/DECISIONS.md 是事实源；依赖与镜像门禁按 docs/quality/TOOLCHAIN.md 接线状态如实报告，未接线阶段人工执行并如实记 NOT_RUN。环境数量与命名按项目实际部署形态登记，不预设固定矩阵；配置中心为 Nacos（AGENTS.md 技术栈基线），规则不绑定具体 dataId 命名。

## 3. 设计原则

配置以 Git 为唯一变更入口，运行态手工修改视为漂移缺陷；制品可追溯不依赖 latest；发布必有台账与回滚锚点，任何异常可短时定位最近一次变更；放行门禁是判定而非形式，任一 P0 项未通过即为 No-Go。

## 4. 逐条执行细则

| 规则ID | 级别 | 执行要求 | 核验方法 |
| --- | --- | --- | --- |
| SPEC-RELEASE-CONFIG-MANAGEMENT-01 | MUST | 全部部署环境维护配置基线登记；跨环境有意差异逐项登记并注明理由，任何未登记差异视为配置漂移缺陷；禁止直接修改运行中容器内文件或配置中心存储层造成不可追溯变更 | 基线登记与实际环境抽查比对，未登记差异计缺陷 |
| SPEC-RELEASE-CONFIG-MANAGEMENT-02 | MUST | 配置中心变更必须先在 Git 仓库落配置文件（评审留痕）再经发布通道生效；紧急变更事后补登记并说明原因；运行态与 Git 版本不一致时以 Git 为准回正或补登记 | Git 配置文件与配置中心生效版本一致性核对 |
| SPEC-RELEASE-CONFIG-MANAGEMENT-03 | MUST | 强制环境变量以 fail-fast 形式声明（缺失即启动失败），并在根 .env.example 或等价脱敏占位文件同步登记；新增必填变量未同步登记视为交付缺陷；真实凭据一律不入库（红线归 SPEC-CODE-SECURITY，此处只管声明纪律） | 部署清单必填变量扫描与 example 文件同步核对 |
| SPEC-RELEASE-CONFIG-MANAGEMENT-04 | MUST | 后端 JAR、前端 dist、Docker 镜像均具备可追溯构建元数据（Git Commit SHA + 构建时间戳）；容器镜像禁止以 latest 作为可部署 tag，发布引用具体版本或摘要 | 构建产物元数据字段与镜像 tag 抽查核对 |
| SPEC-RELEASE-CONFIG-MANAGEMENT-05 | MUST | 每次发版、SQL 迁移或配置变更在发版台账登记：发布时间、目标环境、涉及服务与 Commit/Tag、SQL 脚本名、配置变更项、冒烟结果、回滚锚点；台账缺失视为发布未完成 | 发版台账逐字段与实际发布记录核对 |
| SPEC-RELEASE-CONFIG-MANAGEMENT-06 | MUST | 重要版本放行前执行 Go / No-Go 门禁，任一 P0 项未通过即为 No-Go：①质量与安全门禁全绿（CI 门禁与 P0/P1 安全项清零）；②数据与配置就绪（迁移 SQL 与回滚 SQL 已验证、新增变量与配置变更清单明确）；③回滚预案就绪（回滚包/镜像与回退顺序确认）；④文档与交接同步（受影响文档更新、上线冒烟责任人落位）；门禁判定记录留痕并关联发版台账 | 放行判定记录逐项核对，P0 未通过仍发布计违规 |

## 5. 实施步骤与推荐做法

1. 部署环境新增或变更时先更新配置基线登记，差异逐项写理由。
2. 配置变更一律先落 Git 再走发布通道；变量清单变更同步 .env.example。
3. 构建期写入 Commit SHA 与时间戳元数据，镜像打具体版本 tag。
4. 发布时逐项填写发版台账，回滚锚点（镜像版本、SQL 回滚脚本、配置回退点）先于发布确认。
5. 重要版本按第 6 条四项 P0 逐项判定并留痕，No-Go 结论同步任务状态与未完成清单。

## 6. 禁止事项、失败及例外

禁止直改运行态配置不留痕；禁止未登记的环境差异；禁止 latest tag 上生产；禁止无台账发版；禁止无回滚锚点执行 SQL 迁移；禁止 P0 门禁未通过放行或以「先上线再补门禁」代替判定。例外记录规则 ID、理由、风险、替代控制、负责人、期限与用户批准来源，未批准维持原规则；紧急修复发版事后 24 小时内补全台账与门禁记录。

## 7. 实施示例与反例

正常：新增预发环境时先登记与生产的差异清单（副本数、资源限额），配置中心变更先提交配置文件评审再发布；发版台账记录镜像版本、SQL 脚本名与回滚锚点，异常时按台账 5 分钟内定位最近变更并回退。

反例：直接在运行容器内改配置文件「临时修复」且不登记（v1 一句话注记：曾因此形成漂移黑盒，排查耗时长）；镜像统一用 latest 部署导致无法确认线上版本；P0 安全门禁未清零仍放行并事后补记录。

## 8. 验证、工具和交付验收

适用工具：repository、agent-system、jira、notion；SBOM 与镜像扫描工具按 TOOLCHAIN.md 接线状态执行。配置基线、变量清单、发版台账与放行判定记录入 .artifacts/agent-system/<task>/release-config-management/（或指定台账目录，批准时定）。可判定验收：环境差异全登记、配置变更可追溯 Git 版本、必填变量 fail-fast 且 example 同步、制品元数据齐全、发版台账逐字段可查、放行门禁逐项判定留痕。

Workflow：docs/workflows/deployment-verification.md（发布类任务）与 feature-development.md（配置类变更）。命令 ID：system-verify。

## 9. 版本、评审及维护

1.0.0 DRAFT · 2026-11-21 · 来源 v1 RCM-01~04 与 PM-04 条款迁移（环境绑定已剥离；RCM-02 凭据红线归 SPEC-CODE-SECURITY 不重复立条，PM-04 同发耦合项随 v2 多服务阶段扩展）。关联：SPEC-AGENT-DISPATCH（调度授权）、SPEC-TASK-MANAGEMENT-07/08（范围变更与 Git 授权）、SPEC-DELIVERY-ACCEPTANCE（交付完整性）、SPEC-AGENT-WORKFLOW-MANAGEMENT（流程执行）、deployment/environment-config（环境变量分层）、deployment/deployment 与 deployment/backup-restore（部署操作与回滚执行）、SPEC-DEPENDENCY-SECURITY 与 docs/quality/TOOLCHAIN.md（SBOM/扫描门禁）。交叉以更严者为准；本规范管编排层过程治理，部署操作细节不重复立条。
