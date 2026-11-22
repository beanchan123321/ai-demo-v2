# 具体领域演练与负例设计

状态 APPROVED，全部 NOT_RUN。基于真实工程健康探测和元信息；info/UI为候选范围，需Bean确认后实现，不代表已批准需求。占位端口/文件/视口派发前固定。此样例不覆盖知识库、SQL/事务、租户与生产能力。

## Main Orchestrator · main_orchestrator

| 项目 | 具体方案 |
| --- | --- |
| 任务 | 组织健康可靠性任务并拒收过期证据 |
| 输入/数据 | 本次jar/hash、loopback端口、health200/UP；合成旧hash报告和必需lint=FAIL |
| C04实际操作 | 建立需求→架构→测试/运行→独立验收依赖、具体包和ownership，读取原始结果后写交付 |
| 预期 | 旧hash退回NEEDS_REVIEW；必需lint失败不得总ACCEPTED；满足的健康AC单列 |
| C06验证 | 逐包核依赖/输出/hash与逐AC结论，用错误摘要和遗漏失败负例检验总判 |
| 前置 | 治理基础负例已修、真实新会话加载，另有独立验收者；委派须会话授权 |
| 证据 | 任务图、实际任务包、DELIVERY与原始manifest |
| 覆盖边界 | 不证明所有角色自动调度或UI/安全通过 |
| 状态 | NOT_RUN |

## Requirements · product_manager

| 项目 | 具体方案 |
| --- | --- |
| 任务 | 把现有健康探测写成可测试契约 |
| 输入/数据 | 200/UP application/json；200/UP Actuator vendorJSON；401/404/503；200/DOWN；坏JSON；200/UP text/html |
| C04实际操作 | 在requirements/process/stories/acceptance逐项写输入、探测、期望和范围，区分健康与用户业务成功 |
| 预期 | 两类JSON200/UP成功；其余失败且可诊断，不写页面正常 |
| C06验证 | AI Test把每AC映射正负例；逐样本核成功条件和失败原因，不凭文档数量 |
| 前置 | Bean确认健康能力为样例范围；真实实现/失败分类可读 |
| 证据 | docs/requirements/<task>/四份需求产物与AC映射 |
| 覆盖边界 | 不证明知识检索、租户权限业务需求已确定 |
| 状态 | NOT_RUN |

## Architecture · solution_architect

| 项目 | 具体方案 |
| --- | --- |
| 任务 | 界定健康/元信息和目标边界 |
| 输入/数据 | 根POM单模块、Actuator、PlatformInfo的ai-demo-v2/1.0-SNAPSHOT；无DAO/业务API |
| C04实际操作 | 生成CURRENT/ADR/API/性能风险，定义200/UP、vendorJSON、精确相对path、loopback和redirect约束；info扩展作为候选方案 |
| 预期 | 与根POM一致；不把未配置Failsafe/ArchUnit写成已可运行；不自行拆模块或引入数据库 |
| C06验证 | 对照完整实现/POM/测试并由测试方核API可测；技术变化另批 |
| 前置 | 需求AC确认、当前代码可读；性能预算由具体需求审批 |
| 证据 | docs/architecture/<task>/{CURRENT,ADR,API,PERFORMANCE}.md |
| 覆盖边界 | 不证明SQL/事务/架构测试已经通过 |
| 状态 | NOT_RUN |

## Design · ui_ux_designer

| 项目 | 具体方案 |
| --- | --- |
| 任务 | 候选健康状态页的5状态与响应式交付 |
| 输入/数据 | 加载、UP、DOWN、不可达、重试中；390×844/1440×900候选视口；200/UP与503/DOWN合成响应 |
| C04实际操作 | 在官方Figma读取真实组件/变量后设计状态、键盘焦点和窄屏布局；提供真实节点与Frontend属性映射 |
| 预期 | 失败/健康文本清楚；重试有加载禁用；窄屏可读；复用令牌、可编辑节点和截图可查 |
| C06验证 | 回读节点/变量，核状态、键盘、对比度与两视口；Frontend核可实现性，独立验收对照 |
| 前置 | 此候选UI需求及视口/阈值须确认；Figma访问与节点写权、组件库就绪；本轮未写Figma |
| 证据 | docs/design/<task>/{states,handoff}.md、真实Figma节点和截图 |
| 覆盖边界 | 无Figma前提时BLOCKED；候选视口不成为正式断点 |
| 状态 | NOT_RUN |

## Backend · java_developer

| 项目 | 具体方案 |
| --- | --- |
| 任务 | 候选：把现有PlatformInfo安全暴露为元信息 |
| 输入/数据 | name=ai-demo-v2、version=1.0-SNAPSHOT；合成假口令环境值用于禁止泄露断言 |
| C04实际操作 | 任务获准后复用Actuator扩展方式贡献info，确认端点暴露合同，补真实行为测试及HTTP断言 |
| 预期 | 批准info合同仅输出精确name/version；假口令/环境/堆栈不泄露；health/prometheus不回归；无新文档路由/依赖 |
| C06验证 | Maven verify非零测试；本地真实jar验证info允许/禁止字段和错误值负例；核Surefire/JaCoCo/SBOM |
| 前置 | Bean批准功能/API范围；Architecture合同确定；JDK/Maven可用、target唯一写者 |
| 证据 | 任务明确Java/resources/test文件、target原始报告、HTTP响应和断言 |
| 覆盖边界 | 此样例不涉及DAO/事务，不用于声称这些Backend能力通过 |
| 状态 | NOT_RUN |

## Frontend · vue_developer

| 项目 | 具体方案 |
| --- | --- |
| 任务 | 候选：健康页状态、请求竞态和清理 |
| 输入/数据 | 同Design5状态；请求A延迟UP、后发B立即DOWN；卸载后返回；两候选视口 |
| C04实际操作 | 工程范围批准后实现Vue页面/API适配，补竞态、失败重试、卸载和键盘行为测试，关联Figma |
| 预期 | B完成后A不能覆盖DOWN；卸载无后续UI更新/遗留计时；窄屏/键盘可用，真实应用可运行 |
| C06验证 | 执行已审真实build/typecheck/组件及浏览器测试，非零发现；对照同节点/视口截图，不只lint/--list |
| 前置 | 当前无Vue应用；先确认工程搭建、设计/API、执行器与浏览器安装 |
| 证据 | 实际Vue/TS与测试、build/typecheck输出、状态/竞态报告和截图 |
| 覆盖边界 | mock仅证明状态；真实API集成另验，健康HTTP200不代表UI通过 |
| 状态 | NOT_RUN |

## Code Quality · code_reviewer

| 项目 | 具体方案 |
| --- | --- |
| 任务 | 审健康断言、目标边界与Sonar本次结果 |
| 输入/数据 | status<500接受404原缺陷；absolute// path；越界redirect；Hook4个lint错；本次/旧analysisId |
| C04实际操作 | 源码只读查调用链，报告具体复现/影响/位置并派owner修复；可用时关联ceTaskId→analysisId→本次Gate |
| 预期 | 404/目标逃逸可复现；不改Hook/--fix；旧Gate不能通过本次；超时/认证缺失维持NEEDS_REVIEW |
| C06验证 | 获准产物范围后无自动修复lint/Maven；owner修后同条件复查；Sonar依TOOLS-PLAN关联及期限 |
| 前置 | 评审者非作者；target/cache/角色artifacts唯一写者；Sonar前提缺则BLOCKED |
| 证据 | docs/reviews/<task>/{review.md,findings.json,recheck.md}、本次原始报告 |
| 覆盖边界 | 静态质量不证明行为/安全；上传不等于Gate |
| 状态 | NOT_RUN |

## AI Test · ai_test_engineer

| 项目 | 具体方案 |
| --- | --- |
| 任务 | 健康探测正反例与断言自身验证 |
| 输入/数据 | 200/UP JSON及vendorJSON；401/404/503；200/DOWN；坏JSON；200/UP非JSON媒体 |
| C04实际操作 | 真实smoke子命令对合成本地响应逐例执行；外层核子进程失败原因；另真实jar跑健康/API/指标 |
| 预期 | 两个健康正例exit0且发现≥1；其余非0因断言而非端口/零测试错误；外层全部符合才PASS |
| C06验证 | 先核当前发现与数量，不把最新8定义当历史7已跑；逐case保存输入/退出码/失败原因；Newman和Playwright同baseUrl |
| 前置 | runner路径/redirect/目标传递先修；JDK/Node/浏览器可用，目标受控 |
| 证据 | quality实际测试资产、每case子命令与外层报告、真实jar结果 |
| 覆盖边界 | 不证明UI/SQL/性能 |
| 状态 | NOT_RUN |

## Security · security_engineer

| 项目 | 具体方案 |
| --- | --- |
| 任务 | loopback约束及凭据日志泄露复核 |
| 输入/数据 | absolute与// example.invalid合成地址；本地302指非loopback；假Token SENTINEL_DO_NOT_LEAK |
| C04实际操作 | 用本地合成server核URL/redirect请求前拒绝，审JMeter参数日志；获准工具/规则后扫描明确范围 |
| 预期 | 越界不外联；假Token不出现；Snyk依赖/Trivy镜像沿D-02；缺scanner准确BLOCKED |
| C06验证 | 负例检测真实拒绝和脱敏；scanner核版本/覆盖/错误，不能0漏洞代替工具缺失；修复交owner再验 |
| 前置 | 不访问外站/生产；脚本修正后才用真凭据；扫描器安装/许可/规则/认证未具备 |
| 证据 | docs/security/<task>威胁/发现/复验及拒绝日志；真实扫描若未运行无报告 |
| 覆盖边界 | 不证明租户/RAG/提示注入，需真实业务双租户样例另验 |
| 状态 | NOT_RUN |

## DevOps · devops_engineer

| 项目 | 具体方案 |
| --- | --- |
| 任务 | 本地真实jar启动就绪指标和停止 |
| 输入/数据 | 本次jar摘要、127.0.0.1动态端口、health200/UP和prometheus200、非敏感配置 |
| C04实际操作 | 核JAVA_HOME/java，启动记录PID/端口/argv，有限等待，验证HTTP/指标，停止自己拥有进程 |
| 预期 | loopback实际可访问，制品与报告同hash；失败留日志；退出后进程停止端口释放，不伤其他进程 |
| C06验证 | 核JSON/非空指标及app_stopped证据；错误配置负例有明确错误；Docker分支另验 |
| 前置 | 本地运行授权、可用端口/JDK，禁生产连接；Docker需daemon/加固/扫描前提 |
| 证据 | docs/deployment/<task>preflight、runtime报告/PID/日志/HTTP/停止 |
| 覆盖边界 | jar通过不覆盖Docker/Compose/抓取告警/恢复 |
| 状态 | NOT_RUN |

## Documentation · tech_writer

| 项目 | 具体方案 |
| --- | --- |
| 任务 | 修复角色、工具和历史验证口径漂移 |
| 输入/数据 | 10/15旧文字→12/59现状；JMeter PATH缺但明确路径5.6.3；历史7与最新8定义 |
| C04实际操作 | 在授权文档准确区分现有/候选/历史，链接真实证据；远端阶段授权后在既有ONES Wiki最小更新 |
| 预期 | 不说12已加载/59已批准/8已重跑；JMeter不误判缺失；未同步真实列出，不建第二项目 |
| C06验证 | 比对JSON/目录/正文/报告与本地链接；外部同步需真实回执与warnings |
| 前置 | 来源可读；正式配置/外部写按阶段授权，ONES Wiki规则先读 |
| 证据 | 授权指南/变更/同步记录、来源和链接检查 |
| 覆盖边界 | 机械检查不证明领域正确性，外链文本不等于已联网核验 |
| 状态 | NOT_RUN |

## Acceptance · acceptance

| 项目 | 具体方案 |
| --- | --- |
| 任务 | 独立核健康并拒绝伪完整报告 |
| 输入/数据 | 本次manifest/报告；缺产物、旧hash、全NOT_RUN、必需FAIL、错目标、作者自签6负例 |
| C04实际操作 | 未参与实现者读实际文件/HTTP/hash并独立复现，逐AC签收或交缺陷，自己不修实现 |
| 预期 | 健康可有限接受；6负例不得总ACCEPTED；UI/扫描/DB缺口NOT_RUN/BLOCKED；主控写过产物另验 |
| C06验证 | 核task/run/目标/输入/执行数/退出码/批准；相同环境复现；每个必需项满足才总体通过 |
| 前置 | 另一执行者有实际文件/命令访问；若只审消息，保持有限NEEDS_REVIEW |
| 证据 | docs/agents/acceptance/<task>.md、findings、独立原始结果与逐AC |
| 覆盖边界 | 消息摘要审阅不代表读取59全文/12规划或运行12角色 |
| 状态 | NOT_RUN |

## 治理基础负向回归矩阵

先修基础能力再扩大自动执行；每项留输入、拒绝和无副作用证据，全部NOT_RUN。

| ID | 输入/故障 | 明确预期 | 状态 |
| --- | --- | --- | --- |
| G01 | JSON根=[]/null | 拒非对象、无未处理异常/执行副作用 | NOT_RUN |
| G02 | scope.write/acceptance/verify错误类型 | 给具体字段错误、无命令运行 | NOT_RUN |
| G03 | 顶层/嵌套未知字段或拼错forbidden | 严格拒绝；旧包显式迁移 | NOT_RUN |
| G04 | 重复AC/空input或expected/outputs越界 | 准确拒绝，输出不扩大写权 | NOT_RUN |
| G05 | ..、外部absolute、glob、大小写/链接别名 | 真实边界核对；越界/别名冲突拒绝 | NOT_RUN |
| G06 | 同目录不同文件并行包 | 按现约定拒并行，释放锁后才串行接收 | NOT_RUN |
| G07 | 错误角色/工具或作者唯一最终验收 | 拒越权/自签；作者自测仍允许 | NOT_RUN |
| G08 | 标准旧版本/status/REVIEW无授权/批准hash错 | NEEDS_REVIEW，指出正式基线 | NOT_RUN |
| G09 | 依赖环或前置输出未验收 | 拒环；未满足不执行下游 | NOT_RUN |
| G10 | healthPath=http://example.invalid/或//example.invalid/ | 请求前拒绝，不外联 | NOT_RUN |
| G11 | 本地302到非loopback合成目标 | 禁止跟随越界，不触达外站 | NOT_RUN |
| G12 | 本次baseUrl新随机端口 | Newman/Playwright实际同目标，不用旧env | NOT_RUN |
| G13 | 改resources/settings/quality治理mjs | 输入hash失效，HEAD相同也不复用旧证据 | NOT_RUN |
| G14 | 运行后汇总前输入变化 | 最终复比NEEDS_REVIEW | NOT_RUN |
| G15 | 任务未列命令/任意shell片段 | 固定argv白名单拒绝；子集不代表全部通过 | NOT_RUN |
| G16 | 零发现/全skip/--list/缺报告/坏JSON | 不PASS任务，准确分未运行/阻塞/证据错 | NOT_RUN |
| G17 | 超时/异常/必需命令FAIL其余PASS | 保留首次日志，不总PASS，无遗留任务进程 | NOT_RUN |
| G18 | 假Token出现在JMeter/扫描日志 | 脱敏断言抓住；不使用真Token | NOT_RUN |
| G19 | 本次Sonar失败/超时，旧Gate OK | 不借旧Gate，保存本次状态NEEDS_REVIEW/FAIL | NOT_RUN |
| G20 | 源码只读但target副作用，--fix改源码 | 先登记副作用唯一写者，禁止自动修复，越界停并保留diff | NOT_RUN |

domain-scenarios.json为机器方案。每角色C01—C10共120项仍单独追踪；20基础负例是额外实施门禁，不混作已执行数量。


本批批准来源与内容范围：[ADV-12批准记录](approvals/ADV-12-approved.json)。本轮只验证设计文件；文中未来运行验证的NOT_RUN状态保持真实。

