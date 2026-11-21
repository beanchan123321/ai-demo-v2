# ADV-33 逐份判定：v1 docs 参考分区（8 分区 49 份）

判定基准：docs/agents/v1-docs-absorption/README.md 第 2 节第一轮分区判定 + ADV-28~32 已落提案结论；v2 现状对照 docs/standards/catalog.json、index.json 与各域 STANDARD.md/细则（2026-11-21 抽读核验）。本单为纯复核单：只判定与登记候选，不直接起草完整规范提案；候选条款由主控汇总转记归属领域后走 STANDARDS-CHANGE 流程。判定口径：吸收（增量真实、有明确承接方式）/ 仍参考（v2 暂无承接场景，保留 v1 只读参考）/ 不迁移（环境绑定、已被 v2 覆盖或与 v2 规划冲突）。

## 1. 00-governance（5 份）

| 文档 | 条款 | 判定 | 理由（v2 对照） |
| --- | --- | --- | --- |
| CHANGE_MANAGEMENT.md | CHG-01~08 | 不迁移 | 同步义务被 SPEC-DOCUMENTATION-STRUCTURE-07（历史标替代关系）与 LIFECYCLE.md 覆盖；种子脚本/共库/下线清单被 SPEC-DBA-OPERATIONS 与 deployment/docker.md 覆盖；高影响变更确认被 CONTRACT.md §9 独立验收覆盖；CHG-01/02（代码变更强制同步 AGENTS.md 对应章节表）在 v2 无一一对应权威表体系，AGENTS.md 仅含技术栈基线表与关键约定，增量极弱，不构成真实空洞 |
| DOCUMENT_STANDARDS.md | DOC-01~08 | 不迁移 | 长期规范与时点报告落位、workflow/runbooks/artifacts/Notion 导航/索引/退役标替代/链接检查被 SPEC-DOCUMENTATION-STRUCTURE-01~08 全覆盖；退役不删除对应 STRUCTURE-07；单一事实源对应 STRUCTURE-02（不建重复正文）；代码引用带定位对应 STRUCTURE-08；版本记录对应 STRUCTURE-04（标双端版本） |
| VERSION_MANAGEMENT.md | VER-01~06 | 不迁移 | 分支模型（master/change-mini-app 单向合并）为 v1 特有环境；AI 禁 commit/push 工作区纪律已被 CONTRACT.md §10 覆盖；SemVer/tag 唯一/回滚保障由 deployment/docker.md 与 ADV-32-SC-001（RCM-03 制品追溯）覆盖；26/29 环境绑定剥离后无独立增量 |
| PROJECT_STANDARDS.md | STD-01~04 | 不迁移 | 总入口/文档码注册表是 v1 docs/00-17 体系自身导航，v2 对应物为 docs/standards/catalog.json + index.json（已存在）；STD-04 权威优先级（安全→体系→AGENTS.md）在 v2 未显式成文，但 CONTRACT.md §5 标准准入语义与 docs/quality/DECISIONS.md 正式口径事实源已覆盖，属模式确认非新增规则 |
| ROLE_RESPONSIBILITIES.md | ROL-01~02 | 不迁移 | 18 岗位职责/RACI 由 v2 13 个 Agent TOML + agents/runbooks/*.md + agents/registry.json（角色/写域/规范/工具绑定）结构性覆盖；「职责不可缺位」原则由 CONTRACT.md §0 风险模式（QUICK/STANDARD/FULL）与 §9 独立验收覆盖 |

小计：吸收 0 / 仍参考 0 / 不迁移 5。

## 2. 01-product（3 份）

### 2.1 BUSINESS_RULES.md 口径登记模式专项复核结论

上轮备注「复核时顺手吸收」，本轮专项复核结论如下。

1. 模式本身有真实增量。v1 BIZ 文件按域（权限账号/告警通知/视频检测/数据 BI/通用）组织「跨页面跨服务生效的口径级规则」，标注强制口径，并明确定位「具体实现以代码为准，本文件登记口径级规则」。这是独立于 SPEC-ACCEPTANCE-CRITERIA（管 AC）与 SPEC-PRODUCT-REQUIREMENTS（管 REQ）之外的第三层规则组织模式，在 v2 product 域 4 份规范（acceptance-criteria、product-requirements、business-process、user-stories）中未显式覆盖。
2. 条款内容全部不适用。BIZ-01~10 全部是 v1 业务实现口径（RBAC/三权互斥/TOTP/告警策略/任务状态机/BI 分享归属/数据集口径/时间 ID 格式），v2 产品尚未有业务功能。
3. 承接方式：登记候选 C1——product_manager 在 v2 业务功能落地阶段建立同等结构（新增 docs/standards/product/business-rules.md，或在 product STANDARD.md 补组织性条款），承接方式标注「并入后续提案（product 域细则扩展）」。上轮「复核时顺手吸收」判定修正为：吸收对象是组织模式而非条款内容，条款级内容全部不迁移。

### 2.2 逐份判定

| 文档 | 条款 | 判定 | 理由（v2 对照） |
| --- | --- | --- | --- |
| BUSINESS_RULES.md | BIZ-01~10 | 吸收（模式级，登记 C1） | 见 2.1 专项复核结论：条款内容全部不适用，口径登记组织模式为 product 域真实增量 |
| ACCEPTANCE_STANDARDS.md | ACC-01~07 | 不迁移 | ACC-01 与 SPEC-ACCEPTANCE-CRITERIA-01~08 同构（Given/When/Then、正常异常分编号、权限/界面/验证方法/N&A/变更保留）；ACC-02 三角色视角被 AC-04（未登录/无权/跨租户）覆盖；ACC-03 发版冒烟为 v1 部署环境口径，v2 deployment 域已有部署验证条款；ACC-04 门禁全绿被 SPEC-QUALITY-GATES 覆盖；ACC-05 安全验收被 security/secure-development 覆盖；ACC-06 性能证据被 ADV-30 SPEC-PERFORMANCE-TESTING 覆盖；ACC-07 六维检测为 v1 质量平台特有方法论，v2 无对应框架（ADV-31 已处理安全补充） |
| PRODUCT_REQUIREMENTS.md | PRD-01~03 | 不迁移 | PRD-01 需求登记被 SPEC-PRODUCT-REQUIREMENTS-01/02 + task-management 覆盖；PRD-02 菜单/权限同步为 v1 RBAC 体系特有（菜单种子/权限码/网关路由四件套），v2 无同套体系；PRD-03 需求追踪矩阵五态结论被 SPEC-DELIVERY-ACCEPTANCE-01/02（逐 AC 映射 + modified/new 分离）覆盖语义 |

小计：吸收 1（BUSINESS_RULES，模式级，条款级 0）/ 仍参考 0 / 不迁移 2；候选 C1。

## 3. 04-frontend（本单复核其余 11 份）

| 文档 | 条款 | 判定 | 理由（v2 对照） |
| --- | --- | --- | --- |
| API_LAYER.md | REQ-01~08 | 不迁移 | frontend/api-requests.md 已覆盖统一客户端/baseURL/认证凭证管理；按域一模块/拦截器统一/超时档位/禁自动重试与竞态守卫/分页全量限制/缓存键/错误码字典均为 v1 实现层细则；核心模式「请求层收敛、组件层不重复」被 SPEC-API-REQUESTS-01/02 语义覆盖；剥离 SM4/信封等 v2 不存在的技术后无独立增量 |
| BUILD_COMPATIBILITY.md | BLD-01~06 | 不迁移 | VITE_* 键清单/env 构建期纪律/es2019+chrome70 兼容基线/lint --max-warnings 0/Prettier/产物纪律全部是 v1 ai-admin 实际构建配置；v2 尚无前端应用（SPEC-VUE-DEVELOPMENT-01 明确缺应用时单独批准搭建范围），等 v2 前端建立时参考 |
| COMPONENT_STANDARDS.md | FEC-01~10 | 仍参考 | 三层组件来源/准入门槛/弹窗守卫/表格列宽/表单回显/上传下载/加载防重/刷新契约/图表 dispose/富文本 sanitize 由 v1 实测经验驱动；SPEC-FRONTEND-COMPONENTS-01/02 已覆盖复用与 props/emit/slot 契约；v1 五条实测教训（无 prop 校验静默/千行组件/双提交/loading 防重/表格回显禁混用）可作 code-review 参考 |
| ERROR_HANDLING.md | ERR-01~06 | 仍参考（弱增量候选 C3） | 三层捕获（unhandledrejection/ErrorBoundary/request 拦截）/分层不越权/用户可见口径/console 纪律/字典维护/escapeHtml 安全边界为 v1 ai-admin 具体实现模式；后端侧被 SPEC-EXCEPTIONS-AND-LOGGING-01/02 覆盖；console 三级纪律（log 禁/warn 带上下文/error 带错误对象禁打印 Token）在 v2 无显式前端对应条款，登记候选 C3，Vue 应用建立时顺手吸收 |
| MICRO_FRONTEND.md | MFE-01 | 不迁移（明确理由） | v2 AGENTS.md 明确工程形态为多模块微服务（ADV-13），前端架构路线未含微前端；MFE 条款绑定 change-mini-app 分支 + micro-admin monorepo + micro-app-manager 服务（已下线无后端支撑），在 v2 无承接场景，与 v2 规划冲突 |
| PERFORMANCE.md | FPF-01~05 | 仍参考 | 分页≤200/轮询克制/大渲染/懒加载核心原则已被 ADV-30 SPEC-PERFORMANCE-TESTING 与 SPEC-API-REQUESTS 语义覆盖；SM4 开销为 v1 网关加密体系特有；5 个实测陷阱表随 v1 前端留存 |
| RESPONSIVE_LAYOUT.md | RSP-01~14 | 吸收（工程化三原则，登记 C2） | SPEC-RESPONSIVE-DESIGN-01~08 为方法论级（断点由内容确定/窄屏保留核心任务/触控目标/缩放/hover 依赖/弹层安全区/状态×宽度矩阵），无 v1 的工程化粒度；真实增量为三原则：断点边界唯一集合（五锚点断点集）、闭区间法上边界-1 防重叠、弹性优先断点兜后；密度只经令牌与栅格、图表 ResizeObserver、CI 门禁 GW-FE-RSP-BREAKPOINT 一并作提案素材；剥离 v1 实测陷阱行号与存量 22 处收敛清单。承接方式：ui_ux_designer 后续 responsive 工程化细则提案（并入后续提案） |
| ROUTING.md | RT-01~05 | 仍参考 | meta 字段口径/公开路由白名单/守卫五步/接入七步/路由参数纪律绑定 v1 ai-admin router/index.js 现状；v2 无 Vue 页面；守卫纪律（禁异步阻塞/权限不过回首页/五条链路回归）作未来参考 |
| VUE_STANDARDS.md | VUE-01~08 | 仍参考 | SPEC-VUE-DEVELOPMENT-01/02 已覆盖组合式/单职责/复用；体量红线 800 行与标签闭合禁拆为 v1 用户拍板的具体规则，v2 未对应，作 vue_developer 后续评审参考（弱增量，不需独立提案，不占候选编号） |
| FRONTEND_STANDARDS.md | FE-01~10 | 不迁移 | 工程目录/api 封装/SM4 开关/权限码渲染/令牌/组件体量/提交命令/发版注意全部绑定 v1 ai-admin 工程结构；FE-01 无 i18n/FE-02 拦截器 unwrap/FE-03 写请求 data 传体为 v1 加密体系特有 |
| FORM_VALIDATION.md | FV-01~12 | 仍参考 | SPEC-ACCEPTANCE-CRITERIA-01~02 覆盖 AC 可判定性；空值三态/三层长度对齐/唯一校验落点/保存中四禁为 v1 前端实现层细则；字段约束表六列（必填/空值语义/长度/格式/业务约束/后端注解）可作 product_manager 设计字段字典的参考结构（弱增量，不立候选） |

小计：吸收（经候选承接）1（RESPONSIVE_LAYOUT → C2，并入后续提案）/ 仍参考 7 / 不迁移 3（MICRO_FRONTEND、API_LAYER、FRONTEND_STANDARDS）/ 弱增量候选另含 C3（console 纪律，随 ERROR_HANDLING 仍参考登记）。

## 4. 05-backend（5 份）

| 文档 | 条款 | 判定 | 理由（v2 对照） |
| --- | --- | --- | --- |
| JAVA_STANDARDS.md | JAVA-01~11 | 仍参考（弱增量候选 C4） | SPEC-JAVA-CODING-01/02、SPRING-BOOT-DEVELOPMENT-01/02、TRANSACTIONS-01/02、EXCEPTIONS-AND-LOGGING-01/02、DATA-ACCESS-01/02 已覆盖构造注入/common 复用/异常统一/日志纪律/定时任务三要素/ThreadLocal 红线/事务边界等核心工程规则；JAVA-09（Jackson3 Long→String Boot4 陷阱，HTTP 序列化配置失效）登记候选 C4，spring-boot-development 增补时顺手吸收；JAVA-10（AI-GEN 标签）v2 无对应条款，registry 保护规则已管 Git 提交，不立候选 |
| SPRING_BOOT_STANDARDS.md | SPR-01~12 | 仍参考（弱增量候选 C5） | Gateway 配置前缀/WebFlux Servlet 隔离/Nacos 变更纪律/MQ 纪律/端口唯一属微服务部署场景，v2 单模块暂不适用；SPR-04（@ConfigurationProperties Nacos 热更新不可靠→安全开关改动必须重启）登记候选 C5；SPR-09（MQ 幂等/死信/事务外发送）已被 SPEC-TRANSACTIONS-02 部分覆盖 |
| API_STANDARDS.md | API-01~10 | 仍参考 | 统一信封/错误码与 SPEC-EXCEPTIONS-AND-LOGGING-01（错误映射契约）同构；URL 去 ID 为 v1 安全加固特有改造；API-05 新增端点四件套（路由+权限种子+@OperationLog+按钮级校验）为 v1 微服务架构特有流程；SPEC-ROUTING-MATRIX 的 api 域由 solution_architect 挂载、细则暂缺，本份作未来起草参考 |
| ARCHITECTURE.md | ARC-01~10 | 不迁移 | 模块登记/跨服务零 Maven 依赖/消息契约/外部引擎边界/架构债管理/服务下线义务与 ADV-28-SC-001（AIG 15 条，覆盖分布式一致性/防腐层/迁移演进/暴露面治理）范围交叠；ARC-05 六条分层红线与 SPEC-JAVA-CODING-02 语义覆盖但粒度不同，补充应归 ADV-28 AIG 后续修订，不在此重复立条 |
| DEVICE_INTEGRATION.md | DEV-01~08 | 不迁移 | 全部绑定 v1 具体第三方（EasyVQD 引擎/terminal-gateway 三端点/IP 钉位/告警回推/任务同步状态机），v2 无终端与设备域；剥离设备名后无通用增量 |

小计：吸收 0 / 仍参考 3（JAVA、SPRING、API）/ 不迁移 2（ARCHITECTURE 与 ADV-28 交叠、DEVICE_INTEGRATION 环境绑定）/ 弱增量候选 2（C4 Jackson3 陷阱、C5 配置热更新纪律）。

## 5. 07-quality-security（其余 6 份；PERFORMANCE_TEST 归 ADV-30 处理）

| 文档 | 条款 | 判定 | 理由（v2 对照） |
| --- | --- | --- | --- |
| CODE_QUALITY.md | CQ-01~06 | 不迁移 | docs/quality/TOOLCHAIN.md 已完整记录 v2 工具链（Snyk/Trivy/ESLint/Stylelint/JaCoCo/Sonar/CycloneDX/JMeter），quality.yml 已落地 CI；「存量入基线、增量必合规、禁越权豁免」原则被 SPEC-QUALITY-GATES-01/02 语义覆盖；v1 run-all.sh + 基线文件体系为 v1 仓库工程资产，v2 走不同工具路线 |
| QA_ARCHITECTURE_STANDARDS.md | QAA-01~04 | 不迁移 | 四层自动化分工/测试数据工程/精准回归/缺陷逃逸分析被 testing 域 10 份细则（test-strategy/test-cases/unit-tests/api-tests/ui-automation/regression-testing）覆盖；API 造数优先/禁 DB 直插/独立租户标识/脱敏、变更驱动精准回归、缺陷逃逸补自动化与月度统计被 SPEC-REGRESSION-TESTING-01/02 与 SPEC-TEST-STRATEGY-01/02 语义覆盖 |
| QUALITY_DETECTION.md | QD-01~10 | 不迁移 | 六维检测框架/规则映射库（56 条）/检测方式三态/统一流程/AI 裁决纪律/报告结构为 v1 质量平台建设产物，v2 走 Snyk/Trivy/Stylelint 路线，无六维框架承接方；QD-02「规则→权威条款→检测方式」映射模式是方法论，可参考不需独立提案 |
| SECURITY_STANDARDS.md | SEC-01~02 | 不迁移 | 索引页指向 v1 docs/security/ 两份规范（COD-*/PRJ-*）；v2 security 域 7 份细则（authorization/code-security/data-security/dependency-security/project-security/secure-development/security-testing）已完整覆盖，ADV-31 已处理威胁建模补充；索引本身无增量 |
| TEST_STANDARDS.md | TST-01~08 | 不迁移 | v2 testing 域已完整覆盖单测基线/集成测试/提交命令/前端测试/E2E 工具/测试数据纪律/诚实报告；TST-05 GUI 自动化已知坑表（验证码 Redis 读值/Playwright dom 点击/弹窗遮挡/radio fill/确认框/图表类型）绑定 v1 具体场景，v2 无对应业务场景 |
| TOOLCHAIN.md | TC-01~04 | 不迁移 | 绑定 v1 开发机本地工具目录与 v1 质量平台栈（GitNexus+vue-review/已知坑/变更纪律）；v2 docs/quality/TOOLCHAIN.md 为独立事实源，工具路线不同 |

小计：吸收 0 / 仍参考 0 / 不迁移 6。

## 6. 09-ai-development（4 份）

| 文档 | 条款 | 判定 | 理由（v2 对照） |
| --- | --- | --- | --- |
| AGENT_ROLES.md | AGR-01~08 | 不迁移 | 用户/AI/记忆分工对应 CONTRACT §0/§9；禁止动作对应 CONTRACT §10 继承禁令；关键歧义先问对应 CONTRACT §1；分层定位/工具纪律/六维审查由 13 个 Agent TOML + agents/registry.json（每角色绑定 standards 列表）+ quality-check workflow 结构性覆盖；GitNexus 工具绑定 v2 无对应工具不迁移；上轮「AGENT_ROLES 红线已被 v2 CONTRACT 加 Hook 机制覆盖」判定成立 |
| AI_DEVELOPMENT_WORKFLOW.md | ADW 九阶段 + 23 清单 | 不迁移（弱增量候选 C6） | 十条建设原则/交付标准链/九阶段/Git 冲突处理/23 项清单/任务状态被 CONTRACT §0~§10 + docs/workflows/*.json（12 类）+ SPEC-AGENT-DISPATCH + SPEC-TASK-MANAGEMENT + SPEC-WORKFLOW-MANAGEMENT + SPEC-DELIVERY-ACCEPTANCE 覆盖；Git 冲突语义级合并四步（先取远端→语义合并→全量重测→重新提交）登记候选 C6，多人协作场景出现时再吸收，当前暂缓 |
| CODE_REVIEW.md | CRV-01~06 | 不迁移 | SPEC-CODE-REVIEW-01~08 已覆盖审查者分离/检查维度/P0-P1 阻断/测试核对/只读评审/脱敏/范围声明；CRV-03 必查 8 项与 SPEC-CODE-REVIEW-02 高度同构 |
| DELIVERY_REPORT.md | DLR-01~05 | 不迁移 | SPEC-DELIVERY-ACCEPTANCE-01/02（逐 AC 映射 + modified/new 分离）+ agents/tasks/*.json 任务包交付覆盖核心语义；DLR-01 的 9 节固定报告结构为 v1 格式，v2 用任务包 JSON + artifacts 目录，格式不同 |

小计：吸收 0 / 仍参考 0 / 不迁移 4 / 候选 1（C6，暂缓）。

## 7. 10-knowledge-base（3 份）

| 文档 | 条款 | 判定 | 理由（v2 对照） |
| --- | --- | --- | --- |
| KNOWN_ISSUES.md | 34 条已知问题索引 | 不迁移 | 一行一坑（现象→根因→指引）索引全部绑定 v1 具体环境（Nacos/Gateway/SM4/MQ/Doris/EasyVQD/26/29 机器），v2 无对应环境；「故障→根因→固化」模式已被 SC-004（OB-07）吸收 |
| TECHNICAL_DEBT.md | 技术债台账 | 不迁移 | A14 活跃债 + 已偿还清单 + 前端专项 + 安全遗留绑定 v1 具体债务编号与实施细节，v2 无对应债务体系 |
| TROUBLESHOOTING.md | 19 条 TSB 排障口诀 | 不迁移 | 按症状索引（502/503/firewalld/粘性 IP/403/identity signature/CDC/Doris 连接池/easyvqd CPU/模板不可编辑/SPA 旧 chunk/SM4 pad/RoleMutexPolicy/fail-open/CORS null origin/TOTP NTP）绑定 v1 运行环境，v2 无对应场景；「故障→根因→固化」模式已被 SC-004 吸收 |

小计：吸收 0 / 仍参考 0 / 不迁移 3。

## 8. 11-quality-platform（12 份）

| 文档 | 条款 | 判定 | 理由（v2 对照） |
| --- | --- | --- | --- |
| 01-environment-assessment.md | 时点环境实测报告 | 不迁移 | 2026-11-17 时点报告，机器配置/Docker 环境/依赖版本/网络连通/GitLab 盘点全部绑定 v1 开发机与 v1 GitLab；v2 有独立事实源 docs/quality/TOOLCHAIN.md |
| 02-product-selection.md | Kodus/Sonar/ArchUnit 选型验证 | 不迁移 | 2026-11-17 时点选型报告；v2 工具路线不同（Snyk/Trivy/Stylelint），不采用 Kodus 自托管 AI 审查平台 |
| 03-system-architecture.md | Kodus 7 容器部署架构 | 不迁移 | v1 特有部署架构（端口 13000/13331/13333/pgvector/mongo/rabbitmq/DeepSeek 网关），v2 不建 |
| 04-installation-guide.md | 一键安装与验证清单 | 不迁移 | install.sh 一键安装/首次实测四坑/已知坑 12 条/卸载备份绑定 v1 本机 quality-platform/ 资产 |
| 05-agent-design.md | 审查角色与流程编排 | 不迁移 | Kody Rules/Sonar/GW-SEC 载体映射/主审编排/AI 模型策略/testgen 双引擎/vue-review 为 v1 质量平台架构 |
| 06-enterprise-rules.md | 不建第二套规则体系结论 | 不迁移 | 核心结论已被 v2 docs/standards/catalog.json + AGENTS.md 技术栈基线体系实现；执行载体（GW-SEC/Semgrep/ast-grep/Sonar/ArchUnit/Kody Rules）为 v1 特有 |
| 07-gitlab-integration.md | GitLab 集成与 Kody 转译 | 不迁移 | v1 特有 GitLab 环境（13.11.7/Runner 注册/webhook 受阻/CLI-in-CI/Kody 10 条转译），v2 用 GitHub Actions |
| 08-quality-gate.md | 门禁矩阵映射 | 不迁移 | 指令→平台执行点映射/四类结论分离/P0-P3 分级核心语义被 SPEC-QUALITY-GATES-01/02 + docs/quality/TOOLCHAIN.md 门禁分工覆盖 |
| 09-operation-manual.md | full-check 运维手册 | 不迁移 | 六段流程/组件入口速查/日常巡检/升级口径绑定 v1 本机质量平台 |
| 10-acceptance-report.md | 阶段验收报告 | 不迁移 | 时点性报告（12 项已验收 + 6 项待验收 + 遗留登记），v2 不迁移 |
| 11-toolchain-reference.md | 三时点调用顺序与速查 | 不迁移 | 调用顺序/六段详解/pre-commit/CI job/Kody Rules 10 条/证据位置绑定 v1 工具链全貌 |
| 12-vue-logic-review.md | L01~L10 十维逻辑审查 | 仍参考（登记 C7） | L01~L10 十维（条件遗漏/分支错误/状态异常/数据异常/一致性/异步竞态/交互异常/权限漏洞/流程缺陷/异常处理）是通用方法论，可作 code_reviewer 未来 Vue 页面评审维度清单；v2 当前无 Vue 页面，不立提案，保留仍参考状态 |

小计：吸收 0 / 仍参考 1（12-vue-logic-review）/ 不迁移 11。

## 9. 候选清单（真实增量汇总）

| 编号 | 来源 | 增量内容 | 建议归属 | 承接方式 |
| --- | --- | --- | --- | --- |
| C1 | 01-product/BUSINESS_RULES | 口径级规则登记模式（按域组织 + 强制口径标注 + 与实现分离的第三层规则） | product_manager / product 域 | 并入后续提案（product 域细则扩展：新增 business-rules.md 或 STANDARD.md 补组织性条款） |
| C2 | 04-frontend/RESPONSIVE_LAYOUT | 断点边界唯一集合（五锚点断点集）+ 闭区间法上边界-1 + 弹性优先断点兜后（工程化粒度） | ui_ux_designer / responsive 域 | 并入后续提案（responsive 工程化细则） |
| C3 | 04-frontend/ERROR_HANDLING | console 三级纪律（log 禁/warn 带上下文/error 带错误对象禁打印 Token） | vue_developer / frontend 域 | 复核时顺手吸收（Vue 应用建立时） |
| C4 | 05-backend/JAVA_STANDARDS | Jackson3 Long→String Boot4 陷阱（HTTP 序列化配置失效） | java_developer / backend 域 | 复核时顺手吸收（spring-boot-development 增补） |
| C5 | 05-backend/SPRING_BOOT_STANDARDS | @ConfigurationProperties Nacos 热更新不可靠→安全开关改动必须重启 | java_developer / backend 域 | 复核时顺手吸收 |
| C6 | 09-ai-development/AI_DEVELOPMENT_WORKFLOW | Git 冲突语义级合并四步流程（先取远端→语义合并→全量重测→重新提交） | main_orchestrator / orchestration 域 | 暂缓（多人协作场景触发，当前单人无场景） |
| C7 | 11-quality-platform/12-vue-logic-review | L01~L10 十维逻辑审查框架（通用方法论） | code_reviewer / testing 域 | 仍参考（Vue 页面建立后作评审维度清单） |

## 10. 汇总

| 分区 | 份数 | 吸收 | 仍参考 | 不迁移 | 候选 |
| --- | --- | --- | --- | --- | --- |
| 00-governance | 5 | 0 | 0 | 5 | 无 |
| 01-product | 3 | 1（模式级） | 0 | 2 | C1 |
| 04-frontend | 11 | 1（经 C2 提案承接） | 7 | 3 | C2、C3 |
| 05-backend | 5 | 0 | 3 | 2 | C4、C5 |
| 07-quality-security（其余） | 6 | 0 | 0 | 6 | 无 |
| 09-ai-development | 4 | 0 | 0 | 4 | C6 |
| 10-knowledge-base | 3 | 0 | 0 | 3 | 无 |
| 11-quality-platform | 12 | 0 | 1 | 11 | C7 |
| 合计 | 49 | 2 | 11 | 36 | C1~C7 |

增量结论：本轮 8 分区无「直接落 v2 APPROVED 规范」的条款级增量；真实增量收敛为 7 条候选（2 条提案承接、3 条顺手吸收、1 条暂缓、1 条仍参考），其余全部为环境绑定、已被 v2 现有规范覆盖或与 v2 规划冲突。v1 只读参考价值保留在：BUILD_COMPATIBILITY/ROUTING/VUE_STANDARDS/COMPONENT_STANDARDS/FORM_VALIDATION（v2 前端应用建立时）、API_STANDARDS（api 域细则起草时）、12-vue-logic-review（Vue 评审维度）。

## 11. 自测记录

 - 命令：py -3 .agents/tools/verify_agents.py（仓库根目录执行，2026-11-21）
 - 结果：退出码 0，status PASS，checks 1607，failed 0，报告 .artifacts/agent-system/design-validation.json。
 - 归属说明：本单新增 2 个文件（context.md、disposition.md）均为纯判定文档，无 Agent 配置/registry/批准摘要引用，不引入任何失败项；全部 1607 项检查通过，无需划分他人文件失败归属。

## 12. 未决点

1. 候选 C1/C2 的最终立项与归属由主控汇总转记 product_manager / ui_ux_designer 写域后决定；
2. C3~C5 依赖 v2 前端应用建立或 spring-boot-development 增补场景，本轮不落条款；
3. C6 暂缓至多人协作场景出现；
4. C7 保留仍参考状态，Vue 页面建立后转 code_reviewer 评审维度清单。

