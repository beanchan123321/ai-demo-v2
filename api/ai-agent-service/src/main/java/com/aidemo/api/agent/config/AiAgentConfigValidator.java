package com.aidemo.api.agent.config;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.stereotype.Component;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * {@code ai-agent.*} 配置完整性校验。
 *
 * <p>背景：这些配置曾经在 {@link AiAgentProperties} 里各留一份 Java 默认值，与
 * {@code application.yaml} / Nacos 形成两份事实源。收敛后 Java 侧不再持有副本，
 * 于是「配置缺失」不能再靠代码里的旧值兜住，必须在这里显式暴露：
 *
 * <ul>
 *   <li><b>结构性必需项</b>（服务地址、Agent 编码、工具编码、动作词表、交互词表、
 *       治理口径、数值安全阀）：缺失或越界时服务根本无法正确工作，启动期直接失败，
 *       而不是运行时输出空串、立即超时或把请求发到错误的地方。</li>
 *   <li><b>纯文案段</b>（{@code messages} / {@code feedback} / {@code answerTemplates}）：
 *       缺失只影响措辞，不影响链路可用性，因此记录错误日志但不阻断启动；同时由
 *       {@code AiAgentPropertiesBindingTest} 在构建期断言真实 {@code application.yaml}
 *       已补齐全部文案，避免把「降级」当成常态。</li>
 * </ul>
 *
 * <p>校验只描述「哪些位置必须有值」，不描述任何业务话术或业务编码：新增字段时
 * 按同样规则自动生效，换业务域不需要改这里。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AiAgentConfigValidator implements InitializingBean {

    /** 允许为空的文案键：语义上「空」本身就是一种有效取值。 */
    private static final List<String> OPTIONAL_TEXT_KEYS = List.of(
            "feedback.toolUnavailableHint",
            "interaction.confirmReplyToken",
            "interaction.cancelReplyToken");

    private final AiAgentProperties properties;

    @Override
    public void afterPropertiesSet() {
        List<String> missing = new ArrayList<>();
        validateInfrastructure(missing);
        validateAgentCodes(missing);
        validateDatasetActionCodes(missing);
        validateInteraction(missing);
        validateGovernance(missing);
        validatePromptFragments(missing);
        validateIntent(missing);
        validateRouteEval(missing);
        validateValidationMessages(missing);
        validateNumericRanges(missing);

        if (!missing.isEmpty()) {
            throw new IllegalStateException("ai-agent 配置不完整，服务拒绝启动："
                    + String.join(", ", missing)
                    + "。请在 application.yaml 或 Nacos ai-agent-service.yaml 中补齐；"
                    + "Java 侧不再保留第二份默认值。");
        }

        List<String> blankText = new ArrayList<>();
        collectBlankStrings("messages", properties.getMessages(), blankText);
        collectBlankStrings("feedback", properties.getFeedback(), blankText);
        collectBlankStrings("answerTemplates", properties.getAnswerTemplates(), blankText);
        collectBlankStrings("errorMessages", properties.getErrorMessages(), blankText);
        blankText.removeAll(OPTIONAL_TEXT_KEYS);
        if (!blankText.isEmpty()) {
            log.error("ai-agent 文案配置为空，相关场景会输出空串：{}；请在 application.yaml / Nacos 中补齐",
                    String.join(", ", blankText));
        }
    }

    private void validateInfrastructure(List<String> missing) {
        requireText(missing, "ai-agent.ai-gateway-url", properties.getAiGatewayUrl());
        requireEntries(missing, "ai-agent.service-urls", properties.getServiceUrls());
        requireEntries(missing, "ai-agent.allowed-tool-services", properties.getAllowedToolServices());
        for (String service : properties.getAllowedToolServices() == null
                ? List.<String>of() : properties.getAllowedToolServices()) {
            if (service != null && !service.isBlank() && properties.resolveServiceUrl(service) == null) {
                missing.add("ai-agent.service-urls." + service);
            }
        }
    }

    private void validateAgentCodes(List<String> missing) {
        requireText(missing, "ai-agent.dataset-specialist-code", properties.getDatasetSpecialistCode());
        requireText(missing, "ai-agent.user-access-specialist-code", properties.getUserAccessSpecialistCode());
        requireText(missing, "ai-agent.ontology-dispatch-tool-code", properties.getOntologyDispatchToolCode());
        requireText(missing, "ai-agent.ontology-preview-tool-code", properties.getOntologyPreviewToolCode());
        requireEntries(missing, "ai-agent.dataset-ontology-tool-codes", properties.getDatasetOntologyToolCodes());
        requireEntries(missing, "ai-agent.ontology-dispatch-specialist-codes",
                properties.getOntologyDispatchSpecialistCodes());
    }

    private void validateDatasetActionCodes(List<String> missing) {
        AiAgentProperties.DatasetActionCodes codes = properties.getDatasetActionCodes();
        if (codes == null) {
            missing.add("ai-agent.dataset-action-codes");
            return;
        }
        requireText(missing, "ai-agent.dataset-action-codes.catalog", codes.getCatalog());
        requireText(missing, "ai-agent.dataset-action-codes.list", codes.getList());
        requireText(missing, "ai-agent.dataset-action-codes.recommend", codes.getRecommend());
        requireText(missing, "ai-agent.dataset-action-codes.query", codes.getQuery());
        requireEntries(missing, "ai-agent.dataset-action-codes.read-only", codes.getReadOnly());
        requireEntries(missing, "ai-agent.dataset-action-codes.require-dataset-id", codes.getRequireDatasetId());
        requireEntries(missing, "ai-agent.dataset-action-codes.legacy-direct", codes.getLegacyDirect());
    }

    private void validateInteraction(List<String> missing) {
        AiAgentProperties.Interaction interaction = properties.getInteraction();
        if (interaction == null) {
            missing.add("ai-agent.interaction");
            return;
        }
        requireEntries(missing, "ai-agent.interaction.confirm-replies", interaction.getConfirmReplies());
        requireEntries(missing, "ai-agent.interaction.cancel-replies", interaction.getCancelReplies());
        requireEntries(missing, "ai-agent.interaction.other-reply-aliases", interaction.getOtherReplyAliases());
        requireEntries(missing, "ai-agent.interaction.other-label-prefixes", interaction.getOtherLabelPrefixes());
        requireText(missing, "ai-agent.interaction.confirm-button-label", interaction.getConfirmButtonLabel());
        requireText(missing, "ai-agent.interaction.cancel-button-label", interaction.getCancelButtonLabel());
        requireText(missing, "ai-agent.interaction.other-option-label", interaction.getOtherOptionLabel());
    }

    private void validateGovernance(List<String> missing) {
        AiAgentProperties.Governance governance = properties.getToolGovernance();
        if (governance == null) {
            missing.add("ai-agent.tool-governance");
            return;
        }
        requireEntries(missing, "ai-agent.tool-governance.risk-level-equivalents",
                governance.getRiskLevelEquivalents());
        requireEntries(missing, "ai-agent.tool-governance.allowed-tool-risk-levels",
                governance.getAllowedToolRiskLevels());
        requireText(missing, "ai-agent.tool-governance.action-catalog-path", governance.getActionCatalogPath());
        requireText(missing, "ai-agent.tool-governance.action-catalog-service", governance.getActionCatalogService());
        requireText(missing, "ai-agent.tool-governance.skill-dispatch-tool", governance.getSkillDispatchTool());
    }

    private void validatePromptFragments(List<String> missing) {
        Map<String, AiAgentProperties.PromptFragment> fragments = properties.getPromptFragments();
        if (fragments == null) {
            return;
        }
        fragments.forEach((id, fragment) -> {
            if (fragment == null || fragment.getText() == null || fragment.getText().isBlank()) {
                missing.add("ai-agent.prompt-fragments." + id + ".text");
            }
        });
    }

    /**
     * 意图判定配置：提示词正文与模型场景属于环境事实，Java 侧不再保留兜底正文。
     *
     * <p>模型别名链允许为空——空链表示「跳过模型判定、回退原始问句」，这是显式支持的
     * 降级路径，因此不在此拦截。
     */
    private void validateIntent(List<String> missing) {
        AiAgentProperties.Intent intent = properties.getIntent();
        if (intent == null) {
            missing.add("ai-agent.intent");
            return;
        }
        requireText(missing, "ai-agent.intent.biz-scene", intent.getBizScene());
        requireText(missing, "ai-agent.intent.rewrite-system-prompt", intent.getRewriteSystemPrompt());
        requireText(missing, "ai-agent.intent.user-prompt-with-history-template",
                intent.getUserPromptWithHistoryTemplate());
        requireText(missing, "ai-agent.intent.user-prompt-without-history-template",
                intent.getUserPromptWithoutHistoryTemplate());
        requirePositive(missing, "ai-agent.intent.max-candidate-options", intent.getMaxCandidateOptions());
    }

    /**
     * 路由评测配置：场景、模型别名与提示词模板全部外置。
     *
     * <p>模板必须同时包含 {@code {agents}} 与 {@code {skills}}：缺任一个，评测时目录会
     * 静默缺失，指标失真却看不出来，因此当作结构性配置错误在启动期拦截。
     */
    private void validateRouteEval(List<String> missing) {
        AiAgentProperties.RouteEval routeEval = properties.getRouteEval();
        if (routeEval == null) {
            missing.add("ai-agent.route-eval");
            return;
        }
        requireText(missing, "ai-agent.route-eval.biz-scene", routeEval.getBizScene());
        requireText(missing, "ai-agent.route-eval.model-alias", routeEval.getModelAlias());
        requireText(missing, "ai-agent.route-eval.system-prompt-template", routeEval.getSystemPromptTemplate());
        String template = routeEval.getSystemPromptTemplate();
        if (template != null && !template.isBlank()) {
            if (!template.contains("{agents}")) {
                missing.add("ai-agent.route-eval.system-prompt-template.{agents}");
            }
            if (!template.contains("{skills}")) {
                missing.add("ai-agent.route-eval.system-prompt-template.{skills}");
            }
        }
    }

    /**
     * DTO 校验文案：注解里只写消息键，正文必须能在配置里找到。
     *
     * <p>键集合由 {@link ValidationMessageKeys} 从 DTO 注解反射收集，这里不维护第二份清单；
     * 新增 DTO 字段即自动纳入校验，缺键会在启动期暴露，而不是等用户提交表单时才抛
     * 「Unable to find property」。
     */
    private void validateValidationMessages(List<String> missing) {
        for (String key : ValidationMessageKeys.collect()) {
            if (properties.resolveValidationMessage(key).isEmpty()) {
                missing.add("ai-agent.validation-messages." + key);
            }
        }
    }

    /**
     * 数值配置的范围校验。
     *
     * <p>这些字段过去在 Java 里有默认值，等于「配置缺失时也能跑」。收敛后默认值是 0，
     * 直接跑会表现为「缓存永久关闭 / 请求立即超时 / 明细全部被截断」这类难以定位的故障，
     * 因此必须在启动期把它们挡下来。校验只声明「必须是正数 / 阈值区间」，不绑定具体业务取值。
     */
    private void validateNumericRanges(List<String> missing) {
        requirePositive(missing, "ai-agent.default-tenant-id", properties.getDefaultTenantId());
        requirePositive(missing, "ai-agent.tool-cache-ttl-ms", properties.getToolCacheTtlMs());
        requirePositive(missing, "ai-agent.token-budget-per-run", properties.getTokenBudgetPerRun());
        requirePositive(missing, "ai-agent.tool-timeout-ms", properties.getToolTimeoutMs());
        requirePositive(missing, "ai-agent.ai-chat-timeout-ms", properties.getAiChatTimeoutMs());

        double threshold = properties.getRewriteConfidenceThreshold();
        if (!(threshold > 0.0d && threshold <= 1.0d)) {
            missing.add("ai-agent.rewrite-confidence-threshold");
        }

        AiAgentProperties.AnswerTemplates templates = properties.getAnswerTemplates();
        if (templates != null) {
            requirePositive(missing, "ai-agent.answer-templates.access-overview-max-modules",
                    templates.getAccessOverviewMaxModules());
        }

        AiAgentProperties.Governance governance = properties.getToolGovernance();
        if (governance != null) {
            requirePositive(missing, "ai-agent.tool-governance.timeout-ms", governance.getTimeoutMs());
        }

        AiAgentProperties.ContentVersioning contentVersioning = properties.getContentVersioning();
        if (contentVersioning != null) {
            requirePositive(missing, "ai-agent.content-versioning.cache-ttl-seconds",
                    contentVersioning.getCacheTtlSeconds());
        }
    }

    private static void requireText(List<String> missing, String key, String value) {
        if (value == null || value.isBlank()) {
            missing.add(key);
        }
    }

    private static void requireEntries(List<String> missing, String key, Collection<?> value) {
        if (value == null || value.isEmpty()) {
            missing.add(key);
        }
    }

    private static void requireEntries(List<String> missing, String key, Map<?, ?> value) {
        if (value == null || value.isEmpty()) {
            missing.add(key);
        }
    }

    private static void requirePositive(List<String> missing, String key, long value) {
        if (value <= 0L) {
            missing.add(key);
        }
    }

    /**
     * 收集纯文案段里的空字段。
     *
     * <p>只按「String 字段必须有值」这一条通用规则遍历，不维护字段名单：
     * 新增文案字段自动纳入检查，避免校验器变成第二份字段清单。
     */
    private static void collectBlankStrings(String prefix, Object section, List<String> blank) {
        if (section == null) {
            blank.add(prefix);
            return;
        }
        for (Field field : section.getClass().getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers()) || field.isSynthetic()) {
                continue;
            }
            if (field.getType() != String.class) {
                continue;
            }
            field.setAccessible(true);
            try {
                String value = (String) field.get(section);
                if (value == null || value.isBlank()) {
                    blank.add(prefix + "." + toKebabCase(field.getName()));
                }
            } catch (IllegalAccessException e) {
                blank.add(prefix + "." + field.getName() + "(不可读取)");
            }
        }
    }

    private static String toKebabCase(String camel) {
        StringBuilder out = new StringBuilder(camel.length() + 8);
        for (int i = 0; i < camel.length(); i++) {
            char ch = camel.charAt(i);
            if (Character.isUpperCase(ch) && i > 0) {
                out.append('-');
            }
            out.append(Character.toLowerCase(ch));
        }
        return out.toString();
    }
}
