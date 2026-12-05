package com.aidemo.api.agent.config;

import com.aidemo.api.agent.service.ActionTokenPolicy;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * ai-agent-service 运行时配置属性。
 */
@Data
@Component
@ConfigurationProperties(prefix = "ai-agent")
@SuppressWarnings("java:S9438")
public class AiAgentProperties {

    private long defaultTenantId = 1L;
    /** 模型推理网关地址（AiGatewayClient 专用；工具目标服务地址见 {@link #serviceUrls}）。 */
    private String aiGatewayUrl = "http://ai-gateway-service:8093";
    /**
     * 工具目标服务编码 -> 基址。
     *
     * <p>工具注册表里的 {@code target_service} 只能命中这里配置的服务：新增服务、切换端口
     * 只改配置，不在执行器里加分支。缺省值覆盖当前全部可路由服务，Nacos 可逐项覆盖。
     */
    private Map<String, String> serviceUrls = new LinkedHashMap<>();
    /**
     * 允许注册的工具目标服务白名单（与 {@link #serviceUrls} 的键保持一致即可路由）。
     */
    private List<String> allowedToolServices = new ArrayList<>();
    /**
     * 系统内置工具编码：页面不可编辑，随版本由数据库迁移维护。
     */
    private List<String> builtinToolCodes = new ArrayList<>();
    /**
     * 允许本地缓存的工具编码（只读发现类）。缓存键含租户，本体变更事件按租户失效。
     */
    private List<String> cacheableToolCodes = new ArrayList<>();
    /** 工具响应本地缓存 TTL（毫秒）。 */
    private long toolCacheTtlMs = 60_000L;
    private int tokenBudgetPerRun = 32000;
    private int toolTimeoutMs = 15000;
    /** AI 推理读超时（毫秒）：模型生成耗时常超过工具超时，必须独立配置 */
    private int aiChatTimeoutMs = 60000;
    /**
     * 兼容键：单一意图判定模型别名。
     *
     * <p>新配置请使用 {@link Intent#getRewriteModelAliases()}（支持降级链）。这里默认留空，
     * 由 {@code application.yaml} / Nacos 提供本地兜底，Java 不再内置模型别名。
     */
    private String rewriteModelAlias = "";
    private double rewriteConfidenceThreshold = 0.7;
    /**
     * 前置意图判定（{@code AgentQueryRewriteService}）配置。
     *
     * <p>提示词、问候语快捷路径与模型别名链都属于会随环境变化的事实：换模型、改口径、
     * 调词表只改配置，不动代码。
     */
    private Intent intent = new Intent();
    /**
     * 业务动作词 -> 访问路径片段。用于「今天多少人登录过」这类需要把中文动作词
     * 落到 URI 上的场景。字典放配置而不是代码：接入新的业务域时只改配置，
     * 不必改编排逻辑。
     *
     * <p>用列表而不是 Map 承载：Spring Boot 的属性名只允许 ASCII，
     * 以中文为 Map key 时绑定会退化成标量并导致服务启动失败。
     */
    private List<ActionUriToken> actionUriTokens = new ArrayList<>();
    /**
     * 能力 -> 专职 Agent 的路由表。代码只识别问句能力（字段解释 / 人员访问明细），
     * 由谁承接由配置决定：新增领域只改配置，不改编排分支。
     */
    private List<CapabilityRoute> capabilityRoutes = new ArrayList<>();
    /**
     * 主管层不可直接调用的工具编码：能力边界配置，不是提示词内容。
     * 具体「这类问题该委派给谁」写在 Agent 的 system_prompt 里，避免两处事实源漂移。
     */
    private List<String> supervisorBlockedTools = new ArrayList<>();
    /**
     * 数仓（数据集）专家的 Agent 编码。
     *
     * <p>编排层需要据此判断「取数 SOP 常驻、数据集参数校验、人员访问确定性渲染」是否生效，
     * 但「哪个 Agent 是数仓专家」属于部署事实而不是编排逻辑，放配置避免代码里再出现承接编码。
     */
    private String datasetSpecialistCode = "dw-data-specialist";
    /** 账号/权限/访问概览类能力的承接专家编码（配置项，代码不写死）。 */
    private String userAccessSpecialistCode = "admin-ops-specialist";
    /** 允许直接调用统一动作入口的领域专家编码（能力边界，配置项）。 */
    private List<String> ontologyDispatchSpecialistCodes =
            new ArrayList<>(List.of("dw-data-specialist", "admin-ops-specialist", "kb-qa-specialist"));
    /**
     * 统一本体动作入口的工具编码。
     *
     * <p>编排层需要识别「这一次调用是不是统一动作入口」，但编码本身是工具注册表里的数据，
     * 属于部署事实而不是编排逻辑：改编码只改配置，不在 Java 分支里写死。
     */
    private String ontologyDispatchToolCode = "ontology_action_dispatch";
    /**
     * 本体对象预览工具编码：缺少 {@code classCode} 时的反馈分支按它识别。
     */
    private String ontologyPreviewToolCode = "ontology_preview_objects";
    /**
     * 数仓专家可用的本体工具编码集合（含统一动作入口）。
     *
     * <p>这是「数仓专家能力边界」的配置声明：新增只读本体工具只改配置，
     * 不改子专家工具过滤分支。
     */
    private List<String> datasetOntologyToolCodes = new ArrayList<>(List.of(
            "ontology_resolve_context", "ontology_list_actions", "ontology_preview_objects",
            "ontology_action_dry_run", "ontology_action_dispatch"));
    /**
     * 数据集动作编码词表（数据侧事实）。
     *
     * <p>动作编码由本体中枢定义、随动作目录演进；编排层只按这份配置识别
     * 「哪些是只读动作」「哪些必须带 datasetId」「哪个是目录/查询/推荐动作」。
     * 新增或改名动作只改配置，不在 Java 分支里写死编码。
     */
    private DatasetActionCodes datasetActionCodes = new DatasetActionCodes();
    /**
     * 编排层回灌给模型的反馈文案模板（工具拒绝、死循环熔断、参数校验、校验信号）。
     *
     * <p>这些文案会直接进入模型上下文，措辞本身就是行为契约的一部分；放配置而不是散落在
     * Java 分支里，改口径不必重新编译，也便于逐条评审。模板占位符形如 {@code {tool}}、
     * {@code {times}}，由编排层填充运行时事实。
     */
    private ModelFeedback feedback = new ModelFeedback();
    /**
     * 确定性回答（用户可见）的文案模板。代码只负责填运行时事实，措辞放配置：
     * 调整口径不必改代码，Nacos {@code ai-agent-service.yaml} 可覆盖。
     *
     * <p>与 {@link ModelFeedback} 的区别：feedback 面向模型上下文，这里面向最终用户答案。
     */
    private AnswerTemplates answerTemplates = new AnswerTemplates();
    /**
     * 对话链路里用户可见的固定话术（取消、澄清、失败、熔断、审批）。
     *
     * <p>与 {@link AnswerTemplates} 的区别：answerTemplates 描述「基于数据的回答」，
     * 这里描述「系统在流程节点的提示」。两者都只允许填运行时事实，措辞由配置决定。
     */
    private Messages messages = new Messages();
    /**
     * 澄清/确认交互词表（用户可见）。
     *
     * <p>这些词同时承担两个职责：一是回给前端的展示文案，二是判定用户输入的识别词。
     * 两个职责共用一个事实源，改配置即两端同时生效，避免「后端认一个词、前端发另一个词」。
     * 选项 id（{@code OTHER}）与序号选择（1/2/3）属引擎协议，留在代码。
     */
    private Interaction interaction = new Interaction();
    /**
     * 接口层错误文案（{@code BusinessException} 的 message）。
     *
     * <p>错误码是接口契约，留在代码里由调用点显式给出；措辞是配置。同一语义只允许一个键，
     * 避免同一个「运行记录不存在」在五个分支里各写一遍、改口径时漏改。
     */
    private ErrorMessages errorMessages = new ErrorMessages();
    /**
     * 通用提示词片段：按 Agent 实际绑定的工具在运行时追加，替代「往每条提示词里复制同一段规则」。
     *
     * <p>背景：同一条能力约束（如「不确定本体类编码时先列本体类」）曾被多个版本迁移用
     * {@code CONCAT} 追加到多个 Agent，结果同一条规则在库里出现多份，编号错乱且改一处不会同步。
     * 这里把「规则正文」收敛成一份配置，把「谁需要这条规则」表达为工具绑定条件：
     * 绑定了 {@code when-tools} 里全部工具的 Agent 才追加，换专家、加专家都只改绑定事实。
     *
     * <p>片段正文不写编号：不同 Agent 的提示词结构不同，编号由各 Agent 自己维护。
     */
    private Map<String, PromptFragment> promptFragments = new LinkedHashMap<>();

    /**
     * 治理一致性检查的比对口径。
     *
     * <p>本体动作与工具注册表是两套词表：动作侧用 {@code LOW/MEDIUM/HIGH}，工具侧用
     * {@code READ/MEDIUM/HIGH}。两者含义相同但字面不同，裸比较会产生大量假差异。
     * 这里用配置声明等价关系（默认 {@code LOW -> READ}），换词表只改配置。
     *
     * <p>{@code actionCatalogPath} 是动作目录的读取路径，默认取本体中枢的全量动作接口；
     * 换成别的治理接口时只改配置。
     */
    private Governance toolGovernance = new Governance();

    /** 单条「动作词 -> 路径片段」映射，字段名必须是 ASCII。 */
    @Data
    public static class ActionUriToken {
        private String token;
        private String uri;
        /** 动作过滤命中 0 条时的口径策略，见 {@link ActionTokenPolicy} */
        private String fallbackWhenEmpty;
        /** 回退口径的用户可读说明 */
        private String disclosure;
    }

    /** 单条能力路由：capability 是代码识别的通用能力名，agentCode 是承接它的专职 Agent。 */
    @Data
    public static class CapabilityRoute {
        private String capability;
        private String agentCode;
    }

    /**
     * 一条通用提示词片段。
     *
     * <p>{@code text} 是规则正文；{@code whenTools} 是追加条件——只有同时绑定了这些工具的
     * Agent 才会看到这段规则。{@code whenTools} 留空表示无条件追加，仅用于全局约束。
     */
    @Data
    public static class PromptFragment {
        private String text = "";
        private List<String> whenTools = new ArrayList<>();
    }

    /**
     * 数据集动作编码词表。
     *
     * <p>默认值与历史行为一致；换动作编码只改配置。{@code readOnly} 是数仓专家可执行的动作白名单，
     * {@code requireDatasetId} 是「执行前必须带 datasetId」的动作（不含 {@link #query}，
     * 查询动作有自己的缺参提示文案），{@code legacyDirect} 是 V19 前的直连工具编码。
     */
    @Data
    public static class DatasetActionCodes {
        /** 数据集认知目录动作：一次返回摘要、推荐维度指标与字段语义 */
        private String catalog = "dw_dataset_catalog";
        /** 数据集列表动作 */
        private String list = "dw_dataset_list";
        /** 字段/维度指标推荐动作 */
        private String recommend = "dw_dataset_recommend";
        /** 聚合查询动作 */
        private String query = "dw_dataset_query";
        /** 数仓专家允许执行的只读动作白名单 */
        private List<String> readOnly = new ArrayList<>(List.of(
                "dw_dataset_list", "dw_dataset_fields", "dw_dataset_digest",
                "dw_dataset_schema", "dw_dataset_recommend", "dw_dataset_query",
                "dw_dataset_catalog"));
        /** 执行前必须带 datasetId 的动作（不含 query） */
        private List<String> requireDatasetId = new ArrayList<>(List.of(
                "dw_dataset_fields", "dw_dataset_digest", "dw_dataset_schema",
                "dw_dataset_recommend"));
        /** V19 前的直连数据集工具编码（保留兼容校验，已停用） */
        private List<String> legacyDirect = new ArrayList<>(List.of(
                "dw_ai_query", "dw_ai_recommend", "dw_ai_schema", "dw_ai_digest"));
    }

    /**
     * 前置意图判定配置。
     *
     * <p>所有字段默认留空：空问候语集合表示完全交给模型判定，空模型别名链表示未配置
     * （编排层会跳过模型并回退原始问句，而不是抛错阻断主流程）。
     */
    @Data
    public static class Intent {
        /**
         * 无历史单轮可直接短路为闲聊的问候语。
         *
         * <p>默认空集：意图识别以模型判定为准；配置后仅作为省一次模型调用的延迟优化。
         */
        private List<String> quickGreetings = new ArrayList<>();
        /**
         * 模型别名降级链：按顺序尝试，首个成功结果生效。
         *
         * <p>换模型只改这里；主模型异常或返回空时自动切下一个别名。
         */
        private List<String> rewriteModelAliases = new ArrayList<>();
        /**
         * 重写/意图判定的系统提示词模板。
         *
         * <p>支持 {@code {threshold}} 占位符，由编排层填入当前置信度阈值。留空时使用代码内置的
         * 结构化兜底提示词（只描述输出契约，不含业务话术）。
         */
        private String rewriteSystemPrompt = "";
        /**
         * 有历史对话时的用户提示词模板，支持 {@code {history}} 与 {@code {question}} 占位符。
         */
        private String userPromptWithHistoryTemplate = "";
        /**
         * 无历史对话时的用户提示词模板，支持 {@code {question}} 占位符。
         */
        private String userPromptWithoutHistoryTemplate = "";
    }

    /**
     * 模型可见的反馈文案模板。
     *
     * <p>字段名是 ASCII 配置键；值可以是纯文本，也可以是 JSON 片段（工具结果回灌）。
     */
    @Data
    public static class ModelFeedback {
        /** 同一委派任务重复超限：结构化拒绝，终止重复烧 token */
        private String repeatDelegation = "{\"status\":\"REPEAT_DELEGATION\",\"message\":\"同一委派任务已执行 {times} 次，"
                + "为避免重复执行已停止；请基于已有结果作答。\"}";
        /** 同一子工具调用重复超限 */
        private String repeatToolCall = "{\"status\":\"REPEAT_TOOL_CALL\",\"message\":\"同一工具调用已重复 {times} 次，"
                + "为避免空转已停止；请基于已有结果作答或如实说明失败。\"}";
        /** 子专家调用了未解锁/无权的工具 */
        private String toolNotUnlocked = "工具 `{tool}` 不在当前已解锁白名单内或当前用户无权访问。";
        /** 主管层越界调用领域工具：能力边界由 supervisor-blocked-tools 判定，这里只回结构化拒绝 */
        private String toolBlockedForRole = "{\"status\":\"TOOL_NOT_ALLOWED_FOR_ROLE\",\"toolCode\":\"{tool}\","
                + "\"message\":\"该工具仅对领域专家开放，主管层不直接执行；请按系统提示中的委派规则继续。\"}";
        /** 把 Tool 当 Skill 加载 */
        private String skillIsTool = "`{code}` 是已解锁工具（Tool），不是 Skill；"
                + "请改用 action='call_tool' 与 toolCode='{code}' 调用。";
        /** Skill 未挂载或未发布 */
        private String skillNotMounted = "Skill `{code}` 未挂载或未发布。";
        /** 委派目标不可用 */
        private String delegateTargetUnavailable = "目标专职智能体 `{code}` 不可用。";
        /** 非数仓专家缺少 classCode */
        private String missingClassCode = "ontology_preview_objects 缺少 classCode。请提供已知本体类编码后再调用。";
        /** 数仓专家缺少 classCode：给出首选取数路径 */
        private String missingClassCodeForDataset = "ontology_preview_objects 缺少 classCode。"
                + "数仓查询请先使用系统提供的数据集清单，并优先通过 dw_dataset_query 执行聚合。";
        /** 数仓专家请求了非只读动作 */
        private String datasetReadOnlyActionsOnly = "数仓专家仅允许经本体执行已登记的数据集只读查询动作。";
        /** dw_dataset_query 缺少 datasetId */
        private String missingDatasetId = "dw_dataset_query 缺少 datasetId。请先通过 dw_dataset_list 或 "
                + "ontology_preview_objects(classCode=DwDataset)发现当前用户可见的数据集，再选择匹配的数据集继续查询；"
                + "不要要求用户提供内部 datasetId。";
        /** 其他数据集动作缺少 datasetId */
        private String missingDatasetIdForAction = "{action} 缺少 datasetId。请先发现当前用户可见的数据集并匹配业务名称后继续。";
        /** 动作的 datasetId 不在本次可见清单内 */
        private String datasetIdNotVisible = "{action} 的 datasetId 不在本次已发现的当前用户可见数据集清单中。"
                + "请从清单选择数据集，或先澄清业务范围；本次未执行该数据集操作。";
        /** 直连数仓工具缺少 datasetId */
        private String missingDatasetIdForTool = "{tool} 缺少 datasetId。请先发现当前用户可见的数据集并选择匹配项后继续。";
        /** 直连数仓工具的 datasetId 不在本次可见清单内 */
        private String datasetIdNotVisibleForTool = "{tool} 的 datasetId 不在本次已发现的当前用户可见数据集清单中。"
                + "请从清单选择数据集，或先澄清业务范围；本次未执行该数据集操作。";
        /** 过滤取值不在数据集声明的枚举内 */
        private String enumValueNotDeclared = "字段 {column} 的取值「{value}」不在数据集声明的枚举内。可选值：{options}。"
                + "请改用其中之一的码值或中文名。";
        /** 过滤字段不是该数据集的物理列 */
        private String columnNotFound = "{param} 里的字段「{column}」不存在。该数据集可用字段：{columns}。"
                + "请改用其中之一的物理列名。";
        /** 校验信号：回答含未填充占位符（行为由 Agent 提示词定义，代码只给信号） */
        private String placeholderSignal = "[校验未通过] UNFILLED_PLACEHOLDER：上一轮回答含未填充的方括号占位符。";
        /** 校验信号：尚未取得聚合结果（行为由 Agent 提示词定义） */
        private String missingAggregateSignal = "[校验未通过] MISSING_AGGREGATE_RESULT：datasetId={id}（{name}）。";
        /** 校验信号：本轮工具调用已达上限 */
        private String toolCapSignal = "[工具上限] 本轮工具调用已达上限。";
        /** 子专家请求了不在其授权工具列表中的工具 */
        private String toolNotAuthorized = "请求的工具不在当前智能体的授权工具列表中。请仅使用系统提示中列出的工具。";
        /** 工具下游不可用/超时时的回灌提示（为空则只返回 status 与 tool） */
        private String toolUnavailableHint = "";
    }

    /**
     * 确定性回答（用户可见）文案模板。
     *
     * <p>只允许「数值 / 列表 / 已渲染子块」三类占位符，避免模板退化成新的逻辑分支。
     * 字段名是 ASCII 配置键，值由编排层用运行时事实填充。
     */
    @Data
    public static class AnswerTemplates {
        /** 单日/区间计数结论 */
        private String countAnswer = "{scope}{dataset}{conditions}共 {count} 条。"
                + "（数据集：{dataset}，时间字段：{timeField}{columns}）";
        /** 单日范围描述 */
        private String scopeSingleDay = "{day} 全天（00:00:00–24:00:00）";
        /** 区间范围描述（含首尾） */
        private String scopeRange = "{start} 至 {end}（含首尾两天）";
        /** 区间按天统计：标题与表头 */
        private String rangeHeader = "「{dataset}」{conditions}按天统计（{start} 至 {end}）：\n\n"
                + "| 日期 | 条数 |\n| --- | ---: |";
        /** 区间按天统计：数据行 */
        private String rangeRow = "\n| {day} | {count} |";
        /** 区间按天统计：合计 */
        private String rangeTotal = "\n\n合计 {total} 条。"
                + "（数据集：{dataset}，时间字段：{timeField}{columns}）";
        /** 条件无法映射：主句 */
        private String unresolvedHeader = "无法按{conditions}统计{dataset}：{problems}。";
        /** 条件无法映射：单个条件的引用形式 */
        private String unresolvedConditionItem = "「{condition}」";
        /** 条件无法映射：数据集没有该字段 */
        private String unresolvedMissingField = "没有能匹配「{subject}」的字段";
        /** 条件无法映射：字段存在但取值不在声明枚举内 */
        private String unresolvedBadEnum = "字段「{label}」不支持取值「{value}」，可选值：{options}";
        /** 条件无法映射：字段存在但无法按该值过滤 */
        private String unresolvedBadValue = "字段「{label}」无法按「{value}」过滤";
        /** 条件无法映射：可用字段清单 */
        private String unresolvedAvailableFields = "当前数据集可用字段：{fields}。";
        /** 条件无法映射：明确未生成结果 */
        private String unresolvedNoResult = "本次没有生成统计结果；";
        /** 条件无法映射：缺字段时的建议 */
        private String unresolvedMissingFieldAdvice = "如需按该条件统计，请先补充包含该字段的数据集。";
        /** 条件无法映射：取值不支持时的建议 */
        private String unresolvedBadValueAdvice = "请改用该字段支持的取值后重试。";

        // ---- 用户角色/权限概览（确定性渲染） ----

        /** 权限概览标题；{realName} 由代码预渲染为「（姓名）」或空串 */
        private String accessOverviewTitle = "用户 {username}{realName} 的访问概览（admin-api 实时查询）：";
        /** 权限概览：账号状态行 */
        private String accessOverviewStatus = "- 账号状态：{status}";
        /** 权限概览：所属部门行 */
        private String accessOverviewDepartment = "- 所属部门：{department}";
        /** 权限概览：角色行 */
        private String accessOverviewRoles = "- 角色：{roles}";
        /** 权限概览：角色组行 */
        private String accessOverviewRoleGroups = "- 角色组：{roleGroups}";
        /** 权限概览：列表项分隔符（角色、角色组、权限明细） */
        private String accessOverviewListSeparator = "、";
        /** 权限概览：真实姓名展示包装，{name} 为姓名 */
        private String accessOverviewRealName = "（{name}）";
        /** 权限概览：功能权限合计（不含模块数） */
        private String accessOverviewPermissions = "- 功能权限：共 {total} 项";
        /** 权限概览：模块数后缀，接在合计行末尾 */
        private String accessOverviewPermissionsModules = "，覆盖 {modules} 个模块";
        /** 权限概览：单个模块明细行 */
        private String accessOverviewModule = "  - {module}：{permissions}";
        /** 权限概览：超出展示上限后的省略提示 */
        private String accessOverviewModulesOmitted = "  - 其余 {count} 个模块的权限明细已省略";
        /** 权限概览：最多展示的模块数；小于 1 时按 1 处理，避免配置错误把明细全部吞掉 */
        private int accessOverviewMaxModules = 8;
        /** 权限概览：状态为空时的占位 */
        private String accessOverviewUnknown = "未知";
        /** 权限概览：部门为空时的占位 */
        private String accessOverviewUnset = "未设置";
        /** 权限概览：角色为空时的占位 */
        private String accessOverviewNone = "无";
        /** 权限概览：角色组为空时的占位 */
        private String accessOverviewNoRoleGroup = "未加入角色组";
        /** 权限概览：模块无权限明细时的占位 */
        private String accessOverviewNoDetail = "无明细";
        /** 权限概览：查询失败 */
        private String accessSummaryQueryFailed =
                "查询用户 {username} 的角色与权限失败：{reason}。本次没有生成角色或权限信息。";
        /** 权限概览：未返回可核对数据 */
        private String accessSummaryNoData =
                "查询用户 {username} 的角色与权限未返回可核对的数据。本次没有生成角色或权限信息。";

        // ---- 人员访问概览（确定性渲染） ----

        /** 人员访问概览：没有匹配用户 */
        private String usersEmpty =
                "{scope} 在「{dataset}」中没有匹配的访问用户{scopeLabel}。（数据集：{dataset}，时间字段：{timeField}）";
        /** 人员访问概览：结论行 */
        private String usersHeader = "{scope} 共 {count} 人{recordKind}{scopeLabel}：";
        /** 人员访问概览：命中动作路径时的记录描述 */
        private String usersRecordMatched = "有匹配的访问记录";
        /** 人员访问概览：未区分动作时的记录描述 */
        private String usersRecordAny = "有访问记录";
        /** 人员访问概览：模块次数缺失时的占位 */
        private String usersUnknownCount = "若干";
        /** 人员访问概览：用户名分隔符 */
        private String usersSeparator = "、";
        /** 人员访问概览：用户名列表收尾 */
        private String usersListEnd = "。";
        /** 人员访问概览：条件范围分隔符 */
        private String usersScopeSeparator = "、";
        /** 人员访问概览：条件范围包装，{scope} 为已拼接的条件描述 */
        private String usersScopeWrapper = "（{scope}）";
        /** 人员访问概览：区间范围描述 */
        private String usersScopeRange = "{start} 至 {end}";
        /** 人员访问概览：按用户模块明细标题 */
        private String usersModulesHeader = "\n\n{user}{period}访问 {count} 次，模块：";
        /** 人员访问概览：区间口径的时间描述 */
        private String usersPeriodRange = " 期间";
        /** 人员访问概览：单日口径的时间描述 */
        private String usersPeriodDay = " 当天";
        /** 人员访问概览：单个模块明细行 */
        private String usersModuleRow = "\n- {module}：{count} 次";
        /** 人员访问概览：脚注（{suffix} 为口径/动作范围等已渲染子块） */
        private String usersFooter =
                "\n\n（数据集：{dataset}，时间字段：{timeField}，人员字段：{userField}{suffix}）";
        /** 人员访问概览：口径说明前缀 */
        private String usersDisclosure = "；口径说明：{text}";
        /** 人员访问概览：动作路径无命中时的默认披露 */
        private String usersDisclosureFallback = "未匹配到{action}对应的访问路径，以上按{scope}有访问记录的用户统计";
        /** 人员访问概览：动作范围说明 */
        private String usersActionScope = "；动作范围：{scope}";
        /** 人员访问概览：未声明动作字段且无配置策略时的口径说明 */
        private String usersNoActionField = "；口径：数据集未声明可区分的动作字段，也未配置对应的路径动作词，"
                + "因此统计的是当天有访问记录的用户，不是特定动作的人数";
    }

    /**
     * 对话链路里的系统提示话术。
     *
     * <p>占位符只允许「数值 / 列表 / 已渲染子块」三类；未配置时使用类内默认值，
     * 保证本地无 Nacos 也能启动并保持既有口径。
     */
    @Data
    public static class Messages {
        /** 用户在确认/澄清阶段取消 */
        private String cancelled = "已取消当前操作";
        /** 用户选择「其他，我来补充说明」 */
        private String clarifySupplement = "好的，请用一句话补充您具体想查什么或执行什么操作，我来为您处理。";
        /** 意图不明确，需要用户二选一或补充 */
        private String clarifyAmbiguous = "您的意图不够明确，请选择最符合的一项或补充说明：";
        /** 子专家失败后主管如实转述 */
        private String delegationFailed = "专家执行未成功：{reason}。请稍后重试，或缩小查询范围；本次没有生成统计结果。";
        /** 同一委派任务重复超过上限 */
        private String delegationRepeatLimit = "同一委派任务重复超过上限（{times} 次）";
        /** 编排异常且无异常消息时的兜底 */
        private String runFailed = "执行失败";
        /** 数仓专家没有数据集清单访问权限 */
        private String datasetNoAccess = "当前账号没有访问数仓数据集清单的权限，暂时无法完成查询。";
        /** 数据集清单读取失败 */
        private String datasetListUnavailable =
                "读取当前可见的数据集清单失败，暂时无法完成查询。请稍后重试；本次没有生成统计结果。";
        /** 按天统计失败 */
        private String dailySeriesFailed =
                "按天统计未成功（数据集条件无法解析或聚合查询失败），因此不能给出可靠的每日数据。本次没有生成统计结果。";
        /** 子专家超过时长上限 */
        private String queryTimeout = "查询在 {seconds} 秒内未得到可核对的结果，已主动停止以避免前端流超时。"
                + "本次没有生成统计结果；请缩小查询范围或补充更明确的条件后重试。";
        /** 专家输出仍含未填充模板 */
        private String placeholderUnfilled = "专家输出仍含未填充模板，说明模型没有正确引用工具结果；"
                + "本次没有把占位符当作答案返回。请重试或缩小查询范围。";
        /** 查询条件无法映射到数据集字段 */
        private String conditionUnresolved = "查询条件无法映射到数据集字段：{reason}本次没有生成统计结果。";
        /** 数仓查询失败且无法确认数量 */
        private String countUnverifiedWithError =
                "数据查询未成功（{reason}），因此不能确认数量。本次没有返回 0 条作为查询结果。";
        /** 尚未取得聚合结果，无法确认数量 */
        private String countUnverified = "尚未取得成功的聚合查询结果，因此不能确认数量。本次没有生成统计数字。";
        /** 最近一次数仓查询失败，不能把模型数字当结果 */
        private String latestQueryFailed = "最近一次数仓查询未成功（{reason}），"
                + "因此不能把模型生成的数字当作查询结果。请重试或缩小查询范围。";
        /** 非数仓专家工具调用失败 */
        private String toolCallFailed = "专家工具调用未成功（{reason}），因此无法给出可靠结果。本次没有生成统计结果。";
        /** 子智能体没有产出任何可回答内容 */
        private String subAgentIncomplete = "子智能体未能完成工具执行，请重试或换个问法。";
        /** 步数上限且未取得聚合结果，无法确认数量 */
        private String stepLimitUnverified =
                "查询步骤已达到安全上限，且尚未取得成功的聚合查询结果，因此不能确认数量。";
        /** 步数上限且无可靠结果 */
        private String stepLimitNoResult = "查询步骤已达到安全上限，尚无法基于已取得的数据得出可靠结果。请缩小查询范围后重试。";
        /** 熔断包装，{reason} 为熔断原因 */
        private String aborted = "【任务熔断】{reason}。可查看右侧执行轨迹了解已完成步骤。";
        /** 熔断原因：用户主动停止 */
        private String abortUserCancelled = "用户主动停止生成";
        /** 熔断原因：Token 预算耗尽 */
        private String abortTokenBudget = "超出单次任务 Token 预算上限({budget})";
        /** 熔断原因：达到最大执行步数 */
        private String abortMaxSteps = "达到最大执行步数上限({steps})，已自动熔断";
        /** 高危工具人工审批被拒绝 */
        private String approvalRejected = "用户已拒绝执行高危工具 `{tool}`，本次任务已安全中止。";
    }

    /**
     * 澄清/确认交互词表。
     *
     * <p>字段名是 ASCII 配置键；值都是用户可见文案或用户可能输入的识别词。
     */
    @Data
    public static class Interaction {
        /** 确认类回复：命中即执行挂起的高危动作 */
        private List<String> confirmReplies = new ArrayList<>(List.of("确认", "确定", "执行", "继续"));
        /** 取消类回复：命中即丢弃挂起的动作 */
        private List<String> cancelReplies = new ArrayList<>(List.of("取消", "算了", "不要了"));
        /** 前端确认按钮回传的文本；留空时回落到 confirmReplies 首项 */
        private String confirmReplyToken = "确认";
        /** 前端取消按钮回传的文本；留空时回落到 cancelReplies 首项 */
        private String cancelReplyToken = "取消";
        /** 确认卡「确认」按钮文案 */
        private String confirmButtonLabel = "确认执行";
        /** 确认卡「取消」按钮文案 */
        private String cancelButtonLabel = "取消";
        /** 澄清兜底项（id=OTHER）展示文案 */
        private String otherOptionLabel = "其他（我来补充说明）";
        /** 兜底项的兼容输入别名：用户输入这些也算选择了兜底项 */
        private List<String> otherReplyAliases = new ArrayList<>(List.of("其他", "其他（请补充说明）"));
        /** 模型候选里以这些前缀开头的视为兜底项，不作为业务候选 */
        private List<String> otherLabelPrefixes = new ArrayList<>(List.of("其他"));

        /**
         * 回传 token 为空时回落到识别词首项：避免只改了一半配置导致前端发出的词识别不到。
         */
        public String resolveConfirmReplyToken() {
            if (confirmReplyToken != null && !confirmReplyToken.isBlank()) {
                return confirmReplyToken.trim();
            }
            return confirmReplies == null || confirmReplies.isEmpty() ? "" : confirmReplies.get(0).trim();
        }

        /** 取消回传 token，回落规则同 {@link #resolveConfirmReplyToken()}。 */
        public String resolveCancelReplyToken() {
            if (cancelReplyToken != null && !cancelReplyToken.isBlank()) {
                return cancelReplyToken.trim();
            }
            return cancelReplies == null || cancelReplies.isEmpty() ? "" : cancelReplies.get(0).trim();
        }
    }

    /**
     * 接口层错误文案模板。
     *
     * <p>键名是稳定语义标识（不是错误码，错误码在调用点显式给出）；值里的
     * {@code {tool}} / {@code {code}} / {@code {reason}} 由调用点填运行时事实。
     * 每个键在 Java 中只有一个字段，避免同一句话在多处重复。
     */
    @Data
    public static class ErrorMessages {

        public static final String RUN_NOT_FOUND = "run-not-found";
        public static final String AGENT_NOT_FOUND = "agent-not-found";
        public static final String AGENT_NOT_FOUND_OR_DISABLED = "agent-not-found-or-disabled";
        public static final String LINKED_AGENT_NOT_FOUND = "linked-agent-not-found";
        public static final String RUN_NOT_AWAITING_APPROVAL = "run-not-awaiting-approval";
        public static final String APPROVAL_STEP_NOT_FOUND = "approval-step-not-found";
        public static final String AGENT_CODE_EXISTS = "agent-code-exists";
        public static final String ID_REQUIRED = "id-required";
        public static final String NOT_AUTHENTICATED = "not-authenticated";
        public static final String INVALID_INTERNAL_TOKEN = "invalid-internal-token";
        public static final String GATEWAY_CALL_FAILED = "gateway-call-failed";
        public static final String MODEL_SERVICE_UNAVAILABLE = "model-service-unavailable";
        public static final String UNKNOWN_TOOL_TARGET = "unknown-tool-target";
        public static final String TOOL_NOT_FOUND = "tool-not-found";
        public static final String TOOL_NOT_FOUND_OR_DISABLED = "tool-not-found-or-disabled";
        public static final String TOOL_NOT_PERMITTED = "tool-not-permitted";
        public static final String TARGET_TOOL_NOT_FOUND = "target-tool-not-found";
        public static final String TOOL_PERMISSION_MISSING = "tool-permission-missing";
        public static final String UNSUPPORTED_TARGET_TYPE = "unsupported-target-type";
        public static final String DOWNSTREAM_TOOL_FAILED = "downstream-tool-failed";
        public static final String SKILL_NOT_FOUND = "skill-not-found";
        public static final String SKILL_CODE_EXISTS = "skill-code-exists";
        public static final String SKILL_NOT_PUBLISHED = "skill-not-published";
        public static final String SKILL_NO_BOUND_TOOL = "skill-no-bound-tool";
        public static final String SKILL_PERMISSION_MISSING = "skill-permission-missing";
        public static final String TOOL_NOT_BOUND_TO_SKILL = "tool-not-bound-to-skill";
        public static final String SKILL_TOOL_FAILED = "skill-tool-failed";
        public static final String SKILL_TOOL_NOT_SPECIFIED = "skill-tool-not-specified";
        public static final String TOOL_REQUIRED_PARAM_MISSING = "tool-required-param-missing";
        public static final String SKILL_MD_FRONTMATTER_REQUIRED = "skill-md-frontmatter-required";
        public static final String SKILL_MD_FRONTMATTER_UNCLOSED = "skill-md-frontmatter-unclosed";
        public static final String SKILL_MD_BODY_REQUIRED = "skill-md-body-required";
        public static final String SKILL_MD_META_REQUIRED = "skill-md-meta-required";
        public static final String TOOL_CODE_EXISTS = "tool-code-exists";
        public static final String BUILTIN_TOOL_IMMUTABLE = "builtin-tool-immutable";
        public static final String TOOL_SERVICE_NOT_ALLOWED = "tool-service-not-allowed";
        public static final String TOOL_HTTP_METHOD_UNSUPPORTED = "tool-http-method-unsupported";
        public static final String TOOL_PATH_INVALID = "tool-path-invalid";
        public static final String TOOL_RISK_LEVEL_INVALID = "tool-risk-level-invalid";
        public static final String TOOL_EDIT_UNSUPPORTED = "tool-edit-unsupported";
        public static final String TOOL_RISK_DOWNGRADE_BLOCKED = "tool-risk-downgrade-blocked";
        public static final String TOOL_SCHEMA_NOT_OBJECT = "tool-schema-not-object";
        public static final String TOOL_SCHEMA_PARSE_FAILED = "tool-schema-parse-failed";
        public static final String TOOL_TEMPLATE_NOT_OBJECT = "tool-template-not-object";
        public static final String TOOL_TEMPLATE_PARSE_FAILED = "tool-template-parse-failed";
        public static final String TOOL_NOT_REGISTERED = "tool-not-registered";
        public static final String MCP_CODE_ENDPOINT_REQUIRED = "mcp-code-endpoint-required";
        public static final String MCP_CODE_EXISTS = "mcp-code-exists";
        public static final String MCP_NOT_FOUND = "mcp-not-found";
        public static final String MCP_FETCH_FAILED = "mcp-fetch-failed";
        public static final String MCP_CREDENTIAL_ENCRYPT_FAILED = "mcp-credential-encrypt-failed";
        public static final String EVAL_QUESTION_AGENT_REQUIRED = "eval-question-agent-required";
        public static final String EVAL_CASE_NOT_FOUND = "eval-case-not-found";
        public static final String EVAL_NO_ENABLED_CASE = "eval-no-enabled-case";
        public static final String RUN_HINT_APPROVAL_REJECTED = "run-hint-approval-rejected";
        public static final String RUN_HINT_DOWNSTREAM_TOOL_FAILED = "run-hint-downstream-tool-failed";
        public static final String RUN_HINT_SKILL_TOOL_FAILED = "run-hint-skill-tool-failed";

        /**
         * 以下字段默认留空：权威值在 Nacos {@code ai-agent-service.yaml}，
         * {@code application.yaml} 只保留本地启动的最小兜底。Java 侧不再持有第二份文案副本，
         * 未配置时由 {@code AgentErrorMessages} 回落到语义键并告警。
         */
        /** 运行记录不存在（运行详情 / 步骤 / 审批 / 中断等多处共用） */
        private String runNotFound = "";
        /** 智能体不存在 */
        private String agentNotFound = "";
        /** 智能体不存在或已停用 */
        private String agentNotFoundOrDisabled = "";
        /** 运行关联的智能体不存在 */
        private String linkedAgentNotFound = "";
        /** 当前运行不在等待审批状态 */
        private String runNotAwaitingApproval = "";
        /** 未找到待审批的工具步骤 */
        private String approvalStepNotFound = "";
        /** 智能体编码已存在 */
        private String agentCodeExists = "";
        /** 必填 id 缺失 */
        private String idRequired = "";
        /** 未登录或身份签名无效 */
        private String notAuthenticated = "";
        /** 内部调用令牌非法 */
        private String invalidInternalToken = "";
        /** 网关返回非成功码但未带消息 */
        private String gatewayCallFailed = "";
        /** 模型推理服务不可用 */
        private String modelServiceUnavailable = "";
        /** 未知的工具目标服务 */
        private String unknownToolTarget = "";
        /** 工具不存在 */
        private String toolNotFound = "";
        /** 工具不存在或已停用 */
        private String toolNotFoundOrDisabled = "";
        /** 当前用户无权执行该工具 */
        private String toolNotPermitted = "";
        /** 目标工具不存在或已停用 */
        private String targetToolNotFound = "";
        /** 缺少执行工具所需权限 */
        private String toolPermissionMissing = "";
        /** 不支持的 targetType */
        private String unsupportedTargetType = "";
        /** 下游工具执行失败 */
        private String downstreamToolFailed = "";
        /** 技能不存在 */
        private String skillNotFound = "";
        /** 技能编码已存在 */
        private String skillCodeExists = "";
        /** 技能不存在或未发布 */
        private String skillNotPublished = "";
        /** 技能未绑定可用工具 */
        private String skillNoBoundTool = "";
        /** 缺少执行技能绑定工具所需权限 */
        private String skillPermissionMissing = "";
        /** 工具未绑定到该技能或无权调用 */
        private String toolNotBoundToSkill = "";
        /** 技能关联工具执行失败 */
        private String skillToolFailed = "";
        /** 技能绑定多个工具但未指定执行哪个 */
        private String skillToolNotSpecified = "";
        /** 工具必填入参缺失 */
        private String toolRequiredParamMissing = "";
        /** SKILL.md 缺少 frontmatter 起始分隔符 */
        private String skillMdFrontmatterRequired = "";
        /** SKILL.md frontmatter 未闭合 */
        private String skillMdFrontmatterUnclosed = "";
        /** SKILL.md 正文为空 */
        private String skillMdBodyRequired = "";
        /** SKILL.md frontmatter 缺少必要字段 */
        private String skillMdMetaRequired = "";
        /** 工具编码已存在 */
        private String toolCodeExists = "";
        /** 系统内置本体工具不允许页面修改 */
        private String builtinToolImmutable = "";
        /** 目标服务不在平台白名单内 */
        private String toolServiceNotAllowed = "";
        /** 不支持的 HTTP 方法 */
        private String toolHttpMethodUnsupported = "";
        /** 接口路径不合法 */
        private String toolPathInvalid = "";
        /** 风险等级取值不合法 */
        private String toolRiskLevelInvalid = "";
        /** 该类型工具不支持编辑配置 */
        private String toolEditUnsupported = "";
        /** 高危工具不允许降级 */
        private String toolRiskDowngradeBlocked = "";
        /** inputSchemaJson 不是 JSON 对象 */
        private String toolSchemaNotObject = "";
        /** inputSchemaJson 解析失败 */
        private String toolSchemaParseFailed = "";
        /** requestBodyTemplate 不是 JSON 对象 */
        private String toolTemplateNotObject = "";
        /** requestBodyTemplate 解析失败 */
        private String toolTemplateParseFailed = "";
        /** 按编码调用时工具未在注册表中登记 */
        private String toolNotRegistered = "";
        /** MCP 编码或地址为空 */
        private String mcpCodeEndpointRequired = "";
        /** MCP 编码已存在 */
        private String mcpCodeExists = "";
        /** MCP Server 不存在 */
        private String mcpNotFound = "";
        /** 拉取 MCP 工具失败 */
        private String mcpFetchFailed = "";
        /** MCP 凭据加密失败 */
        private String mcpCredentialEncryptFailed = "";
        /** 路由评测用例必填字段缺失 */
        private String evalQuestionAgentRequired = "";
        /** 评测用例不存在 */
        private String evalCaseNotFound = "";
        /** 没有启用的评测用例 */
        private String evalNoEnabledCase = "";
        /** 运行详情里的失败提示：人工审批拒绝 */
        private String runHintApprovalRejected = "";
        /** 运行详情里的失败提示：下游工具调用失败 */
        private String runHintDownstreamToolFailed = "";
        /** 运行详情里的失败提示：Skill 关联工具调用失败 */
        private String runHintSkillToolFailed = "";

        /** 键 -> 模板。键集合与上面常量一一对应，供统一渲染器查找。 */
        public Map<String, String> asMap() {
            Map<String, String> map = new LinkedHashMap<>();
            map.put(RUN_NOT_FOUND, runNotFound);
            map.put(AGENT_NOT_FOUND, agentNotFound);
            map.put(AGENT_NOT_FOUND_OR_DISABLED, agentNotFoundOrDisabled);
            map.put(LINKED_AGENT_NOT_FOUND, linkedAgentNotFound);
            map.put(RUN_NOT_AWAITING_APPROVAL, runNotAwaitingApproval);
            map.put(APPROVAL_STEP_NOT_FOUND, approvalStepNotFound);
            map.put(AGENT_CODE_EXISTS, agentCodeExists);
            map.put(ID_REQUIRED, idRequired);
            map.put(NOT_AUTHENTICATED, notAuthenticated);
            map.put(INVALID_INTERNAL_TOKEN, invalidInternalToken);
            map.put(GATEWAY_CALL_FAILED, gatewayCallFailed);
            map.put(MODEL_SERVICE_UNAVAILABLE, modelServiceUnavailable);
            map.put(UNKNOWN_TOOL_TARGET, unknownToolTarget);
            map.put(TOOL_NOT_FOUND, toolNotFound);
            map.put(TOOL_NOT_FOUND_OR_DISABLED, toolNotFoundOrDisabled);
            map.put(TOOL_NOT_PERMITTED, toolNotPermitted);
            map.put(TARGET_TOOL_NOT_FOUND, targetToolNotFound);
            map.put(TOOL_PERMISSION_MISSING, toolPermissionMissing);
            map.put(UNSUPPORTED_TARGET_TYPE, unsupportedTargetType);
            map.put(DOWNSTREAM_TOOL_FAILED, downstreamToolFailed);
            map.put(SKILL_NOT_FOUND, skillNotFound);
            map.put(SKILL_CODE_EXISTS, skillCodeExists);
            map.put(SKILL_NOT_PUBLISHED, skillNotPublished);
            map.put(SKILL_NO_BOUND_TOOL, skillNoBoundTool);
            map.put(SKILL_PERMISSION_MISSING, skillPermissionMissing);
            map.put(TOOL_NOT_BOUND_TO_SKILL, toolNotBoundToSkill);
            map.put(SKILL_TOOL_FAILED, skillToolFailed);
            map.put(SKILL_TOOL_NOT_SPECIFIED, skillToolNotSpecified);
            map.put(TOOL_REQUIRED_PARAM_MISSING, toolRequiredParamMissing);
            map.put(SKILL_MD_FRONTMATTER_REQUIRED, skillMdFrontmatterRequired);
            map.put(SKILL_MD_FRONTMATTER_UNCLOSED, skillMdFrontmatterUnclosed);
            map.put(SKILL_MD_BODY_REQUIRED, skillMdBodyRequired);
            map.put(SKILL_MD_META_REQUIRED, skillMdMetaRequired);
            map.put(TOOL_CODE_EXISTS, toolCodeExists);
            map.put(BUILTIN_TOOL_IMMUTABLE, builtinToolImmutable);
            map.put(TOOL_SERVICE_NOT_ALLOWED, toolServiceNotAllowed);
            map.put(TOOL_HTTP_METHOD_UNSUPPORTED, toolHttpMethodUnsupported);
            map.put(TOOL_PATH_INVALID, toolPathInvalid);
            map.put(TOOL_RISK_LEVEL_INVALID, toolRiskLevelInvalid);
            map.put(TOOL_EDIT_UNSUPPORTED, toolEditUnsupported);
            map.put(TOOL_RISK_DOWNGRADE_BLOCKED, toolRiskDowngradeBlocked);
            map.put(TOOL_SCHEMA_NOT_OBJECT, toolSchemaNotObject);
            map.put(TOOL_SCHEMA_PARSE_FAILED, toolSchemaParseFailed);
            map.put(TOOL_TEMPLATE_NOT_OBJECT, toolTemplateNotObject);
            map.put(TOOL_TEMPLATE_PARSE_FAILED, toolTemplateParseFailed);
            map.put(TOOL_NOT_REGISTERED, toolNotRegistered);
            map.put(MCP_CODE_ENDPOINT_REQUIRED, mcpCodeEndpointRequired);
            map.put(MCP_CODE_EXISTS, mcpCodeExists);
            map.put(MCP_NOT_FOUND, mcpNotFound);
            map.put(MCP_FETCH_FAILED, mcpFetchFailed);
            map.put(MCP_CREDENTIAL_ENCRYPT_FAILED, mcpCredentialEncryptFailed);
            map.put(EVAL_QUESTION_AGENT_REQUIRED, evalQuestionAgentRequired);
            map.put(EVAL_CASE_NOT_FOUND, evalCaseNotFound);
            map.put(EVAL_NO_ENABLED_CASE, evalNoEnabledCase);
            map.put(RUN_HINT_APPROVAL_REJECTED, runHintApprovalRejected);
            map.put(RUN_HINT_DOWNSTREAM_TOOL_FAILED, runHintDownstreamToolFailed);
            map.put(RUN_HINT_SKILL_TOOL_FAILED, runHintSkillToolFailed);
            return map;
        }
    }

    /** 转成查询用的字典，忽略缺 token 或 uri 的条目。 */
    public Map<String, String> getActionUriTokenMap() {
        Map<String, String> map = new LinkedHashMap<>();
        getActionTokenPolicies().forEach((term, policy) -> map.put(term, policy.uri()));
        return map;
    }

    /** 按服务编码解析基址；未配置或为空返回 null，由调用方决定如何报错。 */
    public String resolveServiceUrl(String serviceCode) {
        if (serviceCode == null || serviceCode.isBlank() || serviceUrls == null) {
            return null;
        }
        String url = serviceUrls.get(serviceCode.trim());
        return url == null || url.isBlank() ? null : url.trim();
    }

    /** 工具目标服务是否在允许注册的白名单内（来自配置）。 */
    public boolean isAllowedToolService(String serviceCode) {
        if (serviceCode == null || serviceCode.isBlank() || allowedToolServices == null) {
            return false;
        }
        String target = serviceCode.trim();
        return allowedToolServices.stream()
                .anyMatch(code -> code != null && target.equalsIgnoreCase(code.trim()));
    }

    /** 是否为系统内置工具编码（页面不可编辑，随迁移维护）。 */
    public boolean isBuiltinToolCode(String toolCode) {
        if (toolCode == null || toolCode.isBlank() || builtinToolCodes == null) {
            return false;
        }
        String target = toolCode.trim();
        return builtinToolCodes.stream()
                .anyMatch(code -> code != null && target.equalsIgnoreCase(code.trim()));
    }

    /** 该工具结果是否允许本地短缓存（只读发现类，来自配置）。 */
    public boolean isCacheableToolCode(String toolCode) {
        if (toolCode == null || toolCode.isBlank() || cacheableToolCodes == null || toolCacheTtlMs <= 0) {
            return false;
        }
        String target = toolCode.trim();
        return cacheableToolCodes.stream()
                .anyMatch(code -> code != null && target.equalsIgnoreCase(code.trim()));
    }

    /** 动作词 -> 完整策略（路径片段 + 空结果口径 + 披露文案）。 */
    public Map<String, ActionTokenPolicy> getActionTokenPolicies() {
        Map<String, ActionTokenPolicy> map = new LinkedHashMap<>();
        if (actionUriTokens == null) {
            return map;
        }
        for (ActionUriToken item : actionUriTokens) {
            if (item != null && item.getToken() != null && !item.getToken().isBlank()
                    && item.getUri() != null && !item.getUri().isBlank()) {
                map.put(item.getToken().trim(), new ActionTokenPolicy(
                        item.getToken().trim(), item.getUri().trim(),
                        item.getFallbackWhenEmpty(), item.getDisclosure()));
            }
        }
        return map;
    }

    /** 按能力解析承接的 Agent 编码；未配置返回 null，由调用方退回模型路由。 */
    public String agentForCapability(String capability) {
        if (capability == null || capability.isBlank() || capabilityRoutes == null) {
            return null;
        }
        for (CapabilityRoute route : capabilityRoutes) {
            if (route != null && capability.equalsIgnoreCase(route.getCapability())
                    && route.getAgentCode() != null && !route.getAgentCode().isBlank()) {
                return route.getAgentCode().trim();
            }
        }
        return null;
    }

    /** 主管层是否禁止直接调用该工具（能力边界，来自配置） */
    public boolean isSupervisorBlockedTool(String toolCode) {
        if (toolCode == null || toolCode.isBlank() || supervisorBlockedTools == null) {
            return false;
        }
        return supervisorBlockedTools.stream()
                .anyMatch(code -> code != null && toolCode.trim().equalsIgnoreCase(code.trim()));
    }

    /** 统一本体动作入口工具编码；配置为空时返回代码兜底值，保证服务可启动。 */
    public String resolveOntologyDispatchToolCode() {
        return ontologyDispatchToolCode == null || ontologyDispatchToolCode.isBlank()
                ? "ontology_action_dispatch" : ontologyDispatchToolCode.trim();
    }

    /** 该工具编码是否为统一本体动作入口。 */
    public boolean isOntologyDispatchTool(String toolCode) {
        return toolCode != null && resolveOntologyDispatchToolCode().equalsIgnoreCase(toolCode.trim());
    }

    /** 本体对象预览工具编码；配置为空时返回代码兜底值。 */
    public String resolveOntologyPreviewToolCode() {
        return ontologyPreviewToolCode == null || ontologyPreviewToolCode.isBlank()
                ? "ontology_preview_objects" : ontologyPreviewToolCode.trim();
    }

    /** 该工具编码是否为本体对象预览工具。 */
    public boolean isOntologyPreviewTool(String toolCode) {
        return toolCode != null && resolveOntologyPreviewToolCode().equalsIgnoreCase(toolCode.trim());
    }

    /** 该工具编码是否属于数仓专家可用的本体工具集合（来自配置）。 */
    public boolean isDatasetOntologyTool(String toolCode) {
        if (toolCode == null || toolCode.isBlank() || datasetOntologyToolCodes == null) {
            return false;
        }
        String target = toolCode.trim();
        return datasetOntologyToolCodes.stream()
                .anyMatch(code -> code != null && target.equalsIgnoreCase(code.trim()));
    }

    /** 数据集认知目录动作编码；未配置时回落到默认值。 */
    public String resolveDatasetCatalogAction() {
        return fallback(datasetActionCodes == null ? null : datasetActionCodes.getCatalog(), "dw_dataset_catalog");
    }

    /** 数据集列表动作编码；未配置时回落到默认值。 */
    public String resolveDatasetListAction() {
        return fallback(datasetActionCodes == null ? null : datasetActionCodes.getList(), "dw_dataset_list");
    }

    /** 字段/维度指标推荐动作编码；未配置时回落到默认值。 */
    public String resolveDatasetRecommendAction() {
        return fallback(datasetActionCodes == null ? null : datasetActionCodes.getRecommend(), "dw_dataset_recommend");
    }

    /** 聚合查询动作编码；未配置时回落到默认值。 */
    public String resolveDatasetQueryAction() {
        return fallback(datasetActionCodes == null ? null : datasetActionCodes.getQuery(), "dw_dataset_query");
    }

    /** 该动作是否聚合查询动作。 */
    public boolean isDatasetQueryAction(String actionCode) {
        return matches(resolveDatasetQueryAction(), actionCode);
    }

    /** 该动作是否在数仓专家只读动作白名单内（来自配置）。 */
    public boolean isDatasetReadAction(String actionCode) {
        return containsIgnoreCase(datasetActionCodes == null ? null : datasetActionCodes.getReadOnly(), actionCode);
    }

    /** 该动作执行前是否必须带 datasetId（不含聚合查询动作）。 */
    public boolean isDatasetActionRequiringDatasetId(String actionCode) {
        return containsIgnoreCase(datasetActionCodes == null ? null : datasetActionCodes.getRequireDatasetId(), actionCode);
    }

    /** 该动作是否「必须带 datasetId」，聚合查询动作一并计入。 */
    public boolean needsDatasetId(String actionCode) {
        return isDatasetActionRequiringDatasetId(actionCode) || isDatasetQueryAction(actionCode);
    }

    /** 该工具编码是否为 V19 前停用的直连数据集工具（来自配置）。 */
    public boolean isLegacyDirectDatasetTool(String toolCode) {
        return containsIgnoreCase(datasetActionCodes == null ? null : datasetActionCodes.getLegacyDirect(), toolCode);
    }

    private static String fallback(String value, String defaultValue) {
        return value == null || value.isBlank() ? defaultValue : value.trim();
    }

    private static boolean matches(String expected, String actual) {
        return expected != null && actual != null && expected.equalsIgnoreCase(actual.trim());
    }

    private static boolean containsIgnoreCase(List<String> codes, String target) {
        if (codes == null || target == null || target.isBlank()) {
            return false;
        }
        String value = target.trim();
        return codes.stream().anyMatch(code -> code != null && value.equalsIgnoreCase(code.trim()));
    }

    /**
     * 意图判定模型别名降级链：{@code intent.rewrite-model-aliases} 优先，未配置时兼容旧的单模型键。
     *
     * <p>去空、去重并保持配置顺序；全部为空返回空列表，由调用方走显式兜底。
     */
    public List<String> resolveRewriteModelAliases() {
        List<String> resolved = new ArrayList<>();
        if (intent != null && intent.getRewriteModelAliases() != null) {
            for (String alias : intent.getRewriteModelAliases()) {
                addAlias(resolved, alias);
            }
        }
        if (resolved.isEmpty()) {
            addAlias(resolved, rewriteModelAlias);
        }
        return List.copyOf(resolved);
    }

    /** 意图判定问候语快捷路径（小写归一）；默认空集表示完全交给模型判定。 */
    public Set<String> resolveQuickGreetings() {
        if (intent == null || intent.getQuickGreetings() == null || intent.getQuickGreetings().isEmpty()) {
            return Set.of();
        }
        Set<String> greetings = new HashSet<>();
        for (String item : intent.getQuickGreetings()) {
            if (item != null && !item.isBlank()) {
                greetings.add(item.trim().toLowerCase(Locale.ROOT));
            }
        }
        return Set.copyOf(greetings);
    }

    /** 意图判定系统提示词；未配置返回空串，由编排层使用内置结构化兜底提示词。 */
    public String resolveRewriteSystemPrompt() {
        return intent == null || intent.getRewriteSystemPrompt() == null
                ? "" : intent.getRewriteSystemPrompt().trim();
    }

    /** 有历史对话时的用户提示词模板；未配置返回空串，由编排层使用内置兜底模板。 */
    public String resolveUserPromptWithHistoryTemplate() {
        return intent == null || intent.getUserPromptWithHistoryTemplate() == null
                ? "" : intent.getUserPromptWithHistoryTemplate().trim();
    }

    /** 无历史对话时的用户提示词模板；未配置返回空串，由编排层使用内置兜底模板。 */
    public String resolveUserPromptWithoutHistoryTemplate() {
        return intent == null || intent.getUserPromptWithoutHistoryTemplate() == null
                ? "" : intent.getUserPromptWithoutHistoryTemplate().trim();
    }

    private static void addAlias(List<String> target, String alias) {
        if (alias == null || alias.isBlank()) {
            return;
        }
        String trimmed = alias.trim();
        if (!target.contains(trimmed)) {
            target.add(trimmed);
        }
    }

    /**
     * 治理一致性检查配置。
     *
     * <p>只声明「怎么比」，不声明「比哪些业务编码」：被比较的动作来自本体中枢，
     * 工具来自注册表，两侧都是数据。
     */
    @Data
    public static class Governance {
        /**
         * 风险等级等价词表：键为动作侧取值，值为工具侧取值。
         *
         * <p>默认 {@code LOW -> READ}，其余等级同名等价。配置里只需声明「不同名」的那部分。
         */
        private Map<String, String> riskLevelEquivalents = new LinkedHashMap<>(Map.of("LOW", "READ"));

        /** 工具注册表认可的风险等级集合（写入校验与一致性检查共用）。 */
        private List<String> allowedToolRiskLevels = new ArrayList<>(List.of("READ", "MEDIUM", "HIGH"));

        /** 读取本体动作目录的路径（相对 ontology-service 基址）。 */
        private String actionCatalogPath = "/api/ontology/actions/list";

        /** 动作目录所在服务的注册名（对应 {@link #getServiceUrls()} 的键）。 */
        private String actionCatalogService = "ontology-service";

        /** 一致性检查的调用超时（毫秒）。 */
        private long timeoutMs = 8000L;
    }

}
