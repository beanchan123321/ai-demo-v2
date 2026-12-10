package com.aidemo.api.agent.config;

import com.aidemo.api.agent.service.ActionTokenPolicy;
import com.aidemo.api.agent.service.DatasetCapabilityRule;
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

    /**
     * 缺省租户：唯一事实源是 {@code ai-agent.default-tenant-id}。
     *
     * <p>Java 侧不保留默认值，避免「配置改了一个数、代码里还留着一个数」；
     * 未配置或非正数由 {@code AiAgentConfigValidator} 在启动期拦截。
     */
    private long defaultTenantId;
    /**
     * 模型推理网关地址（AiGatewayClient 专用；工具目标服务地址见 {@link #serviceUrls}）。
     *
     * <p>唯一事实源是 {@code application.yaml} / Nacos；Java 侧不再保留第二份地址。
     * 缺失时由 {@code AiAgentConfigValidator} 在启动期直接拦截，避免运行时拼出非法 URL。
     */
    private String aiGatewayUrl = "";
    /** 轻量级 DAG 双路融合编排配置（ai-agent.dag.*）。 */
    private Dag dag = new Dag();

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
    /** 工具响应本地缓存 TTL（毫秒）；未配置由启动期校验拦截。 */
    private long toolCacheTtlMs;
    /** 单次运行 token 预算；未配置由启动期校验拦截。 */
    private int tokenBudgetPerRun;
    /** 工具调用超时（毫秒）；未配置由启动期校验拦截。 */
    private int toolTimeoutMs;
    /** AI 推理读超时（毫秒）：模型生成耗时常超过工具超时，必须独立配置 */
    private int aiChatTimeoutMs;
    /**
     * 兼容键：单一意图判定模型别名。
     *
     * <p>新配置请使用 {@link Intent#getRewriteModelAliases()}（支持降级链）。这里默认留空，
     * 由 {@code application.yaml} / Nacos 提供本地兜底，Java 不再内置模型别名。
     */
    private String rewriteModelAlias = "";
    /** 意图判定置信度阈值，取值区间 (0, 1]；未配置由启动期校验拦截。 */
    private double rewriteConfidenceThreshold;
    /**
     * 前置意图判定（{@code AgentQueryRewriteService}）配置。
     *
     * <p>提示词、问候语快捷路径与模型别名链都属于会随环境变化的事实：换模型、改口径、
     * 调词表只改配置，不动代码。
     */
    private Intent intent = new Intent();
    /**
     * 路由回归评测（{@code RouteEvalService}）配置。
     *
     * <p>评测提示词、模型别名与业务场景都是环境事实：换模型或改评测口径只改配置，
     * 不在评测服务里保留第二份正文。
     */
    private RouteEval routeEval = new RouteEval();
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
     * 问句能力线索 -> 数据集必须具备的语义角色。
     *
     * <p>用于把「访问过什么模块」「谁登录过」这类诉求翻译成数据集能力约束：
     * 线索词与角色名都在配置里，代码只做「问句命中线索 -> 校验候选数据集角色」。
     * 新增一种问法或接入新数据集只改配置，不需要改匹配逻辑。
     *
     * <p>{@code allOf} 是全部必须具备的角色；{@code anyOf} 是至少具备其一即可的角色。
     */
    private List<DatasetCapabilityCue> datasetCapabilityCues = new ArrayList<>();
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
    private String datasetSpecialistCode = "";
    /** 账号/权限/访问概览类能力的承接专家编码（配置项，代码不写死）。 */
    private String userAccessSpecialistCode = "";
    /** 允许直接调用统一动作入口的领域专家编码（能力边界，配置项）。 */
    private List<String> ontologyDispatchSpecialistCodes = new ArrayList<>();
    /**
     * 统一本体动作入口的工具编码。
     *
     * <p>编排层需要识别「这一次调用是不是统一动作入口」，但编码本身是工具注册表里的数据，
     * 属于部署事实而不是编排逻辑：改编码只改配置，不在 Java 分支里写死。
     */
    private String ontologyDispatchToolCode = "";
    /**
     * 本体对象预览工具编码：缺少 {@code classCode} 时的反馈分支按它识别。
     */
    private String ontologyPreviewToolCode = "";
    /**
     * 数仓专家可用的本体工具编码集合（含统一动作入口）。
     *
     * <p>这是「数仓专家能力边界」的配置声明：新增只读本体工具只改配置，
     * 不改子专家工具过滤分支。
     */
    private List<String> datasetOntologyToolCodes = new ArrayList<>();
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
     * 内容型配置版本化（提示词 / 技能 SOP / 工具说明 / 话术模板 / 消息）。
     *
     * <p>正文唯一事实源是数据库 {@code ai_content_version} 的生效版本；
     * 本节点只放「怎么读」的运行参数，不放任何业务正文。
     */
    private ContentVersioning contentVersioning = new ContentVersioning();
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
     * DTO 参数校验消息键 -> 文案。
     *
     * <p>Bean Validation 注解只引用 {@code {validation-xxx}} 形式的键；文案正文由
     * {@code application.yaml} / Nacos 提供，由
     * {@link AiAgentValidationMessageCustomizer} 在校验器初始化时注入。
     * 这样同一句校验提示只存在一份，改措辞不需要重新编译。
     */
    private Map<String, String> validationMessages = new LinkedHashMap<>();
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
        /**
         * 动作的结果口径标签（如「成功」）。配置后该动作必须落在带该枚举标签的结果字段上，
         * 用于排除失败记录；标签必须来自数据集自己的枚举字典，代码不内置任何结果词。
         */
        private String outcomeLabel;
    }

    /** 单条数据集能力线索：问句命中 terms 时，要求候选数据集具备 allOf / anyOf 语义角色。 */
    @Data
    public static class DatasetCapabilityCue {
        /** 线索词：问句包含其中任意一个即命中 */
        private List<String> terms = new ArrayList<>();
        /** 必须具备的全部语义角色 */
        private List<String> allOf = new ArrayList<>();
        /** 至少具备其一的语义角色 */
        private List<String> anyOf = new ArrayList<>();
        /** 多个候选都满足硬性要求时优先具备的语义角色（只排序，不排除） */
        private List<String> prefer = new ArrayList<>();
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
     * <p>唯一事实源是 {@code application.yaml} / Nacos，Java 侧不保留第二份编码副本；
     * 缺失时由 {@code AiAgentConfigValidator} 在启动期拦截。{@code readOnly} 是数仓专家
     * 可执行的动作白名单，{@code requireDatasetId} 是「执行前必须带 datasetId」的动作
     * （不含 {@link #query}，查询动作有自己的缺参提示文案），{@code legacyDirect} 是
     * V19 前的直连工具编码。
     */
    @Data
    public static class DatasetActionCodes {
        /** 数据集认知目录动作：一次返回摘要、推荐维度指标与字段语义 */
        private String catalog = "";
        /** 数据集列表动作 */
        private String list = "";
        /** 字段/维度指标推荐动作 */
        private String recommend = "";
        /** 聚合查询动作 */
        private String query = "";
        /** 数仓专家允许执行的只读动作白名单 */
        private List<String> readOnly = new ArrayList<>();
        /** 执行前必须带 datasetId 的动作（不含 query） */
        private List<String> requireDatasetId = new ArrayList<>();
        /** V19 前的直连数据集工具编码（保留兼容校验，已停用） */
        private List<String> legacyDirect = new ArrayList<>();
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
         * 调用模型网关时使用的业务场景标识。
         *
         * <p>场景标识用于网关侧计量与排障，属于环境事实；未配置由启动期校验拦截。
         */
        private String bizScene = "";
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
         * <p>支持 {@code {threshold}} 占位符，由编排层填入当前置信度阈值。Java 侧不再保留
         * 第二份正文；未配置由启动期校验拦截。
         */
        private String rewriteSystemPrompt = "";
        /**
         * 单次判定最多返回的候选意图条数。
         *
         * <p>与提示词里的候选条数口径共用同一个配置，避免提示词改了而代码仍按旧值截断。
         */
        private int maxCandidateOptions;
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
     * 路由回归评测配置。
     */
    @Data
    public static class RouteEval {
        /** 调用模型网关时使用的业务场景标识；未配置由启动期校验拦截。 */
        private String bizScene = "";
        /** 评测使用的模型别名；未配置由启动期校验拦截。 */
        private String modelAlias = "";
        /**
         * 评测系统提示词模板。
         *
         * <p>支持 {@code {agents}} 与 {@code {skills}} 占位符，分别渲染候选 Agent 与 Skill 目录；
         * 模板必须同时包含这两个占位符，缺失视为结构性配置错误。
         */
        private String systemPromptTemplate = "";
    }

    /**
     * 模型可见的反馈文案模板。
     *
     * <p>字段名是 ASCII 配置键；值可以是纯文本，也可以是 JSON 片段（工具结果回灌）。
     */
    @Data
    public static class ModelFeedback {
        /** 同一委派任务重复超限：结构化拒绝，终止重复烧 token */
        private String repeatDelegation = "";
        /** 同一子工具调用重复超限 */
        private String repeatToolCall = "";
        /** 子专家调用了未解锁/无权的工具 */
        private String toolNotUnlocked = "";
        /** 主管层越界调用领域工具：能力边界由 supervisor-blocked-tools 判定，这里只回结构化拒绝 */
        private String toolBlockedForRole = "";
        /** 把 Tool 当 Skill 加载 */
        private String skillIsTool = "";
        /** Skill 未挂载或未发布 */
        private String skillNotMounted = "";
        /** 委派目标不可用 */
        private String delegateTargetUnavailable = "";
        /** 非数仓专家缺少 classCode */
        private String missingClassCode = "";
        /** 数仓专家缺少 classCode：给出首选取数路径 */
        private String missingClassCodeForDataset = "";
        /** 数仓专家请求了非只读动作 */
        private String datasetReadOnlyActionsOnly = "";
        /** dw_dataset_query 缺少 datasetId */
        private String missingDatasetId = "";
        /** 其他数据集动作缺少 datasetId */
        private String missingDatasetIdForAction = "";
        /** 动作的 datasetId 不在本次可见清单内 */
        private String datasetIdNotVisible = "";
        /** 直连数仓工具缺少 datasetId */
        private String missingDatasetIdForTool = "";
        /** 直连数仓工具的 datasetId 不在本次可见清单内 */
        private String datasetIdNotVisibleForTool = "";
        /** 过滤取值不在数据集声明的枚举内 */
        private String enumValueNotDeclared = "";
        /** 过滤字段不是该数据集的物理列 */
        private String columnNotFound = "";
        /** 校验信号：回答含未填充占位符（行为由 Agent 提示词定义，代码只给信号） */
        private String placeholderSignal = "";
        /** 校验信号：尚未取得聚合结果（行为由 Agent 提示词定义） */
        private String missingAggregateSignal = "";
        /** 校验信号：本轮工具调用已达上限 */
        private String toolCapSignal = "";
        /** 子专家请求了不在其授权工具列表中的工具 */
        private String toolNotAuthorized = "";
        /** 工具下游不可用/超时时的回灌提示（为空则只返回 status 与 tool） */
        private String toolUnavailableHint = "";
    }

    /**
     * 确定性回答（用户可见）文案模板。
     *
     * <p>只允许「数值 / 列表 / 已渲染子块」三类占位符，避免模板退化成新的逻辑分支。
     * 字段名是 ASCII 配置键，值由编排层用运行时事实填充。
     *
     * <p>正文唯一事实源是 {@code application.yaml} / Nacos；Java 侧不再保留第二份文案，
     * 避免改配置后旧文案仍留在代码里误导维护者。
     */
    @Data
    public static class ContentVersioning {
        /**
         * 生效内容缓存时长（秒）。发布/回滚会主动失效，这个 TTL 只兜底
         * 「其他实例发布、本实例还没收到失效通知」的多副本场景。
         */
        private long cacheTtlSeconds;
        /**
         * 从当前绑定配置导入话术/消息草稿时写入审计流水的说明。
         * 为空表示不记录原因，审计仍保留动作、操作人与版本号。
         */
        private String importNote;
        /**
         * 既有管理入口（智能体/技能/工具）保存正文时写入审计流水的说明。
         * 为空表示不记录原因，审计仍保留动作、操作人与版本号。
         */
        private String syncNote;
    }

    @Data
    public static class AnswerTemplates {
        /** 单日/区间计数结论 */
        private String countAnswer = "";
        /** 单日范围描述 */
        private String scopeSingleDay = "";
        /** 区间范围描述（含首尾） */
        private String scopeRange = "";
        /** 区间按天统计：标题与表头 */
        private String rangeHeader = "";
        /** 区间按天统计：数据行 */
        private String rangeRow = "";
        /** 区间按天统计：合计 */
        private String rangeTotal = "";
        /** 条件无法映射：主句 */
        private String unresolvedHeader = "";
        /** 条件无法映射：单个条件的引用形式 */
        private String unresolvedConditionItem = "";
        /** 条件无法映射：数据集没有该字段 */
        private String unresolvedMissingField = "";
        /** 条件无法映射：字段存在但取值不在声明枚举内 */
        private String unresolvedBadEnum = "";
        /** 条件无法映射：字段存在但无法按该值过滤 */
        private String unresolvedBadValue = "";
        /** 条件无法映射：可用字段清单 */
        private String unresolvedAvailableFields = "";
        /** 条件无法映射：明确未生成结果 */
        private String unresolvedNoResult = "";
        /** 条件无法映射：缺字段时的建议 */
        private String unresolvedMissingFieldAdvice = "";
        /** 条件无法映射：取值不支持时的建议 */
        private String unresolvedBadValueAdvice = "";

        // ---- 用户角色/权限概览（确定性渲染） ----

        /** 权限概览标题；{realName} 由代码预渲染为「（姓名）」或空串 */
        private String accessOverviewTitle = "";
        /** 权限概览：账号状态行 */
        private String accessOverviewStatus = "";
        /** 权限概览：所属部门行 */
        private String accessOverviewDepartment = "";
        /** 权限概览：角色行 */
        private String accessOverviewRoles = "";
        /** 权限概览：角色组行 */
        private String accessOverviewRoleGroups = "";
        /** 权限概览：列表项分隔符（角色、角色组、权限明细） */
        private String accessOverviewListSeparator = "";
        /** 权限概览：真实姓名展示包装，{name} 为姓名 */
        private String accessOverviewRealName = "";
        /** 权限概览：功能权限合计（不含模块数） */
        private String accessOverviewPermissions = "";
        /** 权限概览：模块数后缀，接在合计行末尾 */
        private String accessOverviewPermissionsModules = "";
        /** 权限概览：单个模块明细行 */
        private String accessOverviewModule = "";
        /** 权限概览：超出展示上限后的省略提示 */
        private String accessOverviewModulesOmitted = "";
        /**
         * 权限概览：最多展示的模块数。
         *
         * <p>展示口径由配置决定，Java 侧不保留副本；缺失或非正数由启动期校验拦截。
         */
        private int accessOverviewMaxModules;
        /** 权限概览：状态为空时的占位 */
        private String accessOverviewUnknown = "";
        /** 权限概览：部门为空时的占位 */
        private String accessOverviewUnset = "";
        /** 权限概览：角色为空时的占位 */
        private String accessOverviewNone = "";
        /** 权限概览：角色组为空时的占位 */
        private String accessOverviewNoRoleGroup = "";
        /** 权限概览：模块无权限明细时的占位 */
        private String accessOverviewNoDetail = "";
        /** 权限概览：查询失败 */
        private String accessSummaryQueryFailed = "";
        /** 权限概览：未返回可核对数据 */
        private String accessSummaryNoData = "";

        // ---- 人员访问概览（确定性渲染） ----

        /** 人员访问概览：没有匹配用户 */
        private String usersEmpty = "";
        /** 人员访问概览：结论行 */
        private String usersHeader = "";
        /** 人员访问概览：命中动作路径时的记录描述 */
        private String usersRecordMatched = "";
        /** 人员访问概览：未区分动作时的记录描述 */
        private String usersRecordAny = "";
        /** 人员访问概览：模块次数缺失时的占位 */
        private String usersUnknownCount = "";
        /** 人员访问概览：用户名分隔符 */
        private String usersSeparator = "";
        /** 人员访问概览：用户名列表收尾 */
        private String usersListEnd = "";
        /** 人员访问概览：条件范围分隔符 */
        private String usersScopeSeparator = "";
        /** 人员访问概览：条件范围包装，{scope} 为已拼接的条件描述 */
        private String usersScopeWrapper = "";
        /** 人员访问概览：区间范围描述 */
        private String usersScopeRange = "";
        /** 人员访问概览：按用户模块明细标题 */
        private String usersModulesHeader = "";
        /**
         * 人员访问概览：动作口径（如「登录」）下按用户展开模块时的标题。
         * 动作过滤只用于确定「谁符合动作」，模块明细按时间范围内该用户的全部访问统计，
         * 因此不能复用带动作命中次数的标题，否则「访问 1 次」会和模块合计矛盾。
         */
        private String usersModulesHeaderAction = "";
        /** 人员访问概览：区间口径的时间描述 */
        private String usersPeriodRange = "";
        /** 人员访问概览：单日口径的时间描述 */
        private String usersPeriodDay = "";
        /** 人员访问概览：单个模块明细行 */
        private String usersModuleRow = "";
        /** 人员访问概览：脚注（{suffix} 为口径/动作范围等已渲染子块） */
        private String usersFooter = "";
        /** 人员访问概览：口径说明前缀 */
        private String usersDisclosure = "";
        /** 人员访问概览：动作路径无命中时的默认披露 */
        private String usersDisclosureFallback = "";
        /** 人员访问概览：动作范围说明 */
        private String usersActionScope = "";
        /** 人员访问概览：未声明动作字段且无配置策略时的口径说明 */
        private String usersNoActionField = "";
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
        private String cancelled = "";
        /** 用户选择「其他，我来补充说明」 */
        private String clarifySupplement = "";
        /** 意图不明确，需要用户二选一或补充 */
        private String clarifyAmbiguous = "";
        /** 子专家失败后主管如实转述 */
        private String delegationFailed = "";
        /** 同一委派任务重复超过上限 */
        private String delegationRepeatLimit = "";
        /** 编排异常且无异常消息时的兜底 */
        private String runFailed = "";
        /** 数仓专家没有数据集清单访问权限 */
        private String datasetNoAccess = "";
        /** 数据集清单读取失败 */
        private String datasetListUnavailable = "";
        /** 按天统计失败 */
        private String dailySeriesFailed = "";
        /** 子专家超过时长上限 */
        private String queryTimeout = "";
        /** 专家输出仍含未填充模板 */
        private String placeholderUnfilled = "";
        /** 查询条件无法映射到数据集字段 */
        private String conditionUnresolved = "";
        /** 数仓查询失败且无法确认数量 */
        private String countUnverifiedWithError = "";
        /** 尚未取得聚合结果，无法确认数量 */
        private String countUnverified = "";
        /** 最近一次数仓查询失败，不能把模型数字当结果 */
        private String latestQueryFailed = "";
        /** 非数仓专家工具调用失败 */
        private String toolCallFailed = "";
        /** 子智能体没有产出任何可回答内容 */
        private String subAgentIncomplete = "";
        /** 步数上限且未取得聚合结果，无法确认数量 */
        private String stepLimitUnverified = "";
        /** 步数上限且无可靠结果 */
        private String stepLimitNoResult = "";
        /** 熔断包装，{reason} 为熔断原因 */
        private String aborted = "";
        /** 熔断原因：用户主动停止 */
        private String abortUserCancelled = "";
        /** 熔断原因：Token 预算耗尽 */
        private String abortTokenBudget = "";
        /** 熔断原因：达到最大执行步数 */
        private String abortMaxSteps = "";
        /** 高危工具人工审批被拒绝 */
        private String approvalRejected = "";
    }

    /**
     * 澄清/确认交互词表。
     *
     * <p>字段名是 ASCII 配置键；值都是用户可见文案或用户可能输入的识别词。
     *
     * <p>词表与按钮文案的唯一事实源是 {@code application.yaml} / Nacos；Java 侧留空，
     * 避免「后端认一个词、前端发另一个词」的第二个副本。
     */
    @Data
    public static class Interaction {
        /** 确认类回复：命中即执行挂起的高危动作 */
        private List<String> confirmReplies = new ArrayList<>();
        /** 取消类回复：命中即丢弃挂起的动作 */
        private List<String> cancelReplies = new ArrayList<>();
        /** 前端确认按钮回传的文本；留空时回落到 confirmReplies 首项 */
        private String confirmReplyToken = "";
        /** 前端取消按钮回传的文本；留空时回落到 cancelReplies 首项 */
        private String cancelReplyToken = "";
        /** 确认卡「确认」按钮文案 */
        private String confirmButtonLabel = "";
        /** 确认卡「取消」按钮文案 */
        private String cancelButtonLabel = "";
        /** 澄清兜底项（id=OTHER）展示文案 */
        private String otherOptionLabel = "";
        /** 兜底项的兼容输入别名：用户输入这些也算选择了兜底项 */
        private List<String> otherReplyAliases = new ArrayList<>();
        /** 模型候选里以这些前缀开头的视为兜底项，不作为业务候选 */
        private List<String> otherLabelPrefixes = new ArrayList<>();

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

        public static final String CONTENT_TYPE_INVALID = "content-type-invalid";
        public static final String CONTENT_CODE_INVALID = "content-code-invalid";
        public static final String CONTENT_BODY_EMPTY = "content-body-empty";
        public static final String CONTENT_BODY_TOO_LONG = "content-body-too-long";
        public static final String CONTENT_VERSION_NOT_FOUND = "content-version-not-found";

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
                        item.getFallbackWhenEmpty(), item.getDisclosure(), item.getOutcomeLabel()));
            }
        }
        return map;
    }

    /**
     * 数据集能力线索的运行时形态。
     *
     * <p>配置层只负责承载词表；空线索、空角色规则在这里被丢弃，
     * 避免「配置写了一半」把全部候选数据集误排除。
     */
    public List<DatasetCapabilityRule> getDatasetCapabilityRules() {
        List<DatasetCapabilityRule> rules = new ArrayList<>();
        if (datasetCapabilityCues == null) {
            return rules;
        }
        for (DatasetCapabilityCue cue : datasetCapabilityCues) {
            if (cue == null) {
                continue;
            }
            DatasetCapabilityRule rule = new DatasetCapabilityRule(
                    cue.getTerms(), cue.getAllOf(), cue.getAnyOf(), cue.getPrefer());
            if (!rule.isEmpty()) {
                rules.add(rule);
            }
        }
        return rules;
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

    /**
     * 统一本体动作入口工具编码。
     *
     * <p>未配置返回空串：编码属于部署事实，代码不再内置兜底副本；缺失由
     * {@code AiAgentConfigValidator} 在启动期拦截，避免「配置写错了但服务照常跑」。
     */
    public String resolveOntologyDispatchToolCode() {
        return ontologyDispatchToolCode == null ? "" : ontologyDispatchToolCode.trim();
    }

    /** 该工具编码是否为统一本体动作入口。 */
    public boolean isOntologyDispatchTool(String toolCode) {
        return toolCode != null && matches(resolveOntologyDispatchToolCode(), toolCode);
    }

    /** 本体对象预览工具编码；未配置返回空串，由启动期校验拦截。 */
    public String resolveOntologyPreviewToolCode() {
        return ontologyPreviewToolCode == null ? "" : ontologyPreviewToolCode.trim();
    }

    /** 该工具编码是否为本体对象预览工具。 */
    public boolean isOntologyPreviewTool(String toolCode) {
        return toolCode != null && matches(resolveOntologyPreviewToolCode(), toolCode);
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

    /** 数据集认知目录动作编码；未配置返回空串，由启动期校验拦截。 */
    public String resolveDatasetCatalogAction() {
        return trimToEmpty(datasetActionCodes == null ? null : datasetActionCodes.getCatalog());
    }

    /** 数据集列表动作编码；未配置返回空串，由启动期校验拦截。 */
    public String resolveDatasetListAction() {
        return trimToEmpty(datasetActionCodes == null ? null : datasetActionCodes.getList());
    }

    /** 字段/维度指标推荐动作编码；未配置返回空串，由启动期校验拦截。 */
    public String resolveDatasetRecommendAction() {
        return trimToEmpty(datasetActionCodes == null ? null : datasetActionCodes.getRecommend());
    }

    /** 聚合查询动作编码；未配置返回空串，由启动期校验拦截。 */
    public String resolveDatasetQueryAction() {
        return trimToEmpty(datasetActionCodes == null ? null : datasetActionCodes.getQuery());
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

    private static String trimToEmpty(String value) {
        return value == null ? "" : value.trim();
    }

    private static boolean matches(String expected, String actual) {
        return expected != null && !expected.isBlank() && actual != null && expected.equalsIgnoreCase(actual.trim());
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

    /** 意图判定调用模型网关时的业务场景标识。 */
    public String resolveIntentBizScene() {
        return intent == null || intent.getBizScene() == null ? "" : intent.getBizScene().trim();
    }

    /** 有历史对话时的用户提示词模板；未配置返回空串，由启动期校验拦截。 */
    public String resolveUserPromptWithHistoryTemplate() {
        return intent == null || intent.getUserPromptWithHistoryTemplate() == null
                ? "" : intent.getUserPromptWithHistoryTemplate().trim();
    }

    /** 无历史对话时的用户提示词模板；未配置返回空串，由启动期校验拦截。 */
    public String resolveUserPromptWithoutHistoryTemplate() {
        return intent == null || intent.getUserPromptWithoutHistoryTemplate() == null
                ? "" : intent.getUserPromptWithoutHistoryTemplate().trim();
    }

    /** 路由回归评测的业务场景标识。 */
    public String resolveRouteEvalBizScene() {
        return routeEval == null || routeEval.getBizScene() == null ? "" : routeEval.getBizScene().trim();
    }

    /** 路由回归评测使用的模型别名。 */
    public String resolveRouteEvalModelAlias() {
        return routeEval == null || routeEval.getModelAlias() == null ? "" : routeEval.getModelAlias().trim();
    }

    /** 路由回归评测的系统提示词模板。 */
    public String resolveRouteEvalSystemPromptTemplate() {
        return routeEval == null || routeEval.getSystemPromptTemplate() == null
                ? "" : routeEval.getSystemPromptTemplate().trim();
    }

    /** 按消息键取参数校验文案；未配置返回空串，由启动期/覆盖测试拦截。 */
    public String resolveValidationMessage(String key) {
        if (key == null || validationMessages == null) {
            return "";
        }
        String value = validationMessages.get(key);
        return value == null ? "" : value.trim();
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
     * 工具来自注册表，两侧都是数据。词表唯一事实源是 {@code application.yaml} / Nacos。
     */
    @Data
    public static class Governance {
        /**
         * 风险等级等价词表：键为动作侧取值，值为工具侧取值。
         *
         * <p>配置里只需声明「不同名」的那部分（如 {@code LOW -> READ}），同名等级天然等价。
         */
        private Map<String, String> riskLevelEquivalents = new LinkedHashMap<>();

        /** 工具注册表认可的风险等级集合（写入校验与一致性检查共用）。 */
        private List<String> allowedToolRiskLevels = new ArrayList<>();

        /** 读取本体动作目录的路径（相对 ontology-service 基址）。 */
        private String actionCatalogPath = "";

        /** 动作目录所在服务的注册名（对应 {@link #getServiceUrls()} 的键）。 */
        private String actionCatalogService = "";

        /**
         * 技能动作的统一分派工具编码。
         *
         * <p>{@code targetType=SKILL} 的本体动作通过「调用一个已注册工具、由该工具按技能编码
         * 分派到具体技能」执行。治理报告据此判断技能是否真的具备执行通道；编码本身属于
         * 环境事实，放配置，不写进 Java。
         */
        private String skillDispatchTool = "";

        /**
         * 一致性检查的调用超时（毫秒）。
         *
         * <p>唯一事实源是 {@code ai-agent.tool-governance.timeout-ms}；Java 侧不保留副本，
         * 缺失或非正数由启动期校验拦截（0 会让 HTTP 客户端立即超时）。
         */
        private long timeoutMs;
    }

    @Data
    public static class Dag {
        /** 紧急回滚开关：关闭后统一走原有 ReAct 循环（默认值在 application.yaml）。 */
        private boolean enabled;
        private long nodeTimeoutMs;
        private String plannerLogicCode = "";
        private String synthesizerLogicCode = "";
        private String plannerSystemPrompt = "";
        private String synthesizerSystemPrompt = "";
        private int entityRecallTopK;
        private int dwTopN;
    }

}
