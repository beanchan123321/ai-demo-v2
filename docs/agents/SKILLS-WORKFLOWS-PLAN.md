# Skills 与 Workflow 建设规划

状态APPROVED；规划已获批准并实施：保留5个既有Skill，补齐4个共享Skill；12类Workflow和12份配置均已连接到执行手册。本轮仅做设计生效与文件检查，运行能力按未来任务验证。

## 现有Skills的复用与改造

| Skill | 实际路径 | 复用与拟修改 | 验证 |
| --- | --- | --- | --- |
| agent-task-packet | .agents/skills/agent-task-packet/SKILL.md | 统一12角色/共享上下文/依赖/写域，补未知字段和错误类型拒绝；命令ID不放任意shell | 正负JSON、失效规范、自验、同目录冲突与越界用例 |
| java-spring-change | .agents/skills/java-spring-change/SKILL.md | 保留POM事实源/JDK25/原生MyBatis/单模块；按任务验证，允许跨域API/数据库提案 | 真实最小后端任务编译/单测/回归，不引入无关层次 |
| vue-feature-change | .agents/skills/vue-feature-change/SKILL.md | 先验应用/脚本与官方Figma，缺工程明确阻塞；不编build/typecheck通过 | 有应用后测状态/竞态/焦点/窄屏，空lint不验收UI |
| quality-gate-run | .agents/skills/quality-gate-run/SKILL.md | 记录发现数/hash/目标、Sonar最终Gate、N/A和BLOCKED；遵守D-01/D-02 | 命令成功但缺输出/零发现/输入变化/子集执行不总PASS |
| security-scan-triage | .agents/skills/security-scan-triage/SKILL.md | 保留扫描分工，补AI/RAG/工具信任边界和脱敏；规则/许可先核 | 合成发现/工具错误/误报/未安装分开，修复载荷复验 |

外部技能按实际任务选择：Figma官方设计/设计到代码/Code Connect，code-review，playwright；Notion knowledge-capture 已随 2026-11-22 ONES 迁移停用；不复制到项目另造同名能力。使用前读取对应SKILL.md，插件工具以当前schema为准。

## 拟新增的共享Skill（均未创建）

| 拟路径 | 触发和输入 | 必须实际做的步骤 | 输出及失败验证 |
| --- | --- | --- | --- |
| .agents/skills/project-context-check/SKILL.md | 所有单元接包，task/范围/事实源 | git/rg读项目；记录未提交改动、标准/工具/目标/hash；对照上游摘要 | context/preflight；失效hash/目标或缺POM/脚本必须准确拒绝/阻塞 |
| .agents/skills/standards-change-proposal/SKILL.md | 任意角色发现任意领域规范缺口 | 查catalog去重；在本角色写域生成9项正文/旧新条文/正反例/影响；主控登记并统一审核 | proposal+待审正文；未批准不能覆盖APPROVED；跨域不越权写 |
| .agents/skills/independent-acceptance/SKILL.md | 需独立验收，AC与真实输出 | 核非作者、文件/hash/目标/发现数；适用行为复验；按AC决定 | 验收矩阵、失败/未覆盖；自己实现、旧报告、空测试不能签独立通过 |
| .agents/skills/documentation-sync/SKILL.md | 事实变化或规范批准后同步 | 对照实际diff/原始结果；核本地链接/参数；授权后最小更新既有ONES Wiki | 本地文档/同步结果/待同步；外部失败不伪造成功 |

每个Skill使用name/description frontmatter，正文明确输入、前置、固定命令/工具参数、解析、失败、权限、交付和版本。先本地审阅，再检查目录/引用/工具真实存在；结构可解析只是一层，必须有行为正反例。新Skill不包含自动Git、生产操作或全局安装。

## 12个单元的组合

- Main Orchestrator：现有 agent-task-packet、quality-gate-run；共享project-context-check和standards-change-proposal；按任务调用独立验收/文档同步。
- Requirements：现有 agent-task-packet；共享project-context-check和standards-change-proposal；按任务调用独立验收/文档同步。
- Architecture：现有 agent-task-packet；共享project-context-check和standards-change-proposal；按任务调用独立验收/文档同步。
- Design：现有 agent-task-packet、figma:figma-use、figma:figma-generate-design；共享project-context-check和standards-change-proposal；按任务调用独立验收/文档同步。
- Backend：现有 java-spring-change、agent-task-packet、quality-gate-run；共享project-context-check和standards-change-proposal；按任务调用独立验收/文档同步。
- Frontend：现有 vue-feature-change、agent-task-packet、figma:figma-design-to-code；共享project-context-check和standards-change-proposal；按任务调用独立验收/文档同步。
- Code Quality：现有 quality-gate-run、code-review、agent-task-packet；共享project-context-check和standards-change-proposal；按任务调用独立验收/文档同步。
- AI Test：现有 agent-task-packet、quality-gate-run、playwright；共享project-context-check和standards-change-proposal；按任务调用独立验收/文档同步。
- Security：现有 security-scan-triage、agent-task-packet；共享project-context-check和standards-change-proposal；按任务调用独立验收/文档同步。
- DevOps：现有 quality-gate-run、agent-task-packet；共享project-context-check和standards-change-proposal；按任务调用独立验收/文档同步。
- Documentation：现有 agent-task-packet（notion:notion-knowledge-capture 已随 ONES 迁移停用）；共享project-context-check和standards-change-proposal；使用documentation-sync。
- Acceptance：现有 agent-task-packet、quality-gate-run、playwright、figma:figma-design-to-code；共享project-context-check和standards-change-proposal；使用independent-acceptance。

## 12类Workflow的详细目标

下列每项给触发、输入、步骤、参与者、工具、依赖、文件、验收和失败。它们是现有docs/workflows/<id>.md/.json的拟整合规范，不代表当前机器文件已同步。

### feature-development

| 项目 | 方案 |
| --- | --- |
| 触发 | 新增业务能力或完整功能变更 |
| 输入 | 业务目标、已确认REQ/AC、现有实现、合同、相关Figma节点和授权范围 |
| 参与单元 | Main按需选择Requirements、Architecture、Design、Backend、Frontend、AI Test、Code Quality、Security、DevOps、Documentation、Acceptance；无影响角色不启动 |
| 工具 | repository、agent-system、maven；有UI才figma/npm/ESLint/Stylelint/Playwright；API用Newman；扫描/部署按前置选择既有工具 |
| 依赖 | REQ→合同/设计→实现→行为/质量检查→独立验收→文档；同目录串行 |
| 输出文件 | docs/requirements/<task>/、docs/architecture/<task>/、docs/design/<task>/、授权源码/测试、docs/agents/acceptance/<task>.md |
| 验收条件 | 所有必需AC有对应实际行为和有效证据；正式变更获真实批准，无隐藏失败/阻塞 |
| 失败处理 | 需求未决阻塞依赖；实现失败交owner复验；无Vue/DB等前提不假称功能完成 |

1. Main读项目和正式规范，生成最小任务图/共享上下文/写域锁。
2. Requirements定义状态、权限和AC，Architecture/Design按影响提供合同和节点；关键变更先审。
3. 后端和前端只在依赖已满足且目录无冲突时实现最小代码与对应测试。
4. AI Test运行适用正反例/回归；Code Quality、安全和本地部署按风险检查。
5. Acceptance核真实文件与原始报告，Documentation同步有证据的最终变化，Main整合未完成。

### bug-fixing

| 项目 | 方案 |
| --- | --- |
| 触发 | 已复现缺陷或确定可验证的失败 |
| 输入 | 触发输入、实际/期望、环境、相关日志、影响范围 |
| 参与单元 | Main、对应实现拥有者、AI Test、Code Quality、Acceptance；按影响引入其他单元 |
| 工具 | repository、agent-system、受影响构建/测试工具；健康缺陷用Playwright/Newman |
| 依赖 | 可复现→根因→修复→回归→独立复核 |
| 输出文件 | 授权实现/测试文件、docs/testing/<task>/regression.md、原始失败/复验、验收报告 |
| 验收条件 | 原失败明确被修复，负例仍拒绝，影响范围验证完整 |
| 失败处理 | 不能复现记NEEDS_REVIEW附尝试；不要把环境失败改成业务成功 |

1. 读取调用链和已有差异，保留原始复现，不先改断言。
2. 定位实现/测试/工具/环境根因，写最小修复任务和回归AC。
3. 唯一拥有者做最小修复及必要回归测试；不得掩盖失败。
4. 同目标重放原场景和邻接反例，保存前后证据。
5. 独立者读取diff与报告复验，Main决定关闭/未完成。

### requirement-analysis

| 项目 | 方案 |
| --- | --- |
| 触发 | 目标含糊、业务流程/权限/状态待定义 |
| 输入 | 用户目标、现有功能、角色资源、约束和关键未知 |
| 参与单元 | Requirements主写，Main协调；Architecture/Design/AI Test审可实现/可测 |
| 工具 | repository、ones、agent-system，复用任务包Skill |
| 依赖 | 事实→范围→状态/权限→故事/AC→可测审阅 |
| 输出文件 | docs/requirements/<task>/{requirements,process,stories,acceptance}.md |
| 验收条件 | 每条REQ有可测AC和归属，关键未知显式，未编造业务决策 |
| 失败处理 | 未知成功定义/角色归属阻塞相关故事；继续明确部分 |

1. 检查真实项目已有能力和相关历史，不重写现有功能。
2. 拆目标、范围、角色动作对象/租户、字段和状态转换。
3. 覆盖异常、重复、并发、超时、取消、补偿及NFR。
4. 写独立故事和输入/操作/可判定预期AC，列业务待决。
5. 向方案/设计/测试交接并核收到同版本，重大业务决定交Bean。

### architecture-design

| 项目 | 方案 |
| --- | --- |
| 触发 | 跨模块边界、数据/API/性能方案或技术决策需求 |
| 输入 | REQ/AC、真实POM/配置/依赖、现有调用链和质量决策 |
| 参与单元 | Architecture主写，Backend/Frontend/AI Test/Security/DevOps按影响审，Main协调 |
| 工具 | repository、maven、agent-system；数据/运行验证仅在实际前提就绪 |
| 依赖 | REQ→当前架构→候选/ADR→合同/数据/预算→审批→实现任务 |
| 输出文件 | docs/architecture/<task>/{CURRENT,ADR,API,DATA,PERFORMANCE}.md |
| 验收条件 | 边界/契约/预算可验证，与根POM和正式决策一致；待选方案和已批准分开 |
| 失败处理 | 无真实数据/目标不编性能数字；重大选型待批准而非直接实施 |

1. 画当前模块/依赖/数据流，指出架构测试和运行依赖真实状态。
2. 复用既有技术栈提出可比较方案和ADR，不为文档引入框架。
3. 定义API错误/幂等、数据库约束/迁移、事务和性能预算。
4. 列兼容、可靠性、安全、监控与回退影响。
5. 由相关实现者/测试审可执行性，架构/技术栈改变经Bean确认后交包。

### ui-design

| 项目 | 方案 |
| --- | --- |
| 触发 | 新增/修改信息架构、界面、组件或交互 |
| 输入 | REQ/AC、官方Figma文件/实际节点、既有库、目标设备/内容 |
| 参与单元 | Design主写Figma及设计说明，Frontend/AI Test/Acceptance审可落地/可测，Main协调 |
| 工具 | figma MCP与其官方Skills、repository；已有实现才Playwright对照 |
| 依赖 | REQ→库/节点→布局/状态→交互/响应式→回读/交接 |
| 输出文件 | 官方Figma实际节点；docs/design/<task>/{information-architecture,states,handoff}.md |
| 验收条件 | 源可编辑、节点可查、状态完整、映射清楚；Figma权限未验证不记设计已完成 |
| 失败处理 | 权限/额度/源不可用BLOCKED，保留本地规格，不新建替代官方文件 |

1. 加载适用Figma技能，create_session，先search_design_system/get_libraries核复用。
2. 从信息架构到核心流程，构建可编辑组件/令牌与状态。
3. 定义空/加载/失败/权限/焦点/键盘/触控及恢复。
4. 按内容确定断点，核窄中宽/长文本/缩放/边界布局。
5. 回读实际节点截图，交代码映射/状态/资产；不可实现时走跨域提案。

### code-review

| 项目 | 方案 |
| --- | --- |
| 触发 | 有需要审查的改动集、缺陷修复或质量问题 |
| 输入 | 完整diff、上下文/调用链、REQ/AC、适用规范和原始报告 |
| 参与单元 | Code Quality源码只读；实现owner修复；Main/Acceptance整合独立复核 |
| 工具 | repository、ESLint、Stylelint、maven、agent-system、已有Sonar能力 |
| 依赖 | diff/规范→检查→发现→owner修复→独立复查 |
| 输出文件 | docs/reviews/<task>/{review.md,findings.json,recheck.md} |
| 验收条件 | 每条发现有复现依据；必需门禁无未披露失败；源码未被评审者越权修改 |
| 失败处理 | 受保护Hook错误交用户手工处理；无Sonar不可称通过Sonar |

1. 确认作者/评审者不同，读取完整diff与受影响上下文。
2. 运行实际可用lint/Maven等，记录范围和发现数。
3. 定位可触发问题与影响/文件/行，P0-P3分级、区分基线与新增。
4. Sonar可用时等待后台与最终Gate，不只看上传成功；误报提案统一审核。
5. 向owner发精确修复包，读取新diff并同条件复查，未解项保留。

### test-generation

| 项目 | 方案 |
| --- | --- |
| 触发 | 需求/缺陷缺少有效测试或覆盖证据 |
| 输入 | REQ/AC、实际接口/页面/代码、数据和可用执行器 |
| 参与单元 | AI Test主测试资产；Backend写所属单测；Requirements审AC，Acceptance独立复核 |
| 工具 | maven、Playwright、Newman、agent-system；性能另用已有JMeter |
| 依赖 | 可测AC→执行器/数据→测试资产→实际执行→复核 |
| 输出文件 | quality/<task>实际测试文件、src/test/java授权文件、docs/testing/<task>/{strategy,cases,regression}.md |
| 验收条件 | 断言可抓目标缺陷且有效发现/执行；没有测试发现或只--list不算通过 |
| 失败处理 | 测试数据/实现缺失BLOCKED；合成mock只证明其测试层级，不报告集成通过 |

1. 把REQ→AC→测试层级→数据→断言映射，识别高风险路径。
2. 检查当前Surefire/浏览器/API执行器，缺Failsafe不得假称IT已跑。
3. 生成必要正负/边界/权限/并发/失败恢复用例，避免镜像实现。
4. 实际运行并校验发现数、失败语义和报告目标。
5. 提交用例、首次失败/修复复验、未覆盖与下游回归包。

### quality-check

| 项目 | 方案 |
| --- | --- |
| 触发 | 阶段交付、修复后复验、质量汇总 |
| 输入 | 任务包、实际变更、正式门禁与工具前提 |
| 参与单元 | Main按影响选择Code Quality、AI Test、Security、DevOps，Acceptance核汇总 |
| 工具 | 现有quality-gate-run及按需工具；Sonar最终Gate待补 |
| 依赖 | 范围/正式门禁→工具/环境→实际结果→修复→独立核验 |
| 输出文件 | .artifacts/agent-system/<task>/<run>/、docs/agents/<task>/quality.md与未完成清单 |
| 验收条件 | 必需项全部有有效结果，无FAIL/BLOCKED被总PASS掩盖 |
| 失败处理 | 空lint/跳过扫描/旧hash均不证明完成；当前Hook lint失败仍保留FAIL |

1. 先核D-01/D-02/1%覆盖门槛及当前工具，不重复增门禁。
2. 运行适用构建/单测/lint/行为/安全/镜像等，保留每项原始结果。
3. 核发现数、skip、SBOM/覆盖率及报告输入hash，定位基线失败。
4. 失败交唯一owner修复再复验，不能通过工具fallback降标准。
5. 独立者逐AC核证据，Main分run_status/task_status交付。

### security-audit

| 项目 | 方案 |
| --- | --- |
| 触发 | 新攻击面/认证权限/依赖/上传/AI工具或安全风险 |
| 输入 | 授权目标/账户/负载范围、数据流、代码/依赖/镜像和安全要求 |
| 参与单元 | Security主审；Backend/Frontend/DevOps各自修复；AI Test/Acceptance复验 |
| 工具 | repository、Gitleaks、Semgrep、Snyk、Trivy、maven、agent-system；本地缺工具需先补前提 |
| 依赖 | 授权/威胁面→工具/数据→检查→分诊→修复→复测 |
| 输出文件 | docs/security/<task>/{threat-model,findings,retest}.md及脱敏原始报告 |
| 验收条件 | 必需高危发现已闭环或真实批准例外，扫描覆盖/目标/库时间明确 |
| 失败处理 | 工具缺失和认证失败不写0漏洞；动态安全测试无授权不执行 |

1. 核目标与数据使用授权，画信任边界及AI/RAG/工具权限。
2. 按攻击面选认证/动作/对象/租户、注入/上传/SSRF/外传等适用用例。
3. 工具安装/规则/许可就绪后执行Gitleaks/Semgrep、PR依赖Snyk、镜像Trivy，职责分开。
4. 去重/判误报/P0-P3定级，报告脱敏重现与覆盖缺口。
5. owner修复后复测原载荷和变体，统一审例外/规范修订。

### responsive-check

| 项目 | 方案 |
| --- | --- |
| 触发 | 页面/布局/交互变化、多端或兼容性验收 |
| 输入 | 真实可运行页面、Figma节点、状态数据、浏览器/视口/阈值矩阵 |
| 参与单元 | Design定义依据，Frontend实现，AI Test自动化，Acceptance独立验收 |
| 工具 | Figma MCP、Playwright；Stylelint仅辅助，不替代页面验收 |
| 依赖 | 真实页面+设计+矩阵→执行→差异→修复→独立复验 |
| 输出文件 | docs/agents/acceptance/<task>.md、截图/trace、视口×状态结果矩阵 |
| 验收条件 | 核心路径可达、无非预期溢出/遮挡/状态丢失；偏差按已确认阈值判定 |
| 失败处理 | 当前无Vue页面时作为能力建设BLOCKED；健康HTTP通过不可代替响应式 |

1. 读取设计节点和真实布局断点，批准待审默认视口/缩放/触控矩阵。
2. 在窄中宽和断点±1px执行加载/空/失败/长文本及核心任务。
3. 检查body溢出、表格容器滚动、弹层/虚拟键盘、焦点和触控。
4. 按浏览器/设备记录截图与动作证据，视觉差异对应节点和阈值。
5. 缺陷交owner修复后重测，未具备的浏览器/真机明确列未覆盖。

### deployment-verification

| 项目 | 方案 |
| --- | --- |
| 触发 | 构建/运行/配置/监控或本地部署验收 |
| 输入 | 真实jar/镜像、目标环境与端口、配置、预算和回退方案 |
| 参与单元 | DevOps主运行；Security查镜像；AI Test/Acceptance核行为，Main协调 |
| 工具 | maven、JAVA_HOME/java、Docker、promtool、Playwright/Newman；不用K8s新演进 |
| 依赖 | 构建/配置→工具/端口→启动→健康/指标→故障/停止→独立验收 |
| 输出文件 | docs/deployment/<task>/{preflight,runbook,rollback}.md及本地运行报告 |
| 验收条件 | 构建/启动/ready/实际接口/停止有证据，回退边界清楚；生产发布仍不在任务范围 |
| 失败处理 | daemon/配置/监控缺失BLOCKED；不删卷/旧镜像/他人进程来清环境 |

1. 核JDK/CLI/daemon/端口/资源/配置/目标，禁止读出真凭据。
2. 按根POM构建并记录jar/镜像digest；Dockerfile差距先提出方案。
3. 只在授权本地/测试启动任务拥有的进程，等待ready/health而非仅进程存在。
4. 检查真实指标、日志、抓取/告警与必要故障恢复；缺promtool/Compose列前提。
5. 保存启动/停止及回退证据，关闭仅本任务资源，交独立复核。

### documentation-sync

| 项目 | 方案 |
| --- | --- |
| 触发 | 实现/规范/架构/部署变化需文档同步 |
| 输入 | 最终真实diff/验证、批准来源、现有文档和官方ONES Wiki页面 |
| 参与单元 | Documentation主写；领域拥有者审事实，Main协调官方入口 |
| 工具 | repository、agent-system、ONES MCP |
| 依赖 | 最终事实/批准→本地文档→一致性检查→授权同步→核结果 |
| 输出文件 | README/docs/guides/docs/changelog/docs/notes和既有ONES Wiki授权页面 |
| 验收条件 | 文档与当前事实一致、链接有效、未假称同步/批准/能力通过 |
| 失败处理 | 外部权限/冲突保留本地待同步；不整页覆盖未知子内容 |

1. 对照源码/脚本/配置/规范清单和原始证据，定位漂移。
2. 最小更新本地文档，说明实际能力、未完成和版本。
3. 核文档链接/命令/目录，保留历史和正式批准来源。
4. 授权同步时先读取官方ONES Wiki原文及语法规范，最小定点更新，不建第二项目。
5. 记录warnings/异步结果/真实URL和待同步清单，领域复核后交主控。

## 整合顺序和完成条件

用户检查规划后，先修任务包/运行器安全与证据缺陷，再将registry、TOML、runbook、Skill与Workflow统一引用12角色/17领域/59规范。逐个角色迁移，不一次删除重建；先2个角色试点再按依赖铺开。每次核解析、引用、写域和实际输出，最后按E2E-VALIDATION-PLAN执行，旧80/104项PASS不复用为新版本全验收。


本批批准来源与内容范围：[ADV-12批准记录](approvals/ADV-12-approved.json)。本轮只验证设计文件；文中未来运行验证的NOT_RUN状态保持真实。

