---
id: SPEC-RELEASE-CONFIG-MANAGEMENT
status: APPROVED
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
| SPEC-RELEASE-CONFIG-MANAGEMENT-07 | MUST | CI 门禁失败处置：必须归因修复，禁止重跑碰运气、禁止降门禁或扩大忽略；基线缩量后重建基线文件并随代码同批提交（v2 口径：docs/quality/DECISIONS.md 为正式阈值事实源，基线文件更新与门禁阈值变更同批走评审） | CI 失败归因记录与重跑次数核对；基线文件变更与代码提交同批核对 |
| SPEC-RELEASE-CONFIG-MANAGEMENT-08 | MUST | 新增可部署模块接线四件套同批交付：CI 构建/发布清单、编排配置（Compose 服务段）、配置中心 dataId、网关路由；任一件缺失视为模块未接线完成，禁止带残缺配置发布 | 模块接线清单逐项核对；发布物含四件套证据 |
| SPEC-RELEASE-CONFIG-MANAGEMENT-09 | MUST | CI 秘密走托管 secret 机制，口令不入库（凭据红线引用 SPEC-CODE-SECURITY-01，此处只管 CI 侧声明纪律）；发现历史泄密凭据按轮换 → 审计核查 → 仓库历史清理（按 Git 写授权机制执行）→ 补充拦截规则四步处置 | secret 声明清单核对；历史泄密处置四步留痕 |
| SPEC-RELEASE-CONFIG-MANAGEMENT-10 | MUST | 同发约束清单：方法/CORS 收紧、网关与前端加密开关切换、配置项联动切换等耦合类变更必须同批发布并逐项留痕，禁止拆开发布造成版本窗口不一致（v1 26/29 环境枚举剥离，泛化为「耦合变更同发清单」） | 同发清单逐项与实际发布批次对照 |
| SPEC-RELEASE-CONFIG-MANAGEMENT-11 | MUST | 同版本制品重推不生效时（如挂载直传更新）必须执行重启/重建并验证 healthy；验证口径沿用 SPEC-DEPLOYMENT-05（健康检查 + 关键 API + 指标），禁止「推完即算发布」 | 重启/重建操作记录与 healthy 验证证据核对 |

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

适用工具：repository、agent-system、jira、notion；SBOM 与镜像扫描工具按 TOOLCHAIN.md 接线状态执行。配置基线、变量清单、发版台账与放行判定记录入 .artifacts/agent-system/<task>/release-config-management/（或主控指定的台账目录）。可判定验收：环境差异全登记、配置变更可追溯 Git 版本、必填变量 fail-fast 且 example 同步、制品元数据齐全、发版台账逐字段可查、放行门禁逐项判定留痕。

Workflow：docs/workflows/deployment-verification.md（发布类任务）与 feature-development.md（配置类变更）。命令 ID：system-verify。

## 9. 版本、评审及维护

1.0.0 / 2026-11-21 / 初版生效（v1 吸收第二轮，Bean 批准）。批准号 ADV-12-APPROVAL-20261121-R2；来源任务 ADV-32、ADV-44；批准记录见 docs/agents/approvals/ADV-12-approved.json（round2_approval）。

RC-01~06 源自 ADV-32-SC-001，RC-07~11 源自 ADV-44-SC-001 §4.5 增补节，同批合并落库并顺延编号，ADV-32 未决点按 ADV-44 增补节归并。

来源：v1 docs/16-project-and-delivery/RELEASE_AND_CONFIG_MANAGEMENT.md RCM-01~04 与 PROJECT_MANAGEMENT.md PM-04（RCM-02 凭据红线归 SPEC-CODE-SECURITY 不重复立条；PM-04 同发耦合项扩展为 RC-10/RC-11）。关联：SPEC-AGENT-DISPATCH（调度授权）、SPEC-TASK-MANAGEMENT-07/08（范围变更与 Git 授权）、SPEC-DELIVERY-ACCEPTANCE（交付完整性）、SPEC-WORKFLOW-MANAGEMENT（流程执行）、deployment/environment-config（环境变量分层）、deployment/deployment 与 deployment/backup-restore（部署操作与回滚执行）、SPEC-DEPENDENCY-SECURITY 与 docs/quality/TOOLCHAIN.md（SBOM/扫描门禁）。交叉以更严者为准；本规范管编排层过程治理，部署操作细节不重复立条；实质修改按 docs/standards/LIFECYCLE.md 先立新 DRAFT。

