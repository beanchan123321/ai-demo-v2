package com.aidemo.api.agent.config;

import com.aidemo.api.agent.service.ActionTokenPolicy;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * ai-agent-service 运行时配置属性。
 */
@Data
@Component
@ConfigurationProperties(prefix = "ai-agent")
@SuppressWarnings("java:S9438")
public class AiAgentProperties {

    private long defaultTenantId = 1L;
    private String aiGatewayUrl = "http://ai-gateway-service:8093";
    private String kbServiceUrl = "http://kb-service:8092";
    private String monitorServiceUrl = "http://monitor-service:8091";
    private String ontologyServiceUrl = "http://ontology-service:8095";
    private String adminApiUrl = "http://admin-api:8082";
    private String dataWarehouseUrl = "http://data-warehouse:9087";
    private int tokenBudgetPerRun = 32000;
    private int toolTimeoutMs = 15000;
    /** AI 推理读超时（毫秒）：模型生成耗时常超过工具超时，必须独立配置 */
    private int aiChatTimeoutMs = 60000;
    private String rewriteModelAlias = "intent-fast";
    private double rewriteConfidenceThreshold = 0.7;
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
    /** 允许直接调用 ontology_action_dispatch 的领域专家编码（能力边界，配置项）。 */
    private List<String> ontologyDispatchSpecialistCodes =
            new ArrayList<>(List.of("dw-data-specialist", "admin-ops-specialist", "kb-qa-specialist"));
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

    /** 转成查询用的字典，忽略缺 token 或 uri 的条目。 */
    public Map<String, String> getActionUriTokenMap() {
        Map<String, String> map = new LinkedHashMap<>();
        getActionTokenPolicies().forEach((term, policy) -> map.put(term, policy.uri()));
        return map;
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

}
