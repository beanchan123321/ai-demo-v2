# 计划：Agent 去硬编码与数据认知补全（2026-12-05 起）

> 本文是这条线的唯一事实源。执行时按 Phase 顺序推进，每批结束回写状态与执行日志；发现的新问题只进「发现池」，不在批内顺手做。

## Goal

让「问什么、查哪个字段、怎么回答」由**数据与配置声明**决定，而不是由 Java 里的中文词表和列名正则决定；同时把本体的能力缺口和治理工具的 schema 缺口补齐，使新增一个数据集或换一套业务术语时**不需要改代码**。

## 现状与证据（2026-12-05 核实）

| 编号 | 事实 | 证据位置 |
| --- | --- | --- |
| E1 | 字段元数据表只有 `field_name / display_name / alias / enum_values / is_sensitive / is_indexed / description`，**没有语义角色列** | `api/data-warehouse/src/main/resources/db/dw-bi-schema.sql:60` |
| E2 | catalog 返回的 `semanticType` 是**猜**出来的：按字段类型、列名正则、`groupType`、`isPrimary` 推导 | `InternalOntologyController.resolveSemanticType`（约 289 行） |
| E3 | Agent 的人员/路径/模块识别全部靠列名与中文名正则 | `DatasetQuestionParser` 的 `USER_FIELD` / `URI_FIELD` / `MODULE_FIELD` / `USER_LABEL_FIELD` / `USER_KEY_FIELD`（约 757–830 行） |
| E4 | 用户名提取靠中文触发词 + 英文 token 正则 | `AgentOrchestratorService.extractUsernameFromTask`（约 2663 行） |
| E5 | 面向用户的确定性回答是 Java 里的中文句式拼接 | `AgentOrchestratorService` 约 2700–2800（权限概览）、3700–3800（区间按天统计） |
| E6 | 治理工具无法表达「已关闭的业务任务包」 | `.agent/tools/agent_core.py` 的 `PHASE0_ACTIVE_STATES` 与 `requires_phase0` 分支 |

结论：E3/E4 不是「正则写得不够好」，而是**上游没有可读的声明**（E1/E2）。先补声明，再让 Agent 读声明，才可能做到「换件事也成立」。

## 分类原则（决定一段逻辑写在哪）

| 内容性质 | 归属 | 判定问题 |
| --- | --- | --- |
| 业务口径、委派规则、失败话术、参数怎么填 | Agent 提示词（`ai_agent.system_prompt`，Flyway 增量） | 换个模型也该这么说吗？ |
| 跨环境一致、但运维可能要调的部署配置（能力路由、专家编码、动作词、反馈模板） | **Nacos**（`ai-agent-service.yaml` / `nacos-common.yaml`） | 换环境不用改，但换业务接法要改吗？ |
| 每环境不同的值（服务地址、账号、开关） | 环境变量（`application.yaml` 只留占位与本地最小兜底） | 换个环境必须变吗？ |
| 数据事实（谁是人员列、哪列是访问路径） | **数据声明**（字段元数据） | 换数据集就变吗？→ 就不该在代码里 |
| 引擎协议、安全校验、同参去重、区间换算 | 代码 | 与业务无关的机械规则 |
| 跨业务通用的语言形状（"多少/几个/按天"） | 代码常量（可接受） | 任何业务都这么问吗？ |

**红线**：任何形如「某业务列名 / 某业务术语 / 某 Agent 编码」的字面量出现在 Java 里，都视为缺陷，必须能指向上表某一格。

### 配置归属与 Nacos 迁移清单

`ai-agent-service` 已导入 `optional:nacos:ai-agent-service.yaml` 与 `optional:nacos:nacos-common.yaml`，因此下列**稳定配置**最终应落在 Nacos，`application.yaml` 只保留本地启动的最小兜底，Java 里不得再有第二份副本：

| 配置键 | 现在的位置 | 目标 | 说明 |
| --- | --- | --- | --- |
| `ai-agent.action-uri-tokens` | `application.yaml` | Nacos | 业务动作词 → 路径片段，接入新业务域只改 Nacos |
| `ai-agent.capability-routes` | `application.yaml` | Nacos | 能力 → 承接专家 |
| `ai-agent.supervisor-blocked-tools` | `application.yaml` | Nacos | 主管层能力边界 |
| `ai-agent.dataset-specialist-code` | `application.yaml`（含 env 占位） | Nacos + env 覆盖 | 编码属部署事实 |
| `ai-agent.user-access-specialist-code` | 同上 | Nacos + env 覆盖 | 同上 |
| `ai-agent.ontology-dispatch-specialist-codes` | `application.yaml` | Nacos | 动作直调白名单 |
| `ai-agent.feedback.*` | `application.yaml` | Nacos | 模型可见反馈文案 |
| Agent 提示词 | DB `ai_agent.system_prompt` | **保持 DB** | 随版本演进、需审计留痕，不迁 Nacos |

验收口径：

1. 改 Nacos 中的上述键后**不需要重新构建镜像**；当前 `AiAgentProperties` 未加 `@RefreshScope`，因此需要重启容器才生效，若要求热更新须单独立项（不在本计划内偷偷加）。
2. 同一配置键在 Java / `application.yaml` / Nacos 中只能有一份权威值，评审时用 `rg` 抽查键名确认无重复字面量。
3. 本地无 Nacos 时仍能用 `application.yaml` 的最小兜底启动，且兜底值不得包含具体业务数据集或业务列名。

## 批次路线图（2026-12-05 定稿）

> 目的：把「还要改哪些、按什么顺序、每批到哪算完」先固定下来。批次之外的任何新想法只进「发现池」，不在批内顺手做。
> 每批对应一个 Jira 执行任务（ADV-xxx），一批一提交、一回归、一收口；不通过不进下一批。

### 批次总览

| 批次 | 主题 | 归属 Phase | 状态 | 关键产出 |
| --- | --- | --- | --- | --- |
| B0 | 编排失败/澄清/熔断话术外置 | Phase 3 | done（ADV-198） | `ai-agent.messages.*`、测试、Nacos 发布、基线 8/8 |
| B1 | 澄清选项与交互词表外置 | Phase 3 | done（ADV-199） | `ai-agent.interaction.*`（选项标签、确认/取消识别词、确认卡回传 token） |
| B2 | 接口层错误文案与运行态提示外置 | Phase 3 | done（ADV-200） | 错误码 + 消息模板，替代 Controller/Service 里的中文串 |
| B3 | 字面量审计闸门 | Phase 3 | done（ADV-201） | 中文串台账 + 审计测试，新增未登记字面量直接失败 |
| B4 | 语义角色声明 UI 补齐 | Phase 1 收尾 | done（ADV-202） | 数据集管理页可编辑 `semantic_role` |
| B5 | 本体能力覆盖矩阵审计（只审计不改码） | Phase 4 | done（ADV-203） | [B5 矩阵](./B5-ontology-capability-matrix-20261205.md)：18 类全覆盖 + 17 项缺口 + B6 子批建议，Bean 已确认按 §12 顺序推进 |
| B6 | 本体缺口补齐（按矩阵拆子批） | Phase 4 | done（ADV-208 Story） | 8 个子批全部完成：B6-1（ADV-209）、B6-2a（ADV-205）、B6-2b（ADV-207）、B6-3（ADV-211/212）、B6-4（ADV-230）、B6-5（ADV-231）、B6-6（ADV-236）、B6-7（ADV-228）/ B6-7b（ADV-229）、B6-8（ADV-237），详见 §B6 子批进度 |
| B7 | 提示词单一事实源整合 | Phase 5 | done（ADV-233 / ADV-234 / ADV-235） | B7-1 通用规则改 `ai-agent.prompt-fragments` + V29 幂等去重；B7-2 配置类默认值清零 + 启动期校验 + 回归闸门（台账债务 217→103）；B7-3 意图/评测提示词与 DTO 校验文案外置（台账债务 103→81） |
| B8 | 治理工具关闭态 | Phase 5 | done（ADV-238） | 校验器与 JSON Schema 同步支持合法关闭态 + `scope.write_by_unit` + `web-build` 登记；规范正文待提案 PROP-20261206-AGENT-CLOSED-STATE-01 批准 |
| B9 | Nacos 热更新评估 | 独立 | done（ADV-239 / ADV-243） | 结论：不加 `@RefreshScope`；结构配置重启发布、话术/提示词走 DB 版本化、少量调参走订阅+校验+原子替换。网关侧按「订阅 ConfigService + 重绑定 @ConfigurationProperties」落地 `NacosConfigHotRefresher` 并实测（移除配置 200→401、恢复 401→200）。见 [B9 评估](./B9-nacos-hot-refresh-evaluation-20261206.md) |
| B10 | 意图识别模型化 | 独立 | done（另立计划） | 已迁到可配置模型路由 + 提示词外置 + 评测集，见 [B10/B11 计划](./PLAN-20261205-b10-b11.md)；换模型仍属独立技术选型 |
| B11 | 前端整体改版 | 独立 | done（另立计划） | 全站 IA/令牌/逐域推广 + 质量收口，见 [B10/B11 计划](./PLAN-20261205-b10-b11.md)；B4 只补语义角色声明，不在本批范围内 |
| B12 | 内容型配置版本化 | Phase 5 | done（ADV-244） | `ai_content_version` / `ai_content_change_log` + 发布/回滚/归档/审计 + 读侧 TTL 缓存；管理接口 `/api/agent/contents/**` 与 `agent:content:manage` 权限登记。见 [B12](./B12-content-versioning-20261206.md) |

### B0：编排失败/澄清/熔断话术外置（Phase 3，ADV-198）

范围：`AgentOrchestratorService` 里「系统在流程节点说的话」——取消、澄清、委派失败、数据集无权限/读取失败、按天统计失败、查询超时、占位符未填充、条件无法映射、数量不可确认、工具调用失败、步数上限、熔断原因、审批拒绝、未授权工具提示、人员访问区间描述。

不做：意图识别词、列名正则、Agent 编码、仅内部日志用的字符串。

验收：

1. 新增配置键能从真实 `application.yaml` 绑定（`AiAgentPropertiesBindingTest`）。
2. 至少 3 条行为测试证明「改配置 → 输出随之变化」，且运行时事实（原因/秒数/工具名）被正确填入。
3. `api/ai-agent-service` 全模块测试 0 失败。
4. 稳定文案发布到 Nacos `ai-agent-service.yaml`，保留既有键；重启后 Phase 0 基线 8/8 PASS。
5. GitNexus `detect-changes` 无未解释的 HIGH/CRITICAL/UNKNOWN。

退出条件：上述 5 条全部有证据，Jira 流转完成，`.active-task.json` 归 `IDLE`。

### B1：澄清选项与交互词表外置（Phase 3）

现状：`AgentOrchestratorService` 仍硬编码交互词——选项标签「取消 / 其他（请补充说明） / 继续 / 确认 / 确定」，以及取消识别词「不要了 / 算了」。这些既是回给前端的契约，也是判定输入的关键词，改一处要改多处。

范围：选项 id 与展示文案、取消/继续识别词表、澄清二选一模板。

设计约束：代码只保留「用户输入 → 命中哪个选项 id」的机械匹配；命中后走哪条分支仍由代码决定，不把流程判断塞进配置。

验收：改配置里的取消词或选项标签后，澄清交互输出与识别结果同步变化；前端选项文案来自同一份配置（或由后端下发），不存在第二份副本。

实现与证据（ADV-199）：

- 新增 `ai-agent.interaction.*`（`AiAgentProperties.Interaction`）：`confirm-replies`、`cancel-replies`、`confirm-reply-token`、`cancel-reply-token`、`confirm-button-label`、`cancel-button-label`、`other-option-label`、`other-reply-aliases`、`other-label-prefixes`。
- 删除 `CONFIRM_WORDS` / `CANCEL_WORDS` 常量与 `其他（我来补充说明）` 等中文分支判断；确认/取消/兜底项别名与候选前缀全部读配置。引擎协议（选项 id `OTHER`、序号 `1/2/3`）仍留代码。
- 确认卡 `ActionPayload` 下发 `confirmReplyToken` / `cancelReplyToken` / `confirmButtonLabel` / `cancelButtonLabel`；`AgentWorkbench.vue` 按钮文案与回传文本只消费后端字段，不再持有「确认执行 / 取消」副本。token 留空时回落到识别词首项，避免只改一半配置导致前端发出的词识别不到。
- 测试：`AgentOrchestratorServiceTest` 新增 3 项行为测试（自定义词表生效且原词失效、澄清兜底项文案随配置变化、确认卡文案与回传 token 随配置变化）；`AiAgentPropertiesBindingTest` 覆盖 9 个新键从真实 YAML 绑定。
- 回归：`api/ai-agent-service` 123 项、`common` 69 项测试 0 失败；前端 `@web/agent` 构建通过，ESLint 0 error（仅存量模板风格 warning）；部署新镜像后 Phase 0 基线 **8/8 PASS**（`baseline-20261205-121623.json`）。
- Nacos：`ai-agent.interaction.*` 已合并发布到 `ai-agent-service.yaml`（保留 `rocketmq` 与既有 `ai-agent.*` 键），发布后回读与提交内容完全一致。
- GitNexus：`detect-changes` risk `critical`（配置类 getter 属高频调用枢纽，牵连 478 条流程）；人工核实调用面：`ActionPayload.confirmRequired` / `ClarifyOption.other` 仅 `AgentOrchestratorService` 调用，DTO 新增字段对 JSON 契约是向后兼容的增量，前端已同步类型；无签名删除、无跨模块调用方。

### B2：接口层错误文案与运行态提示外置（Phase 3）

现状：`"运行记录不存在"`（5 处）、`"智能体不存在或已停用"`、`"当前运行不在等待审批状态"`、`"未找到待审批的工具步骤"` 等直接写在 Service/Controller 里，且多处重复。

范围：统一为「错误码 + 消息模板」，同类文案只保留一份；对外错误响应结构不变。

验收：同一语义的错误只存在一个键；改模板后接口返回随之变化；前端依赖的错误码不变。

实现与证据（ADV-200）：

- 新增 `AgentErrorMessages`（按稳定语义键取模板并构造 `BusinessException`）与 `TemplateRenderer`（`{key}` 填充运行时事实）。错误码仍由调用点显式给出，`BusinessException` 响应契约与前端依赖的错误码未变。
- 新增 `ai-agent.error-messages.*`（52 个键），覆盖运行记录/智能体/审批/工具/技能/MCP/评测/鉴权等接口层错误，以及 3 条 `run.errorMessage` 业务提示。
- `AgentOrchestratorService` 中 5 处「运行记录不存在」收敛为 `run-not-found`；其余 Controller/Service 同义文案一并收敛，同一语义只保留一个键。
- **Java 侧不留第二份文案**：`AiAgentProperties.ErrorMessages` 字段默认值为空串，权威值在 Nacos `ai-agent-service.yaml`，`application.yaml` 只做本地最小兜底；键缺失时回落到键名并告警，不把业务拒绝升级成 500。
- 测试：`AgentErrorMessagesTest` 4 项（模板渲染、改文案不改码、缺键回落、多占位符）；`AgentOrchestratorServiceTest` 增加 `run-not-found` 配置化行为测试；`AiAgentPropertiesBindingTest` 覆盖真实 YAML 绑定与 kebab-case 覆盖；`ToolRegistryServiceTest` 改为从真实 YAML 取文案，避免测试内复制业务话术。
- 回归：`api/ai-agent-service` 129 项 + `common` 69 项，合计 198 项测试 0 失败；部署新镜像后 Phase 0 基线 **8/8 PASS**（`baseline-20261205-124347.json`）。
- Nacos：`ai-agent.error-messages.*` 已合并发布到 `ai-agent-service.yaml`（保留 `rocketmq`、`answer-templates`、`feedback`、`messages`、`interaction`），发布后回读仅差文件末尾空行。
- GitNexus：`detect-changes -Scope all` 27 symbols / 21 files / affected 0 / risk `low`；`AgentOrchestratorService` 单点 impact 为 `CRITICAL`（构造器注入枢纽、193 条流程），人工核实：仅新增依赖注入，未删除错误码、未改响应结构，构造器变更只影响 Spring 装配与测试。

### B3：字面量审计闸门（Phase 3 收口）

现状：前几批靠人肉 `rg` 找中文串，容易漏、也容易回潮。这是「越改越多硬编码」的根因。

范围：新增一个测试，扫描 `api/ai-agent-service/src/main/java` 下的中文字符串字面量，与一份显式白名单（文件 + 内容 + 归属理由）比对；未登记的新字面量直接失败。

白名单只允许三类：内部日志、跨业务通用语言形状、错误码常量。业务话术一律不得进入白名单。

验收：故意加一句中文提示，测试必须失败；现有代码通过；白名单每项都有归属说明。

实现与证据（ADV-201）：

- `ChineseLiteralScanner`（test scope）：先把注释与字符串内容遮成空格，再在遮蔽文本上定位日志调用 / Swagger 注解 / `@OperationLog` 审计注解的括号区间，用原始偏移判定归属。日志内中文 → `INTERNAL_LOG`，Swagger → `API_DOC`，审计注解 → `AUDIT_META`，其余 → `CANDIDATE`（必须进台账）。字符串里的括号不会干扰配对。
- `ChineseLiteralPolicy`：只放**文件级**归属规则与 4 处逐条例外（`DatasetQuestionParser` 的 2 个输出前缀、`AgentOrchestratorService` 的 2 条问句正则），避免台账变成第二份源码。业务话术只有 `DEBT` 一种归属，`target=B7`。
- `chinese-literals.txt` 台账：一行一条 `kind / target / count / file / literal`，机器生成、按文件排序；多行文本块与转义字符做了可逆编码。
- `ChineseLiteralAuditTest` 5 项：真实源码与台账精确比对（缺失、失效、计数不符、归属类型不符、债务缺 target 全部失败）；临时目录里新增一句业务提示必须报出 `文件:行号`；日志/审计/接口文档三类自动放行；编排层新增业务话术必须判 `DEBT`。
- **台账基线**：候选 307 条 = `LANGUAGE_SHAPE` 84 + `DEBT` 223。债务分布：`AiAgentProperties` 120（配置类默认值与 YAML/Nacos 重复）、`AgentOrchestratorService` 78（提示词片段与表格头）、DTO 参数校验 28、`OntologyToolClient` 4、`AgentQueryRewriteService` 3、其余 4。这批数字就是 B7 的收敛基线，只许降。
- 回归：`api/ai-agent-service` 134 项 + `common` 69 项 = 203 项测试 0 失败；本批不改运行行为，Phase 0 基线 **8/8 PASS**（`baseline-20261205-125345.json`）。
- GitNexus：`detect-changes -Scope all` changed symbols 0 / affected 0 / risk `low`（改动只在 test scope）。

### B4：语义角色声明 UI 补齐（Phase 1 收尾）

现状：`semantic_role` 只有内部声明接口，业务方改角色要调 API，等于「声明能力存在但用不上」。

范围：数据集管理页字段列表展示 `semanticRole` 与 `roleSource`，支持按字段下拉修改并保存。

验收：页面改一个字段角色 → 刷新后仍为 `DECLARED` → 同一数据集的 Agent 统计结果随之改变。

实现与证据（ADV-202）：

- **后端读侧**：`DatasetFieldVO` 增 `semanticRole` / `roleSource`；`DatasetServiceImpl.getFields` 走新增的 `SemanticRoleResolver`，规则「声明优先、推断兜底」，`roleSource` 取 `DECLARED` / `INFERRED`。
- **推断逻辑收敛**：原本散在 `InternalOntologyController` 的时间列/耗时列/主键/数值型判断与 4 个正则，整体搬到 `SemanticRoleResolver`，内部接口与数据集管理页共用同一份实现，行为不变（`SemanticRoleResolverTest` 覆盖时间/耗时/主键/文本/数值五类）。
- **后端写侧**：新增租户接口 `POST /api/warehouse/dataset/fields/semanticRoles`，先 `assureWriteAccess` 校验数据集写权限，再按物理列名/显示名归一化，**全量校验通过后才写库**；空角色在边界归一为 `null`（清除声明）。声明与清除后失效 `dw:fields` 缓存，字段元数据保存路径同步失效。
- **Mapper**：`updateSemanticRole` 由 `SET semantic_role = #{semanticRole}` 保持可写 `null`（`jdbcType` 由 MyBatis 按入参推断），清除声明能真正落库。
- **前端**：`DatasetList.vue` 字段抽屉新增「语义角色」列（8 个角色 + 未声明），计算字段不可声明；列内标签显示「已声明」或「推断：xxx」；只提交**发生变化且为物理字段**的行，保存后重拉字段确认来源；`warehouse.js` 增 `declareDatasetFieldSemanticRoles`。
- **测试**：`api/data-warehouse` 全模块 49 个套件 / 402 项，0 失败（新增 `SemanticRoleResolverTest`、`DatasetServiceImplFieldRoleTest`、`DataIntelligenceServiceImplBatchRoleTest`、`DatasetFieldSemanticRoleControllerTest`）。
- **前端验证**：`@web/data-warehouse` 构建通过；ESLint 对该文件 0 error（636 条存量模板风格 warning，未做批量格式化）。
- **运行时验证**（部署新 data-warehouse + web 镜像后，直连服务绕过网关 SM4）：读侧未声明字段 `operation` 返回 `DIMENSION/INFERRED`；声明 `DIMENSION` 后返回 `DECLARED`；提交 `null` 回落 `INFERRED`；非法角色值、非本数据集字段各返回 400 且不落库；非创建者返回 403。
- **基线**：部署新镜像后 Phase 0 基线 **8/8 PASS**（`baseline-20261205-133138.json`），证明推断逻辑搬迁未改变 Agent 侧语义。
- **GitNexus**：`detect-changes -Scope all` = 12 files / 53 symbols / affected 22 / risk `critical`；人工核实：删除项仅为搬走的私有常量与私有方法（无 public 签名删除），`DatasetFieldVO` 为纯增量字段，`DataIntelligenceService` 只新增两个方法，缓存注解为新增失效点，影响面属「语义角色读取链路被多处复用」而非破坏性变更。
- **字面量口径**：本批未改 `api/ai-agent-service`，B3 台账闸门基线不变；`api/data-warehouse` 新增 3 条接口错误文案（字段归属/非法角色/非创建者），已登记发现池，不在本批外置。

### B5：本体能力覆盖矩阵审计（Phase 4 前置，只审计）

范围：枚举 `ont_class / ont_action / ont_binding` 与 Agent 实际调用的工具，输出矩阵：每个本体类是否有「发现 → 预览 → 动作」，权限、审计、脱敏口径是否一致。

交付：矩阵文档 + 缺口清单 + 建议优先级，先给 Bean 确认再动代码。

验收：矩阵覆盖全部在用本体类；每个缺口都能指到具体表行或工具编码。

**结果（ADV-203，2026-12-05）**：矩阵见 [B5-ontology-capability-matrix-20261205.md](./B5-ontology-capability-matrix-20261205.md)。18 个在用类全覆盖，发现 12/18、预览 18/18、动作 12/18；43 个动作 = 41 TOOL + 2 SKILL，其中 40 个 TOOL 目标工具停用属 V19 显式设计（直连模式），1 个（`dw_ai_dataset_catalog`）缺注册行属元数据不一致。17 项缺口（G1–G17）按 P0/P1/P2 排序并映射到 8 个 B6 子批。两条 P0 结论：Skill 把业务 400 当成功、`required_slots` 无运行时校验。

### B6：本体缺口补齐（Phase 4 主体）

前置：B5 结论确认（Bean 已确认按矩阵 §12 顺序推进）。

拆法：按缺口清单一项一个子批（如「非数据集类 catalog 动作」「动作级字段校验」「跨类关系查询」），每个子批单独 impact 复核 + 测试 + 基线。

验收：矩阵中每个在用本体类三段齐全；新增动作走统一权限/审计/脱敏链路。

#### B6 子批进度

| 子批 | 缺口 | 写域 | 状态 |
| --- | --- | --- | --- |
| B6-2a | G4：Skill 把业务 400 当成功 | `api/ai-agent-service` | done（ADV-205） |
| B6-2b | G5：`required_slots` 无运行时校验 | `api/ontology-service` | done（ADV-207） |
| B6-1 | G2、G3：漂移检查只验服务名 | `api/ontology-service` | done（ADV-209） |
| B6-3 | G8、G9：发现层盲区 | `api/ontology-service` + 注册表数据 + `web/apps/agent` | done（ADV-211 / ADV-212 / ADV-213） |
| B6-4 | G1、G6、G7、G15：治理元数据 | `api/ai-agent-service` + 数据 | done（ADV-230） |
| B6-5 | G13：日志类 IP 脱敏 | 数据 + `api/ontology-service` | done（ADV-231） |
| B6-6 | G12：`approval_status` 门禁 | `api/ontology-service` | done（ADV-236） |
| B6-7 | G10、G11：Skill 提示词数据 | Flyway 数据修复 | done（ADV-228） |
| B6-7b | G18：admin 专家/技能只在运行态存在 | Flyway 幂等种子 | done（ADV-229） |
| B6-8 | G14、G16、G17：属性/指标补全 | `api/ontology-service` + 数据 | done（ADV-237） |

#### B6-2a 执行结论（ADV-205，2026-12-05）

`AgentOrchestratorService.dispatchSkillAction` 改为：未指定 `toolCode` 时不再把所有 READ 工具轮询一遍；参数按目标工具 schema 裁剪；下游业务错误（非 2xx 或 `success=false`）计入步骤失败，Run 不再报 `COMPLETED`。回归 `api/ai-agent-service` 148 项 + `common` 69 项 0 失败，基线 8/8。

#### B6-2b 执行结论（ADV-207，2026-12-05）

新增 `ActionSlotResolver`：按 `param_mapping_json` 解析动作参数与工具参数的双层命名，并在分派前校验 `required_slots`；空串、空集合、空对象、空数组一律视为缺失。`objectIds` 只用于对象身份参数（映射源/目标等于数据绑定主键，或槽位本身即主键），不再无条件透传。TOOL 与 SKILL 共用同一条校验路径；`dryRunAction` 只解析不拦截。缺槽位返回 400，消息键 `ontology.messages.action-required-slots-missing`（本地 `application.yaml` 兜底 + Nacos `ontology-service.yaml` 发布）。回归 `api/ontology-service` 28 项 + `common` 69 项 0 失败，基线 8/8。

#### B6-1 执行结论（ADV-209，2026-12-05）

新增 `ActionDriftRules`：把动作漂移从"只验服务名"扩展为结构自洽校验。TOOL 校验目标服务基址、`endpoint_path` 非空且以 `/` 开头、路径占位符是否有参数来源（`param_mapping_json` 键/值或 `required_slots`）、`param_mapping_json` 是否合法 JSON 对象、`required_slots` 是否合法 JSON 数组、`http_method` 是否在 `GET/POST/PUT/PATCH/DELETE`；SKILL 校验 `target_code` 与下游启用状态；其他目标类型直接判漂移。多原因一次列全，文案走 `ontology.messages.action-drift-*` 消息键（Nacos 权威 + `application.yaml` 本地兜底），Java 侧不新增业务话术。**治理面结论**：V19 停用 40 个直连业务工具属设计，`ont_action` 是业务动作唯一治理面——权限码、风险等级、审批与审计开关都以动作为准，`ai_tool_registry` 不再承载业务动作治理；`target_code` 注册行一致性留待 B6-4（G1）。回归 `api/ontology-service` 48 项 + `common` 69 项 0 失败，Phase 0 基线 8/8 PASS（`baseline-20261205-151001.json`）。镜像 `ai-v2/ontology-service:local` 重建后容器 healthy，实跑 `POST /api/ontology/drift-check` 返回 65 项（43 动作 + 19 数据绑定 + 3 知识绑定）全部 `SYNCED`、`driftedCount=0`、`degradedCount=0`，动作 detail 渲染为「动作结构校验通过」，证明消息键在运行态生效。

#### B6-3 执行结论（ADV-211 / ADV-212，2026-12-05）

**G8 发现层盲区（ADV-211，写域 `api/ontology-service`）**：新增 `GET /api/ontology/classes/catalog`，返回租户可见本体类（租户定义 + 平台基线去重），字段含 `classCode / className / approvalStatus / platformBase / dataBindingCount / enabledActionCount / actionCount / knowledgeBindingCount / previewable`。计数用批量 SQL 一次取回，不按类 N+1；**没有任何动作的类（如 `ExceptionLog`）也会出现在目录里**，`actionCount=0`，解决「必须先知道 classCode 才能问」的死结。新增 `POST /api/ontology/actions/available`，只返回 `enabled=1` 的动作；管理端 `POST /api/ontology/actions/list` 语义不变（仍返回含停用动作的全量清单）。回归 `api/ontology-service` 全模块 0 失败。

**G9 注册表驱动路由（ADV-212，写域 `api/ai-agent-service`）**：`PlatformToolExecutor` 删除按 `tool.code` 的分支，所有 REST 工具统一按注册表元数据 `target_service / http_method / endpoint_path / request_body_template` 路由；目标服务基址来自 `ai-agent.service-urls` 配置映射，未配置返回结构化 `UNKNOWN_TOOL_TARGET`；只读工具缓存由 `ai-agent.cacheable-tool-codes` 与 `tool-cache-ttl-ms` 配置驱动，缓存键含租户，本体变更事件按租户失效。新增 `ai_tool_registry.request_body_template`（V25）：`{{name}}` / `{{params}}` / `{{rest}}` 占位符；模板替换占位符后必须是 JSON 对象，保存期与运行期双重校验，错误文案走 `ai-agent.error-messages.tool-template-*`。路径占位符（如 `{classCode}`）只替换进路径，并从请求体/查询串剔除，不再重复发送。

**绑定口径**：V25 不枚举 Agent/Skill 编码，而以「该主体已绑定 `ontology_list_actions`」为事实条件补齐 `ontology_list_classes`，并只在缺失时插入；提示词补段落同样按绑定事实判断。这样新增专家或 Skill 时不会重新出现「能看动作、看不到类」的盲区。工具管理页（`McpAndRouteEval.vue` 平台工具 tab）补 `requestBodyTemplate` 编辑与前端格式校验。

回归：`api/ai-agent-service` 155 项测试 0 失败（含新增 `ToolResponseCacheTest` 8 项：缓存范围、租户隔离、参数顺序无关、TTL 过期、非正 TTL 关闭、空结果不写、嵌套参数规范化）、`api/ontology-service` 全模块 0 失败、`@web/agent` 构建通过；GitNexus `detect-changes --scope all` = 26 files / 187 symbols / affected 0 / risk `low`，`PlatformToolExecutor` 上游 direct 2、`ToolRegistryService` 上游 direct 1、affected processes 0。

**运行态验证（2026-12-05）**：镜像 `ai-v2/ai-agent-service:local`、`ai-v2/ontology-service:local` 重建后容器均 healthy；Flyway `ai_agent` 库版本 25 `success=1`，`ai_tool_registry.request_body_template` 列已存在；`ontology_list_classes` 指向 `/api/ontology/classes/catalog`、`ontology_list_actions` 指向 `/api/ontology/actions/available`、`ontology_preview_objects` 路径参数改为 `{classCode}`。绑定校验：已绑定 `ontology_list_actions` 但缺 `ontology_list_classes` 的 Agent 与 Skill 均为 0。Agent 工作台基线 8/8 PASS（`baseline-20261205-161536.json`），其中「12月3日有多少异常数据」不再索要 `classCode`/`datasetId`；原始问句「今天有多少人登录过系统，他们是谁，访问过什么模块」实跑返回 bean2 及 monitor/admin/agent/warehouse/bi/kb 六个模块的访问次数，并说明审计日志口径（`baseline-20261205-161708.json`）。

#### B6-7 执行结论（ADV-228，2026-12-05）

**修复范围（V26）**：`admin-role-audit-sop`、`admin-user-offboarding-sop`、`kb-qa-sop`、`monitor-triage-sop` 整段重写，`dw-dataset-analytics-sop` 用 `REPLACE` 精准替换一句。

- **控制字符**：不做机械删除（那只会留下 `dmin_role_list` 这类残词），而是按原文语义把被 `\a`/`\r` 吞掉的字母补回（`admin_role_list`、`admin_role_detail`、`admin_user_detail`、`role:*`、`approvalTicketId`），再以完整干净文本重写。
- **失效工具**：`admin_role_list` / `admin_role_detail` / `admin_user_detail` / `kb_wiki_lookup` / `kb_hybrid_search` / `kb_wiki_resynthesize` / `dw_dataset_recommend` 统一改写为同名本体动作，经 `ontology_action_dispatch` 调用；`ontology_class_list`（V6/V19 已停用）改写为 `ontology_list_classes` + `ontology_preview_objects`。
- **绑定清理**：删除 Skill / Agent 上所有指向「`ai_tool_registry` 无该行或 `enabled=0`」的绑定；对**已绑定 `monitor_alert_query`** 的主体（事实条件，不枚举编码）补齐 `ontology_list_classes` / `ontology_list_actions` / `ontology_preview_objects` / `ontology_resolve_context`，只在缺失时插入。

**回归守卫**：新增 `SkillPromptAuditTest`，两条闸门都只描述「迁移脚本不该长什么样」，不含业务话术——(1) 迁移脚本不得含除 TAB/LF/CR 外的 C0 控制字符（含注释区）；(2) 可执行 SQL 不得出现会静默产出非预期控制字符的转义（`\a`/`\b`/`\0`/`\Z`/裸 `\r`）。刻意放行 `\n`、`\t`、`\r\n`：这是写迁移时明确想要的行内换行与缩进，历史 V21~V25 一直在用，禁掉只会逼出大范围豁免。注释区先用「空格遮蔽、保留偏移」的迷你词法器剥掉，报错仍能对回源文件行列。

**复核更正**：B5 §10.3 原表用 `INSTR(instructions_md, CHAR(n))` 探测，在 `utf8mb4` 列上会假阳性（对干净文本也返回位置 3）。改用 `LOCATE(UNHEX('07'), CAST(instructions_md AS BINARY))` 后，在空库重放 V1~V25 得到的修复前基线上复核：只有 `admin-role-audit-sop`（BEL+CR）与 `admin-user-offboarding-sop`（BEL）两个 Skill 真的含控制字符，且 6 个 Skill 都没有字面 `\n`。矩阵文档已按此更正。

**验证**：`api/ai-agent-service` 全量 182 项测试 0 失败；镜像重建后 Flyway 在 `ai_agent` 库成功应用 V26（`now at version v26`）；运行库 6 个 Skill 的 BEL/CR/NUL 字节定位全为 0、LF 真实存在；Skill / Agent 中指向不存在或停用工具的绑定为 0 行。Agent 工作台实跑「12月3日有多少异常数据」返回 8 条（与 Doris `ads_ont_exception_log` / `operation_exception_log_cdc_data` 当天计数一致），「今天有多少人登录过系统，他们是谁，访问过什么模块」返回 bean2 当天 168 次访问及 monitor/admin/agent/warehouse/bi/kb 六个模块（与 `ads_ont_access_log` 当日 168 条一致）。

**顺带发现（另立 ADV-229 / G18）**：把 V1~V25 重放到空库后只有 4 个 Agent、4 个 Skill，`admin-ops-specialist` 与两个 admin Skill 不在任何迁移里。V26 对它们的 UPDATE 在新库上是空操作，等于修复只对当前这套库有效。

#### B6-7b 执行结论（ADV-229，2026-12-05）

**修复范围（V27）**：用 `NOT EXISTS (tenant_id, code, deleted=0)` 幂等补齐 `admin-ops-specialist`、`admin-role-audit-sop`、`admin-user-offboarding-sop`，并只对缺失的 `(subject_id, tool_code)` 补 6 个本体工具绑定：`ontology_action_dispatch`、`ontology_action_dry_run`、`ontology_list_actions`、`ontology_list_classes`、`ontology_preview_objects`、`ontology_resolve_context`。不枚举其他 Agent/Skill 编码，不覆盖运行态人工编辑。

**边界修正**：初稿含一条把现有 Agent 提示词 `6.` 改为 `5.` 的 `UPDATE`，会违反「现有库内容不变」，已在执行前删除；V27 现在是纯补缺迁移。

**验证**：

- 临时库 `ai_agent_pre_v26b` 从 V1~V25 基线依次执行 V26、V27：Agent 4→5、Skill 4→6，三个 admin 主体均存在，各 6 个工具绑定且 `COUNT(*) = COUNT(DISTINCT tool_code)`；再次执行 V27 无新增。
- 现有 `ai_agent` 库执行 V27 前后，`ai_agent` / `ai_skill` / `ai_agent_tool_rel` / `ai_skill_tool_rel` 四张表 `CHECKSUM TABLE` 完全一致。
- `api/ai-agent-service` 全量 182 项测试 0 失败；镜像重建后 Flyway 成功应用 V27（`now at version v27`），容器 healthy，`/actuator/health` 返回 200。

#### B6-4 执行结论（ADV-230，2026-12-05）

**治理口径**：`ont_action` 是业务动作唯一事实源，`ai_tool_registry` 只保留可追溯的注册行（V19 起 `enabled=0`）。B6-4 把这个结论做成**可执行的比对与对齐能力**，而不是再写一份静态清单。

**新增能力（写域 `api/ai-agent-service`）**：

- `POST /api/agent/tools/governance-report`：拉取本体动作目录与 `ai_tool_registry` 全量行，按配置词表比对风险等级、权限码与注册行是否存在。只比 `targetType=TOOL`（SKILL 的目标是技能编码，不在工具表）；动作目录不可达时返回 `unavailableReason=ACTION_CATALOG_UNAVAILABLE`，不谎报「一致」。
- `POST /api/agent/tools/governance-align`：以动作为准回写工具行，**只改** `risk_level` / `required_perm`，端点、请求模板、启停状态保持原值；缺失行按动作自带的 `target_service / http_method / endpoint_path` 补一条 `enabled=0` 占位行。动作侧取值不在工具词表内时跳过并记为 `SKIPPED_UNMAPPED`，不猜测映射。
- `OntologyActionCatalogClient` + `PlatformRequestSigner`：动作目录读取复用统一跨服务签名头；治理调用走独立的 `governanceRestClient`，读取超时取 `ai-agent.tool-governance.timeout-ms`（默认 8000ms），与工具执行的 `tool-timeout-ms` 解耦。

**数据驱动边界**：Java 与 SQL 里都不出现业务动作编码、权限码或数据集名称。被比较的两侧来自两张表，比对规则来自配置：

```yaml
ai-agent:
  tool-governance:
    risk-level-equivalents: { LOW: READ }      # 动作侧 -> 工具侧
    allowed-tool-risk-levels: [READ, MEDIUM, HIGH]
    action-catalog-service: ontology-service
    action-catalog-path: /api/ontology/actions/list
    timeout-ms: 8000
```

**V28 一次性数据修复**：8 个写动作 `MEDIUM -> HIGH`、`dw_datasource_validate` 非法 `LOW -> READ`、`kb_wiki_lookup` 补 `kb:wiki:view`、`dw_ai_dataset_catalog` 补停用注册行。迁移里枚举的是「历史上确实写错的那几行」，属于一次性修数；此后新增动作或再次漂移由 `governance-align` 动态处理，不再新增按业务编码枚举的迁移。

**验证**：

- `api/ai-agent-service` 全量 197 项测试 0 失败（含 `ToolGovernanceConsistencyServiceTest` 12 项：缺失行、风险不一致、词表等价、非法等级、空权限、幂等、目录不可达）。
- GitNexus `detect-changes --scope all` = 11 files / 13 symbols / affected processes 0 / risk `low`。首轮曾报 `CRITICAL`，定位为通用名 `getGovernance()` 与大量无关流程同名碰撞；把配置属性改名为 `tool-governance` / `getToolGovernance()` 后复测降为 `low`，说明首轮告警是命名噪声而非真实影响面。
- 镜像 `ai-v2/ai-agent-service:local` 重建后容器 healthy，Flyway 应用 V28（`now at version v28`，`success=1`）。
- 库内比对：`ont_action`（`target_type='TOOL'`）与 `ai_tool_registry` 按 `LOW→READ` 归一后，风险/权限/注册行差异 **0**；`dw_ai_dataset_catalog` 存在且 `enabled=0`。
- 端点实测：`governance-report` 返回 `consistent=true`、`comparedActions=41`、`findings=[]`、`toolCount=49`；`governance-align` 连续两次均 `updated=0 / inserted=0 / changes=0`，幂等。
- Nacos `ai-agent-service.yaml` 已合并 `ai-agent.tool-governance.*` 并回读一致，运行态收到配置刷新（`Refresh keys changed: [spring.application.version]`，无异常），刷新后报告仍为 `consistent=true`。
- 工作台回归：`12月3日有多少异常数据` 返回 8 条（数据集：异常日志，时间字段 `create_time`）；`今天有多少人登录过系统，他们是谁，访问过什么模块` 返回 bean2 当日 168 次访问及 monitor/admin/agent/warehouse/bi/kb 六个模块，并说明审计日志口径。

#### B6-5 执行结论（ADV-231，2026-12-05）

**范围**：G13 日志类 `ip` 脱敏，外加工作台复测暴露的三个连带缺陷。写域跨 `api/ontology-service` / `api/ai-agent-service` / `api/ai-gateway-service` / `common` / `gateway/admin-gateway`，统一登记在 `agents/tasks/ADV-231.json`。

**IP 规则编码**：`IP` 与 `PHONE` / `EMAIL` / `ID_CARD` 同级，`OntologyDownstreamClient#maskRow` 按绑定声明执行，递归处理 Map/List，支持 IPv4 与 IPv6；Java 侧不出现业务类编码或列名。默认保留前 2 段，保留段数走 `ontology.masking.ip.keep-segments-v4` / `-v6`（Nacos 权威、本地兜底）。

**数据配置**：V8 幂等给 `AccessAuditLog` / `ExceptionLog` / `OperationLog` 三个绑定追加 `IP`；已含则不重复追加，非数组/非法 JSON 先归一为空数组。

**连带修复**：

- **雪花 ID 误判身份证**：`common/.../SensitiveTextMasker` 统一实现，身份证需省级区划 + 合法出生日期 + GB 11643 校验位；`GuardrailService` / `OntologyDownstreamClient` 复用。
- **跨类动作规则匹配**：`OntSemanticEngineService#maskActionResult` 读取全部启用绑定，按数据集标识归一化匹配（`ds:`、schema 限定名、大小写），多绑定合并；匹配不到才回退动作所属类。
- **动作编码透明转发**：专家有 `ontology_action_dispatch` 且模型未绑定工具编码时，`AgentOrchestratorService` 改写为 `{actionCode, params}`，合法性/越权仍由 ontology-service 判定。
- **模块维度**：`DatasetQuestionParser` 不把 IP/URL 当模块值，按访问路径归并；`GlobalLogFilter` 记录路由逻辑服务名而非 Pod IP。

**验证**：`mvn -q -pl api/ai-agent-service,gateway/admin-gateway -am test` 通过（ai-agent-service 198 项、admin-gateway 37 项），`mvn -q -pl common,api/ontology-service,api/ai-gateway-service test` 通过（common 73 项、ontology-service 62 项、ai-gateway-service 20 项），`package -DskipTests` 通过；`ai-agent-service`、`admin-gateway` 镜像重建后容器 healthy。GitNexus `detect-changes -Scope all` = 13 files / 19 symbols / affected 0 / risk `low`；`impact` 对 `OntologyDownstreamClient`（218）与 `OntSemanticEngineService`（347）报 `CRITICAL`，人工核实为枢纽类噪声：公共签名未变、改动为新增 `IP` 规则与动作结果脱敏出口，全模块测试 0 失败。工作台实跑 `387623352635752448`（异常日志含 IP）：SSE 明文 IP 命中 0、脱敏 IP 命中 6、ID 误打码 0；`387623298143354880`（今日登录与模块）：`bean2` 168 次访问，monitor 75 / admin 67 / agent 12 / warehouse 11 / bi 2 / kb 1，并披露审计日志口径。

**网关新流量验证**：部署后经 `127.0.0.1:18081` 访问 `/api/admin/config/public`，新增审计行 `387625868916162560` 的 `service_name=admin-api`（逻辑服务名），不再是 Pod IP。历史行仍可能是 IP 或完整 URL，Agent 侧已能兼容，不做批量改历史数据。

#### B6-6 执行结论（ADV-236，2026-12-06）

**门禁**：`OntSemanticEngineService#assertApprovalAllowed` 统一判定语义上下文、预览与动作分派；动作按 `classId` 找到所属类后走同一判定；`OntBindingService` 的 `classCatalog` 只返回允许状态的类。门禁开启但 `allowed-statuses` 为空时 fail-closed（`approval-gate-unconfigured`），不静默放行。

**配置**（Nacos `ontology-service.yaml` 权威，`application.yaml` 本地兜底）：`ontology.approval.enforce / initial-status / allowed-statuses / statuses`；新增 `class-not-approved` / `approval-status-invalid` / `approval-gate-unconfigured` / `approval-initial-status-missing` 四个消息键，渲染统一由 `OntologyProperties#renderMessage` 承担。

**写侧与数据**：`classes/update` 非法状态返回 400，合法流转后失效该类语义上下文缓存；新建类与反向生成草稿读取配置的初始状态；V9 幂等将存量在用类登记为 `APPROVED`。

**运行时验证**：APPROVED 语义上下文 200 → 改 DRAFT → 语义上下文/动作分派 403、catalog 隐藏 → 非法状态 400 → 恢复 APPROVED 后恢复；过程中发现并修复 `OntClassMapper.xml` 的 `update` 漏写 `approval_status`，补 XML 渲染级回归测试。`mvn -pl api/ontology-service -am test`：common 73 项 + ontology-service 74 项 0 失败；基线 8/8（`baseline-20261206-065458.json`）；GitNexus 13 files / 18 symbols / affected 0 / risk `low`；类级 `impact` 报 `CRITICAL` 属枢纽类关系放大，人工核对公共签名未变、改动均为门禁判定与配置读取。

### B7：提示词单一事实源整合（Phase 5）

范围：V9–V24 累积段落的去重与冲突检查，输出「段落 → 归属版本」清单，再合并成一次迁移。

B3 台账把待收敛项分成了三类，B7 一并承接（收敛后台账条目同步删除，数字必须下降）：

1. **提示词正文写在 Java 里**：`AgentQueryRewriteService` 的重写提示词、`RouteEvalService` 的评测提示词、`AgentOrchestratorService` 里拼进系统提示的片段与表格头 → 迁到 `ai_agent.system_prompt` 或配置模板。
2. **配置类默认值与 YAML/Nacos 重复**：`AiAgentProperties` 120 条中文默认值 → 改为空默认 + 启动期必填校验（缺键直接启动失败，而不是运行时输出空串）。
3. **对外校验文案**：DTO 的 `@NotNull(message=...)` 28 条 → 改为 Bean Validation 消息键（`{validation.xxx}`），文案进 `ValidationMessages.properties`。

验收：无重复段落（人工评审 + 清单）；Phase 0 基线全量回归通过。

**本批进度（ADV-233，2026-12-05）**

已完成「按能力追加的通用规则」这一层：

- 新增 `ai-agent.prompt-fragments.<id>`（`text` + `when-tools`）与 `AgentPromptComposer`：按 Agent **本次实际可用工具**判断是否追加，换专家或新增专家只改绑定事实，不改代码；片段已在正文中存在时不重复追加；多条片段按配置声明顺序追加。
- 主管与子专家两条链路统一走 `AgentPromptComposer`；首批片段 `ontology-discovery` 由本地 `application.yaml` 与 Nacos `ai-agent-service.yaml` 同步维护，Nacos 发布后回读与合并文件逐字一致。
- V29 幂等迁移清理库内重复段：4 个 Agent 尾部的「本体类发现」段删除；`dw-data-specialist` 的 12–22 重新连续编号、交叉引用改为「第 13 条」；`bean2` 改为 `<username>`、占位省略号改为 `<关键词>`；空库重放同步修正 V27 种子编号。Skill 尾部重复脚注一并删除。
- 运行态证据：库内三处重复段计数 0；5 个绑定 `ontology_list_classes` 的专家自动命中同一片段；Flyway v29 `success=1`；新镜像 healthy；基线 8/8（`baseline-20261206-002100.json`）。

**B7-2 配置类默认值收敛（ADV-234，2026-12-06，已完成）**

审计基线 `api/ai-agent-service/target/config-default-audit.txt`：142 行，`SAME` 133、`DIFF` 9。按「Java 默认值」与「application.yaml / Nacos」的关系分三类处理：

| 分类 | 判定 | 处理结论 |
| --- | --- | --- |
| 重复 | Java 与 YAML 同键：133 条 `SAME` + 9 条 `DIFF`（Java 侧为空串/空集合，YAML 有值） | Java 侧全部改为空值，YAML/Nacos 成为唯一事实源；9 条 `DIFF` 不再「回落 Java 默认」，改为配置缺失即启动失败 |
| 仅 Java | 引擎协议常量（澄清选项 id `OTHER`、序号选择）与 HTTP 客户端安全下限（`Math.max(timeout, 5000/3000)`） | 保留。它们不是业务口径：前者是前后端协议，后者是缺配置时的客户端下限，且真实超时已由配置必填校验兜住 |
| 仅 YAML | `semantic.trace-level`（logback 直接读取）、`error-messages`（B2 已外置）、`prompt-fragments`（B7-1）、`service-urls`、`dataset-action-codes` 等 | 保持配置唯一来源，Java 不新增副本 |

具体收敛内容：

1. **文案与业务编码清零**：`AiAgentProperties` 的模型反馈、用户答案模板、流程话术、交互词表、治理词表、错误文案、服务地址、Agent/工具/动作编码全部改为空默认；解析方法只做 trim，不再内置业务编码兜底。数值项（`default-tenant-id`、缓存 TTL、token 预算、工具/AI 超时、置信度阈值、模块展示上限、治理超时）同样去掉 Java 副本。
2. **启动期校验**：新增 `AiAgentConfigValidator`。结构性必需项（服务地址、Agent 编码、工具编码、动作词表、交互词表、治理口径、数值正数/阈值区间）缺失或越界直接拒绝启动并列出键名；纯文案段（`messages` / `feedback` / `answerTemplates` / `errorMessages`）缺失只记 error 日志，不阻断链路，同时由绑定测试断言真实 `application.yaml` 已补齐。
3. **回归闸门**：新增 `AiAgentPropertiesDefaultGuardTest`，反射遍历全部字段（含嵌套配置段），Java 侧一旦重新出现非空字符串、非零数值或非空集合即失败；闸门不维护字段名单，新增字段自动纳入。
4. **测试装配改真实配置**：新增 `AgentPropertiesFixture.fromApplicationYaml()`，单测走与启动一致的 Spring Binder 绑定真实 `application.yaml`；只有专门验证「空配置/校验失败」的用例才 `new AiAgentProperties()`。
5. **台账下降**：`AiAgentProperties` 的 118 条 `DEBT` 清零，B3 台账债务 217 → 103；`AiAgentConfigValidator` 的启动诊断文本按「运维/开发可见、键名由代码拼出」归为 `LANGUAGE_SHAPE`，不计入业务话术债务。
6. **去掉便捷构造陷阱**：删除 `TenantInterceptor(long)` 这个会用 `new AiAgentProperties()` 造空配置的构造，只保留容器注入入口。

**B7-3 提示词正文与 DTO 校验文案外置（ADV-235，2026-12-06，已完成）**

1. **意图与评测提示词**：`AgentQueryRewriteService` 删除内置系统提示词、默认用户模板、业务场景常量与候选条数常量，全部读 `ai-agent.intent.*`；`{maxCandidates}` 与代码截断共用同一配置值；缺提示词时快速失败，不再有 Java 兜底正文。`RouteEvalService` 删除评测提示词、`route-eval` / `intent-fast` 字面量与 schema 正文，改读 `ai-agent.route-eval.*` 与 `/agent/route-eval-schema.json`，模板支持 `{agents}` / `{skills}` 渲染。
2. **DTO 校验文案**：25 处中文 `message` 改为 `{validation-*}` 消息键；新增 `AiAgentValidationMessageCustomizer`（配置正文优先，标准插值仍委托默认实现）与 `ValidationMessageKeys`（反射收集键，不维护第二份清单）。
3. **启动期校验扩展**：意图提示词、候选条数、评测场景、模型别名、模板占位符、DTO 消息键全部纳入 `AiAgentConfigValidator`，缺结构性配置拒绝启动并列出键名。
4. **台账**：`DEBT` 103 → 81，`LANGUAGE_SHAPE` 80 不变，总行数 165。
5. **验证**：`api/ai-agent-service` 223 项测试 0 失败；打包成功；镜像重建后容器 healthy；空 DTO 调用返回配置中文而非消息键；Phase 0 基线 8/8 PASS（`baseline-20261206-062133.json`）；GitNexus 11 files / 18 symbols / affected 0 / risk `low`。
6. **Nacos**：发布 `intent.biz-scene`、`intent.max-candidate-options`、`route-eval.*`，提示词改用 `{maxCandidates}`；回读 12338 字符无乱码。`validation-messages` 未在 Nacos 显式维护，取基础 `application.yaml`。

### B8：治理工具关闭态（Phase 5）

范围：`task_packet.py` 支持「已关闭业务任务包」合法态（或引入 `agents/tasks/archive/`）；同时补齐本批暴露的两个 schema 缺口——跨写域单包的合法表达、`web-build` 验证命令登记。

约束：走 `standards-change-proposal`，不自行批准；`phase0_guard` 行为不变。

**执行结论（ADV-238，2026-12-06）**

1. **终态包合法化**：`status ∈ {PASS, FAIL, BLOCKED, NOT_APPLICABLE}` 时要求 `phase0.status=DONE`，不再要求 `agents/tasks/.active-task.json`；活跃包（`READY`/`RUNNING`）仍要求 `IN_PROGRESS` 与匹配的活跃指针。终态包只作交付记录，不授权写入。
2. **跨写域单包**：新增 `scope.write_by_unit`（单元 → 具体文件列表）。委派路径必须同时在 `scope.write`、必须匹配该单元 `write` 模式、必须 `cross_role=true`；`forbidden`/`protected` 优先于委派。
3. **`web-build` 登记**：`npm --prefix web run build` 进 `agents/tools/registry.json`，挂 `vue_developer`；其他单元执行报 `receiver cannot execute command`。
4. **Schema 与校验器对齐**：`agents/task-packet.schema.json` 原先把 `phase0.status` 写死 `IN_PROGRESS`、未声明 `scope.write_by_unit`，会出现「Python 放行、Schema 拒绝」。本次改为 `enum[IN_PROGRESS,DONE]` 并按包状态分支（终态 → `DONE`，其余 → `IN_PROGRESS`），声明 `write_by_unit`（对象 → 非空路径数组）且要求 `cross_role=true`，同时把 `independent_reviewer` 从全局必填收敛为 `execution_mode=FULL` 条件必填（与校验器一致）。
5. **规则进提案不进代码**：行为口径写成 DRAFT 提案 [PROP-20261206-AGENT-CLOSED-STATE-01](../../agents/ADV-78/proposals/PROP-20261206-AGENT-CLOSED-STATE-01.md)，SPEC-TASK-MANAGEMENT 正文未改，待 Bean 批准后升 1.9.0。
6. **一致性回归**：`quality/agent-system/test_task_packet.py` 新增 `SchemaConsistencyTests`，断言「校验器放行的 Phase 0 包必须同样通过 Schema」，并对终态/活跃态错配、未设 `cross_role` 的委派做双向拒绝；结构断言不依赖 `jsonschema` 安装，真校验在库缺失时跳过。
7. **验证**：`quality/agent-system` 45 项、`phase0_guard_test.py` 20 项、`phase0_guard.test.mjs` 14 项、`policy_guard.test.mjs` 6 项全部通过；`phase0_guard.mjs` 未改，终态包仍不放行写入。
8. **测试夹具去耦**：测试改为临时仓库根 + 最小合法夹具，不再依赖真实 `ADV-12-HEALTH.json` 与真实活跃指针（`phase0_guard_test.py` 的「缺活跃指针」用例同样改为隔离根，避免被真实 `.active-task.json` 干扰）；同时修正 `.agents/tools` 旧路径为 `.agent/tools`。
9. **回归卡**：本批只改治理工具、Schema 与测试，未触碰 `api/**`/`web/**`/`ops/**`，因此不触发 `mvn -pl api/ai-agent-service -am test` 与 `quality/agent-e2e/run_baseline.py`（运行期行为零变更，且当前 shell 无 `AIDEMO_INTERNAL_TOKEN`/`AGENT_USER_ID`）；如需运行期复核，按 B7 同口径补跑。
10. **基线说明**：`verify_agents.py` 剩余 9 项失败均为既有基线（5 个批准资产哈希 + SPEC-DATA-ACCESS / SPEC-UI-TABLE 相关 4 项），不在本批刷新；本批 4 个资产（`agent_core.py` / `phase0_guard_test.py` / `agents/tools/registry.json` / `agents/task-packet.schema.json`）已按 runbook 轮换哈希。

### B9：Nacos 热更新评估（独立）

现状：已实测发布后 `Refresh keys changed: []`，必须重启才生效。

范围：只做评估——引入 `@RefreshScope` 的影响面（配置类、Bean 生命周期、并发可见性）、替代方案、代价。

验收：给结论与建议，不直接改生产行为；若决定实施，另立任务。

**执行结论（ADV-239，2026-12-06）**

1. **不加 `@RefreshScope`**：当前依赖（SCA 2025.1.0.0）下 `NacosContextRefresher` 只发布 `NacosConfigRefreshEvent`，自动配置未注册消费该事件的 Bean；`NacosPropertySourceRefreshListener` 即使被注册，其查找键 `dataId,group` 与 Config Data 实际写入的 `group@dataId` 也不一致，属性源不会被替换。没有新值，`@RefreshScope` 无从生效。
2. **即使链路修好也有三个断点**：`WebMvcConfig`/`TenantInterceptor`、`RestClientConfig`、`AgentErrorMessages` 属启动期快照，不会随 properties 更新；`AiAgentConfigValidator` 只在启动期跑，热更可绕过 fail-fast；逐字段重绑存在并发可见性与一次 Run 内配置漂移。
3. **推荐分层**：结构/安全阀/协议类走「Nacos 版本化 + 滚动重启」；话术/模板/提示词走「DB 版本化内容配置 + 发布/回滚 + 缓存失效」；少量运行调参才用「白名单键 + `ConfigService` 订阅 + 校验通过后原子替换不可变快照」。
4. **证据口径**：PLAN 原记录的 `Refresh keys changed: []` 在 SCA 2025.1.0.0 的 jar 中不存在，可能来自旧版本/旧镜像；结论以当前版本代码路径为准，正式实施前按评估文档 §3.4 做一次运行期判定实验。
5. **附带发现**：`gateway/admin-gateway` 的 `@RefreshScope` 与同样 `config.import` 组合，仓库内无刷新验证用例，可能同样不生效；已登记发现池，另立任务实测。
6. **边界**：只新增评估文档并更新本计划；未改 `api/**`、`web/**`、`ops/**`、`pom.xml`，运行期行为零变更。

**实施结果（ADV-243，2026-12-06）**

1. `admin-gateway` 新增 `NacosConfigHotRefresher`：应用就绪后直接订阅 `ConfigService`，把最新 YAML 展平后用 `Binder` 重绑定 `@ConfigurationProperties`，不依赖 `@RefreshScope`。
2. **首轮复验发现回滚**：重绑定后 `NacosContextRefresher` 仍会发布一次 `RefreshEvent`（日志 `Refresh keys changed: []`），`ConfigurationPropertiesRebinder` 按 Environment 旧值重绑，约 3 秒后把新白名单覆盖回去；只在 0.5 秒内观察会误判成功。
3. **修复口径**：把本次显式变更的键展平（List → `key[0..n]`）写入 Environment 最高优先级覆盖层 `nacosHotRefreshOverrides`，只覆盖变更键、不整体压过环境变量；后续任何重绑定都读到 Nacos 最新值。
4. **端到端证据**：移除 `/api/admin/config/public` 后 5 秒、9 秒均为 401；恢复后 5 秒、9 秒均为 200，不再回滚；`admin-gateway` 全量 49 例 0 失败。
5. **配置落点**：`admin-gateway.yaml` 的 `gateway.auth.whitelist-paths` 作为 Nacos 主配置，代码内默认值仅作兜底；`aidemo.nacos-hot-refresh.data-ids` 声明订阅顺序。

### 批间固定回归卡

每批结束按同一套命令验收，结果写进执行日志：

```powershell
mvn -pl api/ai-agent-service -am test
py -3 quality/agent-e2e/run_baseline.py    # 要求 8/8 PASS
```

外加 GitNexus `detect-changes -Scope all`，HIGH/CRITICAL/UNKNOWN 必须留人工核实证据。

### 明确不在本计划内

- 多语言 / i18n 资源化（当前只有中文一种语言，`DatasetQuestionParser` 词表暂留代码）。
- 意图识别模型化（换模型属独立技术选型）。
- 前端整体改版（B4 只补语义角色声明这一处）。
- MCP 动态发现、Skill 市场等新功能。

## Phases

### Phase 0: 回归基线与防漂移闸门
**Status:** done（2026-12-05）

把现在靠人肉记忆的验收变成可重复执行的东西，后面每批都用同一把尺子。

- 参数化回归脚本 `quality/agent-e2e/run_baseline.py` + 用例 `cases.json`：问句、期望、地址全部在 JSON，脚本只做鉴权、SSE 消费、比对。
- 基线固定 8 条：12月3日异常数、指定日期登录人数与模块、上周异常数、本周按天、字段解释、非法枚举、最近 7 天、第二个数据集字段解释。
- 报告写入 `.artifacts/agent-e2e/`（已 gitignore），供后续批次 diff。

验收：`py -3 quality/agent-e2e/run_baseline.py` 一次运行输出 8 条 pass/fail；换日期只改 `cases.json`。
证据：2026-12-05 10:40 全量运行 **8/8 PASS**（`baseline-20261205-104026.json`）。
风险与已踩坑：

1. 内部鉴权过滤器只认 `X-Internal-Token`（不是身份签名头），脚本已补齐；头名在 `cases.json` 的 `internalTokenHeader` 配置。
2. 身份必须是 Redis `auth:permissions:{userId}` 里有快照、且具备 `warehouse:dataset:view` 的真实用户；`AGENT_USER_ID` 无默认值，按环境传入，避免把某环境的用户 ID 写死。
3. `AGENT_USER_ID` 缺权限时表现为「数据集清单读取失败」而不是 403，排查时先看 `ai-agent-service` 日志里的权限码。

### Phase 1: 字段语义角色声明（根因层）
**Status:** done（2026-12-05）

- `dw_dataset_field_meta` 增列 `semantic_role`（Flyway），取值集合固定：`PERSON_NAME / PERSON_ID / URI / MODULE / TIME / METRIC / DIMENSION / ENUM`。
- 数据集管理侧提供声明入口（先做内部 API + 迁移回填现有审计/异常数据集，UI 后续单独排）。
- `dataset-catalog` 返回 `semanticRole`：**声明优先，启发式兜底**，并在响应里标明该角色来自声明还是推断（`roleSource`），避免下游误以为都是权威值。
- 同步 `DICTIONARY.md`、`db-er.drawio`。

验收：对同一数据集，把某列 `semantic_role` 从 `DIMENSION` 改成 `URI`，catalog 返回随之改变且 `roleSource=DECLARED`；未声明的列仍返回推断值且 `roleSource=INFERRED`。
风险：改表需 Flyway + 字典同步；回填数据要可回滚（保留推断值作为 fallback）。

实现与证据（ADV-194）：

- `SemanticRole` 枚举承载 8 个取值与合法性校验；角色值是数据，不是 Java 里的列名判断。
- 内部声明接口 `POST /internal/dataset-field-meta/semantic-roles`（按 datasetId + fieldName 批量声明，非法角色/越界列整体 400 不落库）。
- `saveFieldMetas` 先快照已声明角色再删重建，AI 重新生成元数据不会清空人工声明；入参显式给值时才覆盖。
- V7 迁移在已运行环境实测：`flyway_schema_history_data_warehouse` 版本 7 success=1；异常日志回填 6 列、访问审计回填 6 列。
- 线上 catalog 实测：`module/http_method/request_uri/operator_id/operator_name/create_time` 返回 `DECLARED`，其余列返回 `INFERRED`。
- 单测：`SemanticRoleTest` 4 项、`InternalDatasetFieldMetaControllerTest` 5 项、`DataIntelligenceServiceImplSemanticRoleTest` 4 项、`InternalOntologyControllerTest` 13 项；`api/data-warehouse` 全模块测试 0 失败。
- ER 图结论：`docs/diagrams/db-er.drawio` 只覆盖 admin/sys_user 等表，不含任何 `dw_*` 表，本批不改；如需补数仓 ER 图另立任务。
- 字典：`DICTIONARY.md` 补 `semantic_role` 列说明，概览列数 11 → 12。

### Phase 2: Agent 改读声明（去掉列名正则）
**Status:** done（2026-12-05）

- `DatasetQuestionParser` 的 `findUserField/findUriField/findModuleField/findUserLabelField/findUserKeyField` 改为**先读 `semanticRole`**，正则降级为兜底，并在日志里区分命中来源。
- `extractUsernameFromTask` 的中文触发词迁出：触发条件交给提示词，代码只保留「从文本里取英文标识符」的机械提取。
- 补行为测试：中文列名（`操作员` / `访问地址` / `所属模块`）+ 已声明角色 → 识别成功，且**不改任何 Java 常量**。

验收：新增一个列名完全不规范的数据集（如 `col_a/col_b/col_c` 但已声明角色），Agent 的人员/路径/模块统计仍正确。
风险：老数据集未声明 → 必须保留正则兜底，否则回归；用 Phase 0 基线做对照。

实现与证据（ADV-195）：

- `findUserFields` 先按 `PERSON_ID → PERSON_NAME` 顺序取声明列；`findUriField`/`findModuleField`/`findUserLabelField`/`findUserKeyField` 同样声明优先，未声明才回落到原列名/显示名正则，存量数据集行为不变。
- `extractUsernameFromTask` 删除「角色/权限/账号/用户」中文触发词判断，只保留唯一英文标识符的机械提取；是否查账号权限由路由与提示词决定。
- 来源日志用独立 logger `dataset-semantic`，输出 `source=DECLARED|INFERRED`；级别由 `ai-agent.semantic.trace-level` 控制（默认 INFO，Nacos `ai-agent-service.yaml` 可覆盖，无需改代码）。
- 新增测试：不规范列名（`col_a/col_b/col_c/col_d`）仅靠声明即可识别；声明与正则冲突时声明优先；无中文触发词仍能提取用户名；多候选时返回空。
- 全量回归：`api/ai-agent-service` 110 项测试 0 失败；部署新镜像后 Phase 0 基线 **8/8 PASS**（`baseline-20261205-111506.json`）；运行日志实测出现 `source=DECLARED field=access_uri` 与 `source=INFERRED field=service_name`。
- GitNexus：risk `low`，changed 9，affected 0。

### Phase 3: 确定性回答文案外置
**Status:** done（ADV-196 / ADV-197 / ADV-198 + B1 ADV-199 + B2 ADV-200 + B3 ADV-201）

- 权限概览、区间按天统计、人员访问概览里的中文句式抽到配置模板（与 `ai-agent.feedback.*` 同一机制），代码只填数值与列表。
- 文案变更要有测试：改配置后输出随之变化。

验收：改一处模板文案，回答文本变化且测试通过；Java 中不再出现完整中文句子拼接。
风险：模板占位符过多会退化成新的硬编码，占位符只允许「数值 / 列表 / 已渲染子块」三类。

实现与证据（ADV-196，第一批）：

- 新增 `ai-agent.answer-templates.*`（`AiAgentProperties.AnswerTemplates`），默认值同时写在配置类与 `application.yaml`，Nacos `ai-agent-service.yaml` 可覆盖。
- 已外置：单日/区间计数结论、区间范围描述、区间按天统计（标题/表头/行/合计）、条件无法映射说明（缺字段、枚举不支持、取值无法过滤、可用字段、未生成结果、建议）。
- 编排层只调用 `tpl(模板, 键值对...)` 填运行时事实，判断分支与查询逻辑未改；未配置模板时输出与改动前一致。
- 测试：`AiAgentPropertiesBindingTest` 验证模板可从真实 YAML 绑定；`AgentOrchestratorServiceTest` 新增「覆盖 `count-answer` 后输出随之变化」。
- 回归：`api/ai-agent-service` 59 项定向测试 0 失败（全模块 111 项 0 失败）；Phase 0 基线 8/8 PASS（`baseline-20261205-112347.json`）。
- 本批未覆盖（下一批）：子专家委派提示语等剩余中文句式。

实现与证据（ADV-197，第二批）：

- 权限概览：标题、账号状态、部门、角色、角色组、权限合计、模块明细、省略提示、状态/部门/角色/角色组/明细占位、查询失败与无数据提示全部改为 `access-overview-*` 模板。
- 人员访问概览：空结果、结论、记录描述、名单分隔符与收尾、按用户模块标题、区间/单日口径、模块行、脚注、口径说明、动作范围、无动作字段说明全部改为 `users-*` 模板。
- 其余中文碎片一并外置：列表分隔符 `access-overview-list-separator`、姓名包装 `access-overview-real-name`、条件范围分隔符与包装 `users-scope-separator` / `users-scope-wrapper`、次数缺失占位 `users-unknown-count`。
- 展示上限 `access-overview-max-modules` 改为配置（默认 8）；配置成 0 或负数时按 1 处理，避免错误配置把明细全部吞掉。
- 稳定文案同步发布到 Nacos `ai-agent-service.yaml`（`ai-agent.answer-templates.*`，52 个键），本地 `application.yaml` 保留同名默认值，配置中心可覆盖。
- 生效方式实测：发布后服务端收到 `ConfigChangeNotifyRequest`，但日志为 `Refresh keys changed: []`，运行中不生效；重启容器后回答出现临时标记 `NACOS-MARKER`，证明启动时按 Nacos 取值。结论：文案属稳定配置，改后需重启生效（已记入发现池）。
- 测试：`AgentOrchestratorServiceTest` 覆盖模板覆盖生效、上限截断（2/3 模块）、上限误配为 0、条件范围包装；`AiAgentPropertiesBindingTest` 覆盖新增键从真实 YAML 绑定。
- 回归：`api/ai-agent-service` 61 项定向测试 0 失败（全模块 114 项 0 失败）；部署新镜像后 Phase 0 基线 8/8 PASS（`baseline-20261205-113808.json`）。

### Phase 4: 本体能力补全（先审计后补齐）
**Status:** pending

- 审计：枚举 `ont_class / ont_action / ont_binding` 与 Agent 实际用到的工具，输出覆盖矩阵——每个本体类是否具备「发现 → 预览 → 动作」三段，权限与审计口径是否一致。
- 按矩阵补齐缺口（预期缺口：非数据集类的 catalog 动作、动作级字段校验、跨类关系查询）。
- 审计结论先给 Bean 确认再动代码，避免补出一堆没人用的动作。

验收：矩阵中每个在用本体类三段齐全；新增动作走统一权限/审计/脱敏链路并有测试。
风险：本体改动影响面大，必须逐动作做 impact 复核。

### Phase 5: 提示词整合与治理 schema 收口
**Status:** done（提示词 B7 / 治理 schema B8；规范正文待批准）

- 提示词单一事实源审计：V9–V24 累积的段落做一次去重与冲突检查，输出「段落 → 归属版本」清单。
- `task_packet.py` 补「已关闭业务任务包」合法态（或引入 `agents/tasks/archive/`），走 `standards-change-proposal`，不自行批准。→ 已实现（B8 / ADV-238），提案 DRAFT 待批准。

验收：提示词无重复段落（人工评审 + 段落清单）；治理工具能表达关闭态且 `phase0_guard` 行为不变。
风险：提示词重排会改变模型行为，必须用 Phase 0 基线全量回归。

## 防漂移纪律（每批必须遵守）

1. 开工前读本文，确认当前 Phase；结束前更新 `**Status:**` 与执行日志。
2. 每批对应一个 Jira 执行任务（ADV-xxx），任务包 `scope.write` 只覆盖本批文件；`agents/tasks/.active-task.json` 指向本批。
3. 每批结束跑 Phase 0 基线全量 8 条，结果贴进执行日志；不通过不进下一批。
4. 批内发现的新问题只写进「发现池」，**不在本批修**，避免范围膨胀。
5. 每批结束提交 + 推送 + Jira 流转，批次之间可回滚。
6. 任何新增字面量（业务列名、业务术语、Agent 编码）都要在评审时指出归属，指不出就退回。
7. 每批新增配置键必须同时更新三处：配置类默认值、`application.yaml` 兜底、Nacos 发布清单。缺一视为未完成。
8. 每批收口用 `rg` 统计 Java 中文字面量数量并与上批对比；数量上升必须有逐条归属说明。

## 发现池（不在当前批处理）

| 发现 | 来源 | 去向 |
| --- | --- | --- |
| 用户名/路径/模块字段识别仍靠正则 | ADV-193 收尾 | Phase 2 已改为声明优先、正则兜底（ADV-195） |
| `DatasetQuestionParser` 意图词表为代码常量 | ADV-193 收尾 | 暂留（跨业务通用），Phase 5 复核 |
| 确定性回答文案未抽消息目录 | ADV-193 收尾 | Phase 3 已外置计数/按天统计/条件无法映射（ADV-196）与权限概览/人员访问概览（ADV-197）；子专家委派提示语待下一批 |
| `task_packet.py` 无关闭态 | ADV-193 收口 | Phase 5 |
| 基线依赖真实用户权限快照（Redis），非代码问题 | Phase 0 执行 | 已写入 `quality/agent-e2e/README.md`，属环境约束 |
| `AiAgentProperties` 未加 `@RefreshScope`，Nacos 改动需重启才生效 | Phase 0 核实 | Phase 3 实测确认：发布后日志 `Refresh keys changed: []`，重启才生效；热更新机制待独立批次评估 |
| 基线用例把会随当日数据增长的合计写死（本周按天=42） | Phase 1 收口复跑 | 已改为 `sumCheck` 明细求和自洽；后续新增用例沿用该约束 |
| `db-er.drawio` 只覆盖 admin/sys_user，不含任何 `dw_*` 表 | Phase 1 核实 | 数仓 ER 图补齐另立任务，不在本计划内顺手做 |
| ~~澄清选项标签与取消/继续识别词仍硬编码~~ | Phase 3 第三批审计 | 已解决：B1（ADV-199）外置为 `ai-agent.interaction.*`，前端改消费后端下发文案与 token |
| 接口层中文错误文案重复（`运行记录不存在` 5 处等） | Phase 3 第三批审计 | B2 |
| ~~中文串清理靠人肉 `rg`，无机器闸门，易回潮~~ | Phase 3 第三批审计 | 已解决：B3（ADV-201）新增 307 条台账 + 审计测试，新增未登记字面量直接失败 |
| ~~配置类默认值与 YAML/Nacos 重复（`AiAgentProperties` 120 条中文默认值）~~ | B3 台账 | 已解决：B7-2（ADV-234）改空默认 + `AiAgentConfigValidator` 启动期校验 + `AiAgentPropertiesDefaultGuardTest` 回归闸门；台账债务 217→103 |
| ~~DTO 参数校验文案写死（28 条 `@NotNull(message=...)`）~~ | B3 台账 | 已解决：B7-3（ADV-235）改 `{validation-*}` 消息键，正文由 `ai-agent.validation-messages` 提供 |
| ~~提示词正文写在 Java（`AgentQueryRewriteService` / `RouteEvalService` / 编排层提示片段）~~ | B3 台账 | 已解决：编排层通用片段由 B7-1（ADV-233）改 `ai-agent.prompt-fragments`；意图/评测提示词由 B7-3（ADV-235）改 `ai-agent.intent.*` / `ai-agent.route-eval.*` |
| ~~`semantic_role` 只有内部 API，业务方无声明入口~~ | Phase 1 收尾核实 | 已解决：B4（ADV-202）新增租户批量声明接口与数据集管理页语义角色列 |
| ~~本体类能力覆盖未成矩阵，缺口靠猜~~ | Phase 4 前置 | 已解决：B5（ADV-203）产出 18 类三段链路矩阵与 17 项缺口清单 |
| ~~漂移检查对 TOOL 动作只验服务名白名单，不验 `endpoint_path` / 参数映射 / 目标注册~~ | B5 审计 | 已解决：B6-1（ADV-209）`ActionDriftRules` 校验端点/占位符/参数映射/必填槽位/HTTP 方法；`target_code` 注册行一致性由 B6-4（ADV-230）`governance-report` 覆盖 |
| V19 停用 40 个直连业务工具属设计；工具层的权限/风险/审计元数据随之退出，治理面只剩 `ont_action` | B5 审计 | 已定论：B6-1（ADV-209）确认 `ont_action` 为业务动作唯一治理面；B6-4（ADV-230）补记：工具表保留的只是「可追溯注册行」，风险/权限由 `governance-align` 单向对齐到动作，不作为第二治理面 |
| ~~`dw_ai_dataset_catalog` 是唯一没有注册行的 `target_code`（V19 只 UPDATE 不 DELETE）~~ | B5 审计 | 已解决：B6-4（ADV-230）V28 补停用注册行；此后缺失行由 `governance-align` 按动作端点动态补占位 |
| ~~Skill 把业务 400 当成功，Run 报 `COMPLETED`~~ | B5 审计（运行 `387479419133886464`） | 已解决：B6-2a（ADV-205）业务错误计入步骤失败，Run 不再报 `COMPLETED` |
| ~~`required_slots` 无运行时校验~~ | B5 审计 | 已解决：B6-2b（ADV-207）`ActionSlotResolver` 分派前校验，TOOL/SKILL 共用，缺参 400 |
| ~~6 个无动作类对 Agent 不可见；`listActions` 不过滤 `enabled`~~ | B5 审计 | 已解决：B6-3（ADV-211）新增 `/classes/catalog` 与 `/actions/available`；ADV-212 注册 `ontology_list_classes` 工具并按绑定事实补齐 |
| ~~动作与工具的风险等级/权限码口径不一致（8 处 HIGH→MEDIUM、`kb_wiki_lookup` 权限为空）~~ | B5 审计 | 已解决：B6-4（ADV-230）V28 修数 + `governance-report/align` 数据驱动比对，库内差异 0 |
| ~~三个日志类 `ip` 无脱敏~~；~~`approval_status` 全 `DRAFT` 但无门禁~~ | B5 审计 | 均已解决：B6-5（ADV-231）通用 `IP` 规则 + V8 绑定；B6-6（ADV-236）审批门禁 + V9 存量登记 |
| 6 个 Skill 的 `instructions_md` 含 `BEL`/`CR` 控制字符与字面 `\n`，且引用不存在/停用工具 | B5 审计 | B6-7 |
| `AgentRunMetric` / `AgentStepAudit` 属性为 0；135 个属性无一个 METRIC | B5 审计 | B6-8 |
| 任务包 schema 是单接收方模型：一个 `ADV-xxx` 跨 `api/**` + `web/**` 时必须拆成 `ADV-xxx` / `ADV-xxx-WEB` 两个包，否则 `write outside receiver ownership` | ADV-199 执行 | B8（与关闭态一并走规范提案） |
| `agents/tools/registry.json` 没有「前端构建」命令（`vue_developer` 只有 lint/e2e/gitnexus），构建验证无法登记为 verify | ADV-199 执行 | B8（补 `web-build` 命令定义，避免构建只能口头声明） |
| `api/data-warehouse` 接口错误文案仍是字面量（B4 新增 3 条：字段归属、非法角色、非创建者） | B4 执行 | 数仓模块未接入 `ai-agent.error-messages` 体系；独立批次评估，不在 B4 外置 |
| 语义角色下拉的 8 个角色中文标签在前端硬编码 | B4 执行 | 属固定领域枚举，暂留代码；若角色枚举再扩，改由后端下发选项 |
| `gateway/admin-gateway` 的 `@RefreshScope` 与 config-import 组合无刷新验证用例，可能同样不生效 | B9 评估 | 另立任务按 B9 文档 §3.4 实测；确认前不作为「已跑通热更新」范例 |
| SCA 2025.1.0.0 的 `NacosConfigRefreshEvent` 无自动注册消费者，且 `NacosPropertySourceRefreshListener` 查找键 `dataId,group` 与 Config Data 的 `group@dataId` 不一致，config-import 热更新链路断裂 | B9 评估 | 需上游确认/升级；本仓库短期按「重启发布 / DB 内容配置 / 订阅+原子替换」分层，不依赖该链路 |

## 执行日志

| 日期 | 批次 | 结果 | 证据 |
| --- | --- | --- | --- |
| 2026-12-05 | 计划建立 | 本文档创建，E1–E6 证据已核实 | 本文件 |
| 2026-12-05 | Phase 0 基线 | 脚本 + 8 条用例入库，全量 8/8 PASS；补 Nacos 归属与迁移清单 | `quality/agent-e2e/`、`.artifacts/agent-e2e/baseline-20261205-104026.json` |
| 2026-12-05 | 基线用例去硬编码 | 「本周按天」不再写死合计 42，改为 cases.json 声明正则 + 脚本做明细求和比对；当日新增日志不再误报 | `0796f55`、`.artifacts/agent-e2e/baseline-20261205-105827.json`（8/8） |
| 2026-12-05 | Phase 1 语义角色（ADV-194） | V7 加列并回填日志数据集；catalog 返回 DECLARED/INFERRED；新增声明接口与 4 项保留测试；data-warehouse 全模块测试 0 失败 | `e5f88c3`、Flyway v7 success=1 |
| 2026-12-05 | Phase 1 收口基线 | 部署新镜像后全量 8/8 PASS | `.artifacts/agent-e2e/baseline-20261205-105827.json` |
| 2026-12-05 | Phase 2 声明优先（ADV-195） | 人员/路径/模块字段先读 semanticRole；用户名提取去掉中文触发词；来源日志可配置级别 | `baseline-20261205-111506.json`（8/8）、`api/ai-agent-service` 110 项测试 0 失败 |
| 2026-12-05 | Phase 3 第一批文案外置（ADV-196） | 新增 `answer-templates`，计数/按天统计/条件无法映射改读配置；判断分支未动，未配置时输出不变 | `api/ai-agent-service` 59 项定向测试 0 失败、`baseline-20261205-112347.json`（8/8） |
| 2026-12-05 | Phase 3 第二批文案外置（ADV-197） | 权限概览与人员访问概览改读配置模板，模块上限可配；稳定文案同步 Nacos `ai-agent-service.yaml` | `api/ai-agent-service` 61 项定向测试 / 全模块 114 项 0 失败、`baseline-20261205-113808.json`（8/8） |
| 2026-12-05 | Phase 3 第三批文案外置（ADV-198） | 新增 `ai-agent.messages.*`（取消/澄清/委派失败/数据集不可用/超时/占位符/条件无法映射/数量不可确认/步数上限/熔断原因/审批拒绝）；未授权工具提示入 `feedback`，人员访问区间入 `answer-templates`；代码只填运行时事实 | `api/ai-agent-service` 120 项测试 0 失败、`baseline-20261205-120242.json`（8/8）、GitNexus risk `low` changed 8 affected 0 |
| 2026-12-05 | Phase 3 B1 交互词表外置（ADV-199） | 新增 `ai-agent.interaction.*`（确认/取消识别词、确认卡文案与回传 token、澄清兜底项文案/别名/前缀）；前端确认卡只消费后端字段；发布 Nacos 并重启生效 | `api/ai-agent-service` 123 项 + `common` 69 项测试 0 失败、`@web/agent` 构建通过、`baseline-20261205-121623.json`（8/8）、GitNexus risk `critical` 已人工核实调用面 |
| 2026-12-05 | Phase 3 B2 接口错误文案外置（ADV-200） | 新增 `ai-agent.error-messages.*`（52 键）与 `AgentErrorMessages`/`TemplateRenderer`；错误码不变，Java 侧中文默认值清零；发布 Nacos 并重启生效 | `api/ai-agent-service` 129 项 + `common` 69 项测试 0 失败、`baseline-20261205-124347.json`（8/8）、GitNexus risk `low` changed 27 affected 0 |
| 2026-12-05 | Phase 3 B3 字面量审计闸门（ADV-201） | 扫描器 + 归属策略 + 307 条台账 + 5 项审计测试；日志/接口文档/审计元数据自动放行，业务话术只能登记为 `DEBT(B7)`；新增未登记字面量、失效条目、计数漂移均失败 | `api/ai-agent-service` 134 项 + `common` 69 项 = 203 项测试 0 失败、`baseline-20261205-125345.json`（8/8）、GitNexus changed 0 affected 0 risk `low` |
| 2026-12-05 | Phase 1 B4 语义角色声明 UI（ADV-202） | 字段接口返回 `semanticRole`/`roleSource`，推断逻辑收敛到 `SemanticRoleResolver`；新增租户批量声明/清除接口（写权限 + 字段归属 + 角色取值全量校验后落库，声明后失效 `dw:fields`）；数据集管理页新增语义角色列与保存 | `api/data-warehouse` 49 套件/402 项测试 0 失败、`@web/data-warehouse` 构建通过 + ESLint 0 error、`baseline-20261205-133138.json`（8/8，部署新镜像后）、GitNexus 12 files/53 symbols/affected 22/risk `critical` 已人工核实 |
| 2026-12-05 | Phase 4 B5 本体能力矩阵（ADV-203） | 只审计不改码：18 个在用类 × 属性/关系/数据绑定/知识绑定/动作全量矩阵，发现 12/18、预览 18/18、动作 12/18；核对 43 个动作与 47 个工具的注册/启用/权限/风险一致性，运行态复现 Skill 误报；产出 17 项缺口（G1–G17）与 8 个 B6 子批建议 | [B5 矩阵](./B5-ontology-capability-matrix-20261205.md)、只读 SQL 与 `ai_agent_step` 运行记录；写域仅本文档与矩阵文档 |
| 2026-12-05 | Phase 4 B6-2a Skill 执行语义（ADV-205） | 去掉「未指定工具就轮询全部 READ 工具」与「同一份参数灌给所有工具」；参数按工具 schema 裁剪；下游业务错误计入步骤失败，Run 不再误报 `COMPLETED` | `ca82ba6`、`api/ai-agent-service` 148 项 + `common` 69 项 0 失败、`baseline-20261205-142117.json`（8/8）、GitNexus risk `low` |
| 2026-12-05 | Phase 4 B6-2b 动作必填槽校验（ADV-207） | 新增 `ActionSlotResolver`（`param_mapping_json` 双层命名 + `required_slots` 分派前校验 + 空值判定）；`objectIds` 只映射对象身份参数；TOOL/SKILL 共用；缺参 400 走消息键 `ontology.messages.action-required-slots-missing`，本地兜底 + Nacos `ontology-service.yaml` | `api/ontology-service` 28 项 + `common` 69 项 0 失败、`baseline-20261205-144141.json`（8/8）、镜像 `ai-v2/ontology-service:local` 重建并 healthy、GitNexus 6 files/18 symbols/affected 0/risk `low` |
| 2026-12-05 | Phase 4 B6-1 动作漂移结构校验（ADV-209） | 新增 `ActionDriftRules`（TOOL：服务基址/端点路径/占位符来源/参数映射/必填槽位/HTTP 方法；SKILL：目标编码/启用状态）；多原因一次列全；文案走 `ontology.messages.action-drift-*`，本地兜底 + Nacos `ontology-service.yaml` 发布回读；写清 V19 后 `ont_action` 为业务动作唯一治理面 | `api/ontology-service` 48 项 + `common` 69 项 0 失败、`baseline-20261205-151001.json`（8/8）、镜像 `ai-v2/ontology-service:local` 重建并 healthy、运行时 drift-check 65 项全 `SYNCED`、GitNexus 8 files / 46 symbols / affected 0 / risk `low` |
| 2026-12-05 | Phase 4 B6-4 治理元数据对齐（ADV-230） | 新增 `governance-report` / `governance-align` 数据驱动比对与单向对齐；V28 一次性修数；`ont_action` 为业务动作唯一治理面 | `70a13e6`、`api/ai-agent-service` 197 项测试 0 失败、库内差异 0、GitNexus 11 files / 13 symbols / affected 0 / risk `low` |
| 2026-12-05 | Phase 4 B6-5 IP 脱敏与连带缺陷（ADV-231） | 通用 `IP` 规则编码 + V8 绑定配置；雪花 ID 防误判统一实现；动作结果按数据集标识跨类匹配脱敏；动作编码透明转发；访问模块不再把 IP/URL 当模块 | `api/ai-agent-service` 198 项 + `gateway/admin-gateway` 37 项 + `common` 73 项 + `api/ontology-service` 62 项 + `api/ai-gateway-service` 20 项测试 0 失败；GitNexus 13 files / 19 symbols / affected 0 / risk `low`；运行 `387623352635752448`、`387623298143354880` |
| 2026-12-05 | Phase 5 B7-1 提示词单一事实源（ADV-233） | 通用规则改 `ai-agent.prompt-fragments`（`text` + `when-tools`），`AgentPromptComposer` 按实际可用工具追加、已存在不重复；V29 幂等迁移清库内重复段/断号/示例用户名，空库重放同步 | `api/ai-agent-service` 207 项测试 0 失败；Flyway v29 success=1；Nacos 发布回读与合并文件逐字一致；库内重复段计数 0；`baseline-20261206-002100.json`（8/8） |
| 2026-12-06 | Phase 5 B7-2 配置默认值收敛（ADV-234） | `AiAgentProperties` 文案/业务编码/服务地址/词表/数值默认全部清零，YAML/Nacos 成唯一事实源；新增 `AiAgentConfigValidator` 启动期校验（结构缺失/越界拒启，文案缺失仅告警）；`AiAgentPropertiesDefaultGuardTest` 反射闸门；单测改绑定真实 `application.yaml`；删除 `TenantInterceptor(long)` 空配置构造 | `api/ai-agent-service` 211 项测试 0 失败、`baseline-20261206-055631.json`（8/8，部署新镜像后）、镜像 `ai-v2/ai-agent-service:local` 重建并 healthy、GitNexus changed 23 affected 1229 risk `critical` 已人工核实（配置类注入面，索引将同名内部类与跨模块通用方法放大） |
| 2026-12-06 | Phase 5 B7-3 提示词正文与 DTO 校验文案外置（ADV-235） | `AgentQueryRewriteService` / `RouteEvalService` 提示词、业务场景、模型别名、schema 正文全部改 `ai-agent.intent.*` / `ai-agent.route-eval.*`；25 处 DTO 校验中文改 `{validation-*}` 消息键，新增 `AiAgentValidationMessageCustomizer` + `ValidationMessageKeys` 反射收集；启动校验覆盖新增配置 | `0103e0e`、`api/ai-agent-service` 223 项测试 0 失败、`baseline-20261206-062133.json`（8/8）、台账 DEBT 103→81、镜像重建 healthy、GitNexus 11 files/18 symbols/affected 0/risk `low`、Nacos 回读无乱码 |
| 2026-12-06 | Phase 4 B6-6 本体审批门禁（ADV-236） | `approval_status` 参与语义上下文/预览/动作分派/发现目录判定；允许状态、初始状态、可流转状态与文案全部配置化（Nacos 权威 + 本地兜底）；门禁缺失 fail-closed；`classes/update` 非法状态 400 并失效缓存；V9 幂等登记存量 18 个在用类为 `APPROVED`；修复 `OntClassMapper.xml` update 漏写审批字段 | `api/ontology-service` 74 项 + `common` 73 项测试 0 失败、`baseline-20261206-065458.json`（8/8）、镜像 `ai-v2/ontology-service:local` 重建 healthy、运行时 APPROVED/DRAFT/非法状态三态验证、GitNexus 13 files/18 symbols/affected 0/risk `low`、Nacos 回读 UTF-8 一致 |
| 2026-12-06 | Phase 4 B6-8 属性/指标补全（ADV-237） | V10 给 `AgentRunMetric` 补 16 属性 + 4 指标、`AgentStepAudit` 补 15 属性 + 3 指标；属性编码对齐数据绑定物理列，`metric_formula` 只取数据集 `recommendedMetrics`；SKILL 动作新增「技能存在 / `PUBLISHED` / 绑定分派工具」三项治理校验，分派工具编码走 `ai-agent.tool-governance.skill-dispatch-tool`；新增 `ontology-metrics` 提示词片段说明口径与物理字段的区别 | `api/ontology-service` 74 项 + `api/ai-agent-service` 229 项 + `common` 73 项测试 0 失败、`baseline-20261206-073343.json`（8/8）、真实库 16+4 / 15+3 且 V10 success、`semantic-context` 16/4 与 15/3、`governance-report` 43 动作 0 发现、镜像重建 healthy、GitNexus 6 files/8 symbols/affected 0/risk `low` |
| 2026-12-06 | Phase 5 B8 治理工具关闭态（ADV-238） | 终态任务包（PASS/FAIL/BLOCKED/NOT_APPLICABLE）配 `phase0.status=DONE`、不再依赖活跃指针；新增 `scope.write_by_unit` 跨写域单包表达（须在 `scope.write`、须匹配单元写域、须 `cross_role=true`，forbidden/protected 优先）；`web-build` 登记并挂 `vue_developer`；JSON Schema 同步（`phase0.status` 双态分支、`write_by_unit` 声明、`independent_reviewer` 收敛为 FULL 条件必填）+ Schema/校验器一致性回归；行为规则写 DRAFT 提案，规范正文未改 | `quality/agent-system` 45 项 + `phase0_guard_test.py` 20 项 + `phase0_guard.test.mjs` 14 项 + `policy_guard.test.mjs` 6 项通过、`task_packet.py agents/tasks/ADV-238.json` PASS、4 个批准资产哈希轮换、`verify_agents.py` 仅剩 9 项既有基线失败；未改运行期代码，回归卡本批不触发 |
| 2026-12-06 | 独立 B9 Nacos 热更新评估（ADV-239） | 结论：不加 `@RefreshScope`——当前 SCA 2025.1.0.0 的 `NacosConfigRefreshEvent` 无自动消费者、属性源键名不一致，刷新链路断裂；即使修好，启动期快照 Bean、启动期校验与并发可见性仍会半更新。推荐结构配置重启发布、话术/提示词 DB 版本化、少量调参订阅+校验+原子替换；gateway 同类 `@RefreshScope` 登记待实测 | [B9 评估](./B9-nacos-hot-refresh-evaluation-20261206.md)、`task_packet.py agents/tasks/ADV-239.json` PASS；未改运行期代码，未跑 mvn/Phase 0 基线 |
