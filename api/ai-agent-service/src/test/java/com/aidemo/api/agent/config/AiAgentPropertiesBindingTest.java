package com.aidemo.api.agent.config;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.PropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.ClassPathResource;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 配置绑定回归：{@code ai-agent.*} 必须能从真实 application.yaml 绑定成功。
 *
 * <p>历史故障：动作词字典曾写成 {@code Map<String,String>} 且以中文作 key，
 * Spring Boot 属性名只允许 ASCII，启动时抛 ConverterNotFoundException，
 * 单测全绿但容器起不来。这里直接加载仓库里的 application.yaml 走一遍真实绑定。
 */
class AiAgentPropertiesBindingTest {

    @Test
    @DisplayName("application.yaml 可绑定为 AiAgentProperties，且动作词字典完整")
    void applicationYamlBindsToProperties() throws Exception {
        StandardEnvironment environment = new StandardEnvironment();
        List<PropertySource<?>> sources =
                new YamlPropertySourceLoader().load("application", new ClassPathResource("application.yaml"));
        assertFalse(sources.isEmpty(), "必须加载到 application.yaml");
        sources.forEach(source -> environment.getPropertySources().addLast(source));

        AiAgentProperties properties = Binder.get(environment)
                .bind("ai-agent", Bindable.of(AiAgentProperties.class))
                .orElseThrow(() -> new IllegalStateException("ai-agent 配置绑定失败"));

        assertNotNull(properties);
        // 工具目标服务地址全部来自配置；执行器按 target_service 查表，不再有服务编码分支
        assertEquals("http://ontology-service:8095", properties.resolveServiceUrl("ontology-service"));
        assertTrue(properties.isAllowedToolService("admin-api"));
        assertFalse(properties.isAllowedToolService("169.254.169.254"));
        assertTrue(properties.isBuiltinToolCode("ontology_list_classes"));
        assertFalse(properties.isBuiltinToolCode("custom_user_query"));
        assertTrue(properties.isCacheableToolCode("ontology_list_classes"));
        assertFalse(properties.isCacheableToolCode("ontology_action_dispatch"));

        Map<String, String> tokens = properties.getActionUriTokenMap();
        assertEquals("login", tokens.get("登录"));
        assertEquals("login", tokens.get("登陆"));
        assertEquals("logout", tokens.get("登出"));
        assertEquals("logout", tokens.get("退出登录"));

        // 动作结果口径同样来自配置：登录只统计带「成功」标签的记录，不回退到活跃用户；
        // 登出不声明结果标签。代码只解释策略，不内置任何结果词。
        assertTrue(properties.getActionTokenPolicies().get("登录").requiresOutcome());
        assertEquals("成功", properties.getActionTokenPolicies().get("登录").outcomeLabel());
        assertFalse(properties.getActionTokenPolicies().get("登录").fallbackToActiveUsers());
        assertFalse(properties.getActionTokenPolicies().get("登出").requiresOutcome());
        assertFalse(properties.getActionTokenPolicies().get("登出").fallbackToActiveUsers());

        // 内容版本化的运行参数与审计说明来自配置，Java 侧不保留默认值
        assertTrue(properties.getContentVersioning().getCacheTtlSeconds() > 0);
        assertFalse(properties.getContentVersioning().getSyncNote().isBlank());
        assertFalse(properties.getContentVersioning().getImportNote().isBlank());

        // 能力 -> 承接专家由配置决定
        assertEquals("dw-data-specialist", properties.agentForCapability("dataset_field_explanation"));
        assertEquals("dw-data-specialist", properties.agentForCapability("dataset_user_activity"));
        assertNull(properties.agentForCapability("not_configured_capability"));

        // 主管层能力边界来自配置；「什么问句委派给谁」属于提示词内容，不在代码/此配置里重复
        assertTrue(properties.isSupervisorBlockedTool("ontology_preview_objects"));
        assertFalse(properties.isSupervisorBlockedTool("ontology_list_actions"));

        // 承接 Agent 编码属于部署事实：代码不再出现 dw-data-specialist / admin-ops-specialist 字面量
        assertEquals("dw-data-specialist", properties.getDatasetSpecialistCode());
        assertEquals("admin-ops-specialist", properties.getUserAccessSpecialistCode());
        assertTrue(properties.getOntologyDispatchSpecialistCodes().contains("kb-qa-specialist"));

        // 本体工具编码与数仓专家可用工具集合来自配置：编排层只按配置识别，不写死编码
        assertEquals("ontology_action_dispatch", properties.resolveOntologyDispatchToolCode());
        assertTrue(properties.isOntologyDispatchTool("ontology_action_dispatch"));
        assertFalse(properties.isOntologyDispatchTool("ontology_preview_objects"));
        assertEquals("ontology_preview_objects", properties.resolveOntologyPreviewToolCode());
        assertTrue(properties.isOntologyPreviewTool("ontology_preview_objects"));
        assertFalse(properties.isOntologyPreviewTool("ontology_action_dispatch"));
        assertTrue(properties.isDatasetOntologyTool("ontology_action_dry_run"));
        assertFalse(properties.isDatasetOntologyTool("admin_role_list"));

        // 数据集动作词表同样来自配置：只读白名单、缺参校验与目录/查询/推荐动作都不写死在代码里
        assertEquals("dw_dataset_catalog", properties.resolveDatasetCatalogAction());
        assertEquals("dw_dataset_list", properties.resolveDatasetListAction());
        assertEquals("dw_dataset_recommend", properties.resolveDatasetRecommendAction());
        assertEquals("dw_dataset_query", properties.resolveDatasetQueryAction());
        assertTrue(properties.isDatasetQueryAction("dw_dataset_query"));
        assertTrue(properties.isDatasetReadAction("dw_dataset_fields"));
        assertFalse(properties.isDatasetReadAction("admin_role_list"));
        assertTrue(properties.isDatasetActionRequiringDatasetId("dw_dataset_schema"));
        assertFalse(properties.isDatasetActionRequiringDatasetId("dw_dataset_query"),
                "查询动作有独立的缺参提示，不并入通用缺参分支");
        assertTrue(properties.needsDatasetId("dw_dataset_query"));
        assertTrue(properties.isLegacyDirectDatasetTool("dw_ai_query"));
        assertFalse(properties.isLegacyDirectDatasetTool("dw_dataset_query"));

        // 通用提示词片段同样来自配置：一条规则只维护一份，追加条件用工具绑定表达
        Map<String, AiAgentProperties.PromptFragment> fragments = properties.getPromptFragments();
        assertNotNull(fragments);
        AiAgentProperties.PromptFragment discovery = fragments.get("ontology-discovery");
        assertNotNull(discovery, "本体类发现规则必须由配置承载，不再往每条提示词里复制");
        assertFalse(discovery.getText().isBlank());
        assertTrue(discovery.getText().contains("ontology_list_classes"));
        assertEquals(List.of("ontology_list_classes"), discovery.getWhenTools());
        assertFalse(discovery.getText().startsWith("6."),
                "片段正文不带序号，避免各 Agent 结构不同时出现断号或重号");

        // 模型可见反馈文案来自配置模板，占位符必须保留给代码填充运行时事实
        AiAgentProperties.ModelFeedback feedback = properties.getFeedback();
        assertNotNull(feedback);
        assertTrue(feedback.getRepeatDelegation().contains("{times}"));
        assertTrue(feedback.getRepeatToolCall().contains("{times}"));
        assertTrue(feedback.getToolBlockedForRole().contains("{tool}"));
        assertTrue(feedback.getMissingAggregateSignal().contains("{id}"));
        assertTrue(feedback.getEnumValueNotDeclared().contains("{options}"));
        assertTrue(feedback.getColumnNotFound().contains("{columns}"));
        assertFalse(feedback.getPlaceholderSignal().isBlank());

        // 用户可见的确定性回答文案同样来自配置模板，代码只填运行时事实
        AiAgentProperties.AnswerTemplates answerTemplates = properties.getAnswerTemplates();
        assertNotNull(answerTemplates);
        assertTrue(answerTemplates.getCountAnswer().contains("{count}"));
        assertTrue(answerTemplates.getRangeHeader().contains("| 日期 | 条数 |"));
        assertTrue(answerTemplates.getRangeRow().contains("{day}"));
        assertTrue(answerTemplates.getUnresolvedBadEnum().contains("{options}"));
        assertFalse(answerTemplates.getUnresolvedNoResult().isBlank());

        // 权限概览与人员访问概览的模板同样来自 application.yaml
        assertTrue(answerTemplates.getAccessOverviewTitle().contains("{username}"));
        assertTrue(answerTemplates.getAccessOverviewPermissionsModules().contains("{modules}"));
        assertEquals("、", answerTemplates.getAccessOverviewListSeparator());
        assertTrue(answerTemplates.getAccessOverviewRealName().contains("{name}"));
        assertEquals(8, answerTemplates.getAccessOverviewMaxModules());
        assertTrue(answerTemplates.getUsersHeader().contains("{count}"));
        assertTrue(answerTemplates.getUsersModuleRow().contains("{module}"));
        assertTrue(answerTemplates.getUsersFooter().contains("{suffix}"));
        assertFalse(answerTemplates.getUsersUnknownCount().isBlank());
        assertTrue(answerTemplates.getUsersScopeWrapper().contains("{scope}"));

        // 流程节点话术（取消/澄清/失败/熔断/审批）与模型可见的未授权工具提示同样来自配置；
        // 占位符必须保留，代码只负责填运行时事实。
        AiAgentProperties.Messages messages = properties.getMessages();
        assertNotNull(messages);
        assertFalse(messages.getCancelled().isBlank());
        assertFalse(messages.getClarifyAmbiguous().isBlank());
        assertTrue(messages.getDelegationFailed().contains("{reason}"));
        assertTrue(messages.getDelegationRepeatLimit().contains("{times}"));
        assertTrue(messages.getQueryTimeout().contains("{seconds}"));
        assertTrue(messages.getAborted().contains("{reason}"));
        assertTrue(messages.getAbortTokenBudget().contains("{budget}"));
        assertTrue(messages.getAbortMaxSteps().contains("{steps}"));
        assertTrue(messages.getApprovalRejected().contains("{tool}"));
        assertFalse(feedback.getToolNotAuthorized().isBlank());
        assertTrue(answerTemplates.getUsersScopeRange().contains("{start}"));
        assertTrue(answerTemplates.getUsersScopeRange().contains("{end}"));

        // 澄清/确认交互词表同样来自配置：识别词与展示文案共用一个事实源
        AiAgentProperties.Interaction interaction = properties.getInteraction();
        assertNotNull(interaction);
        assertTrue(interaction.getConfirmReplies().contains("确认"));
        assertTrue(interaction.getCancelReplies().contains("取消"));
        assertEquals("确认", interaction.resolveConfirmReplyToken());
        assertEquals("取消", interaction.resolveCancelReplyToken());
        assertFalse(interaction.getConfirmButtonLabel().isBlank());
        assertFalse(interaction.getCancelButtonLabel().isBlank());
        assertEquals("其他（我来补充说明）", interaction.getOtherOptionLabel());
        assertTrue(interaction.getOtherReplyAliases().contains("其他"));
        assertTrue(interaction.getOtherLabelPrefixes().contains("其他"));

        // 回传 token 留空时回落到识别词首项，避免只改一半配置导致前端发出的词识别不到。
        // 识别词本身来自配置：这里显式传入，验证的是「回落规则」而不是 Java 里的默认词表。
        AiAgentProperties.Interaction fallback = new AiAgentProperties.Interaction();
        fallback.setConfirmReplies(interaction.getConfirmReplies());
        fallback.setCancelReplies(interaction.getCancelReplies());
        fallback.setConfirmReplyToken("  ");
        fallback.setCancelReplyToken("");
        assertEquals("确认", fallback.resolveConfirmReplyToken());
        assertEquals("取消", fallback.resolveCancelReplyToken());

        // 意图判定配置：提示词、问候语快捷路径与模型降级链都属于环境事实，必须能从 yaml 绑定
        AiAgentProperties.Intent intent = properties.getIntent();
        assertNotNull(intent);
        assertFalse(intent.getRewriteSystemPrompt().isBlank());
        assertTrue(intent.getRewriteSystemPrompt().contains("{threshold}"));
        assertTrue(intent.getUserPromptWithHistoryTemplate().contains("{history}"));
        assertTrue(intent.getUserPromptWithHistoryTemplate().contains("{question}"));
        assertTrue(intent.getUserPromptWithoutHistoryTemplate().contains("{question}"));
        assertEquals(List.of("intent-fast"), properties.resolveRewriteModelAliases());
        assertTrue(properties.resolveQuickGreetings().isEmpty(),
                "默认空问候语集合表示意图识别完全交给模型");
        assertEquals("", properties.getRewriteModelAlias(),
                "旧单模型键默认留空，避免代码内置模型别名");

        // 意图业务场景与候选条数同样外置：提示词口径与代码截断共用同一个配置值
        assertEquals("agent-query-rewrite", properties.resolveIntentBizScene());
        assertEquals(2, properties.getIntent().getMaxCandidateOptions());
        assertTrue(properties.getIntent().getRewriteSystemPrompt().contains("{maxCandidates}"),
                "提示词模板里的候选条数必须引用同一配置占位符");

        // 路由回归评测：场景、模型别名与提示词模板都来自配置，Java 侧不再保留正文
        AiAgentProperties.RouteEval routeEval = properties.getRouteEval();
        assertNotNull(routeEval);
        assertEquals("route-eval", properties.resolveRouteEvalBizScene());
        assertEquals("intent-fast", properties.resolveRouteEvalModelAlias());
        String routeTemplate = properties.resolveRouteEvalSystemPromptTemplate();
        assertTrue(routeTemplate.contains("{agents}"), "评测模板必须渲染 Agent 目录");
        assertTrue(routeTemplate.contains("{skills}"), "评测模板必须渲染 Skill 目录");

        // DTO 校验文案：注解只写键，正文统一由 validation-messages 提供
        assertFalse(properties.getValidationMessages().isEmpty());
        assertEquals("id 不能为空", properties.resolveValidationMessage("validation-id-required"));
        assertEquals("", properties.resolveValidationMessage("not-configured-key"),
                "未知键返回空串，由启动期校验拦截而不是运行时抛异常");

        // 接口层错误文案来自配置：同一语义只有一个键，模板占位符留给代码填运行时事实
        AiAgentProperties.ErrorMessages errorMessages = properties.getErrorMessages();
        assertNotNull(errorMessages);
        Map<String, String> errorMap = errorMessages.asMap();
        assertEquals("运行记录不存在", errorMap.get(AiAgentProperties.ErrorMessages.RUN_NOT_FOUND));
        assertTrue(errorMap.get(AiAgentProperties.ErrorMessages.TOOL_NOT_PERMITTED).contains("{tool}"));
        assertTrue(errorMap.get(AiAgentProperties.ErrorMessages.TOOL_PERMISSION_MISSING).contains("{permission}"));
        assertTrue(errorMap.get(AiAgentProperties.ErrorMessages.DOWNSTREAM_TOOL_FAILED).contains("{reason}"));
        assertTrue(errorMap.get(AiAgentProperties.ErrorMessages.AGENT_CODE_EXISTS).contains("{code}"));
        assertFalse(errorMap.get(AiAgentProperties.ErrorMessages.RUN_HINT_APPROVAL_REJECTED).isBlank());
        assertFalse(errorMap.get(AiAgentProperties.ErrorMessages.RUN_HINT_DOWNSTREAM_TOOL_FAILED).isBlank());
        assertFalse(errorMap.get(AiAgentProperties.ErrorMessages.RUN_HINT_SKILL_TOOL_FAILED).isBlank());
        assertEquals(errorMap.size(), errorMap.values().stream().filter(v -> v != null && !v.isBlank()).count());
    }

    @Test
    @DisplayName("error-messages 的 kebab-case 键可绑定到字段，改配置即改文案")
    void errorMessagesBindFromKebabCaseKeys() {
        StandardEnvironment environment = new StandardEnvironment();
        Map<String, Object> overrides = Map.of(
                "ai-agent.error-messages.run-not-found", "自定义：运行不存在",
                "ai-agent.error-messages.tool-not-permitted", "无权使用 {tool}",
                "ai-agent.error-messages.run-hint-approval-rejected", "审批已拒绝");
        environment.getPropertySources().addFirst(
                new org.springframework.core.env.MapPropertySource("test", overrides));

        AiAgentProperties properties = Binder.get(environment)
                .bind("ai-agent", Bindable.of(AiAgentProperties.class))
                .orElseThrow(() -> new IllegalStateException("ai-agent 配置绑定失败"));

        assertEquals("自定义：运行不存在", properties.getErrorMessages().getRunNotFound());
        assertEquals("无权使用 {tool}", properties.getErrorMessages().getToolNotPermitted());
        assertEquals("审批已拒绝", properties.getErrorMessages().getRunHintApprovalRejected());
    }

    @Test
    @DisplayName("intent 模型降级链去空去重且兼容旧单模型键")
    void intentAliasChainKeepsOrderAndFallsBackToLegacyKey() {
        AiAgentProperties properties = new AiAgentProperties();
        properties.getIntent().setRewriteModelAliases(
                java.util.Arrays.asList(" primary ", "", "backup", "primary", null));
        assertEquals(List.of("primary", "backup"), properties.resolveRewriteModelAliases(),
                "去空去重后保持配置顺序，作为降级顺序");

        AiAgentProperties legacyOnly = new AiAgentProperties();
        legacyOnly.setRewriteModelAlias(" legacy-model ");
        assertEquals(List.of("legacy-model"), legacyOnly.resolveRewriteModelAliases(),
                "未配置新键时兼容旧的单模型键");

        AiAgentProperties neither = new AiAgentProperties();
        assertTrue(neither.resolveRewriteModelAliases().isEmpty(),
                "两处都未配置时返回空链，由调用方走显式兜底");
    }

    @Test
    @DisplayName("统一动作入口与数仓本体工具集合可被配置覆盖")
    void ontologyToolCodesAreConfigDriven() {
        StandardEnvironment environment = new StandardEnvironment();
        Map<String, Object> overrides = Map.of(
                "ai-agent.ontology-dispatch-tool-code", "custom_dispatch_entry",
                "ai-agent.ontology-preview-tool-code", "custom_preview_entry",
                "ai-agent.dataset-ontology-tool-codes[0]", "custom_dispatch_entry",
                "ai-agent.dataset-ontology-tool-codes[1]", "custom_preview_entry");
        environment.getPropertySources().addFirst(
                new org.springframework.core.env.MapPropertySource("test", overrides));

        AiAgentProperties properties = Binder.get(environment)
                .bind("ai-agent", Bindable.of(AiAgentProperties.class))
                .orElseThrow(() -> new IllegalStateException("ai-agent 配置绑定失败"));

        assertEquals("custom_dispatch_entry", properties.resolveOntologyDispatchToolCode());
        assertTrue(properties.isOntologyDispatchTool("custom_dispatch_entry"));
        assertFalse(properties.isOntologyDispatchTool("ontology_action_dispatch"),
                "覆盖后旧编码不再被识别为统一动作入口");
        assertEquals("custom_preview_entry", properties.resolveOntologyPreviewToolCode());
        assertTrue(properties.isOntologyPreviewTool("custom_preview_entry"));
        assertTrue(properties.isDatasetOntologyTool("custom_dispatch_entry"));
        assertFalse(properties.isDatasetOntologyTool("ontology_action_dispatch"),
                "数仓工具集合按配置生效，不再有代码内置清单");
    }

    @Test
    @DisplayName("完整 application.yaml 通过启动期配置校验")
    void fullApplicationYamlPassesStartupValidation() {
        AiAgentProperties properties = AgentPropertiesFixture.fromApplicationYaml();

        assertDoesNotThrow(() -> new AiAgentConfigValidator(properties).afterPropertiesSet(),
                "真实配置必须能通过校验，否则服务起不来");
    }

    @Test
    @DisplayName("本体工具编码留空不再回落到 Java 默认值，而是启动期失败并指出键名")
    void blankOntologyToolCodesFailStartupValidation() {
        AiAgentProperties properties = AgentPropertiesFixture.fromApplicationYaml();
        properties.setOntologyDispatchToolCode("  ");
        properties.setOntologyPreviewToolCode("");

        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> new AiAgentConfigValidator(properties).afterPropertiesSet());

        assertTrue(ex.getMessage().contains("ai-agent.ontology-dispatch-tool-code"), ex.getMessage());
        assertTrue(ex.getMessage().contains("ai-agent.ontology-preview-tool-code"), ex.getMessage());
        assertEquals("", properties.resolveOntologyDispatchToolCode(),
                "解析方法只做 trim，不再内置业务编码兜底");
    }

    @Test
    @DisplayName("空配置对象无法通过校验：Java 侧不再有默认值兜底")
    void emptyPropertiesFailStartupValidation() {
        AiAgentProperties properties = new AiAgentProperties();

        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> new AiAgentConfigValidator(properties).afterPropertiesSet());

        String message = ex.getMessage();
        assertTrue(message.contains("ai-agent.ai-gateway-url"), message);
        assertTrue(message.contains("ai-agent.dataset-specialist-code"), message);
        assertTrue(message.contains("ai-agent.token-budget-per-run"), message);
        assertTrue(message.contains("ai-agent.rewrite-confidence-threshold"), message);
    }

    @Test
    @DisplayName("数值配置越界同样在启动期拦截，而不是运行时静默降级")
    void outOfRangeNumbersFailStartupValidation() {
        AiAgentProperties properties = AgentPropertiesFixture.fromApplicationYaml();
        properties.setDefaultTenantId(0L);
        properties.setToolCacheTtlMs(-1L);
        properties.setTokenBudgetPerRun(0);
        properties.setToolTimeoutMs(0);
        properties.setAiChatTimeoutMs(-5);
        properties.setRewriteConfidenceThreshold(1.5d);
        properties.getAnswerTemplates().setAccessOverviewMaxModules(0);
        properties.getToolGovernance().setTimeoutMs(0L);

        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> new AiAgentConfigValidator(properties).afterPropertiesSet());

        String message = ex.getMessage();
        assertTrue(message.contains("ai-agent.default-tenant-id"), message);
        assertTrue(message.contains("ai-agent.tool-cache-ttl-ms"), message);
        assertTrue(message.contains("ai-agent.token-budget-per-run"), message);
        assertTrue(message.contains("ai-agent.tool-timeout-ms"), message);
        assertTrue(message.contains("ai-agent.ai-chat-timeout-ms"), message);
        assertTrue(message.contains("ai-agent.rewrite-confidence-threshold"), message);
        assertTrue(message.contains("ai-agent.answer-templates.access-overview-max-modules"), message);
        assertTrue(message.contains("ai-agent.tool-governance.timeout-ms"), message);
    }

    @Test
    @DisplayName("数据集动作词表可被配置覆盖，换编码无需改 Java")
    void datasetActionCodesAreConfigDriven() {
        StandardEnvironment environment = new StandardEnvironment();
        Map<String, Object> overrides = Map.of(
                "ai-agent.dataset-action-codes.catalog", "custom_catalog",
                "ai-agent.dataset-action-codes.query", "custom_query",
                "ai-agent.dataset-action-codes.read-only[0]", "custom_query",
                "ai-agent.dataset-action-codes.read-only[1]", "custom_catalog",
                "ai-agent.dataset-action-codes.require-dataset-id[0]", "custom_fields");
        environment.getPropertySources().addFirst(
                new org.springframework.core.env.MapPropertySource("test", overrides));

        AiAgentProperties properties = Binder.get(environment)
                .bind("ai-agent", Bindable.of(AiAgentProperties.class))
                .orElseThrow(() -> new IllegalStateException("ai-agent 配置绑定失败"));

        assertEquals("custom_catalog", properties.resolveDatasetCatalogAction());
        assertEquals("custom_query", properties.resolveDatasetQueryAction());
        assertTrue(properties.isDatasetQueryAction("custom_query"));
        assertFalse(properties.isDatasetQueryAction("dw_dataset_query"),
                "覆盖后旧查询编码不再被识别");
        assertTrue(properties.isDatasetReadAction("custom_catalog"));
        assertFalse(properties.isDatasetReadAction("dw_dataset_fields"),
                "只读白名单按配置生效，不再有代码内置清单");
        assertTrue(properties.isDatasetActionRequiringDatasetId("custom_fields"));
        assertFalse(properties.isDatasetActionRequiringDatasetId("dw_dataset_schema"));
    }

    @Test
    @DisplayName("治理口径来自配置：风险等价词表、允许等级与动作目录来源可绑定")
    void governanceBindsFromApplicationYaml() throws Exception {
        StandardEnvironment environment = new StandardEnvironment();
        List<PropertySource<?>> sources =
                new YamlPropertySourceLoader().load("application", new ClassPathResource("application.yaml"));
        sources.forEach(source -> environment.getPropertySources().addLast(source));
        AiAgentProperties properties = Binder.get(environment)
                .bind("ai-agent", Bindable.of(AiAgentProperties.class))
                .orElseThrow(() -> new IllegalStateException("ai-agent 配置绑定失败"));

        AiAgentProperties.Governance governance = properties.getToolGovernance();
        assertNotNull(governance);
        assertEquals("READ", governance.getRiskLevelEquivalents().get("LOW"),
                "动作侧 LOW 与工具侧 READ 的等价关系必须来自配置");
        assertEquals(List.of("READ", "MEDIUM", "HIGH"), governance.getAllowedToolRiskLevels());
        assertEquals("ontology-service", governance.getActionCatalogService());
        assertEquals("/api/ontology/actions/list", governance.getActionCatalogPath());
        assertEquals("ontology_action_dispatch", governance.getSkillDispatchTool(),
                "技能动作分派工具编码必须来自配置，不能写死在 Java");
        assertTrue(governance.getTimeoutMs() > 0);
    }

    @Test
    @DisplayName("本体指标提示词片段随配置生效：绑定到语义上下文工具，并说明 metricFormula 的用法")
    void ontologyMetricsFragmentBindsFromApplicationYaml() {
        AiAgentProperties properties = AgentPropertiesFixture.fromApplicationYaml();

        AiAgentProperties.PromptFragment fragment = properties.getPromptFragments().get("ontology-metrics");
        assertNotNull(fragment, "缺少 ai-agent.prompt-fragments.ontology-metrics");
        assertEquals(List.of("ontology_resolve_context"), fragment.getWhenTools());
        assertTrue(fragment.getText().contains("metricFormula"),
                "片段必须说明指标查询要用 metricFormula 中的物理字段");
    }

    @Test
    @DisplayName("意图提示词缺失时启动期失败并指出键名，不再回落到 Java 内置正文")
    void blankIntentPromptFailsStartupValidation() {
        AiAgentProperties properties = AgentPropertiesFixture.fromApplicationYaml();
        properties.getIntent().setRewriteSystemPrompt("  ");
        properties.getIntent().setUserPromptWithoutHistoryTemplate("");
        properties.getIntent().setMaxCandidateOptions(0);

        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> new AiAgentConfigValidator(properties).afterPropertiesSet());

        String message = ex.getMessage();
        assertTrue(message.contains("ai-agent.intent.rewrite-system-prompt"), message);
        assertTrue(message.contains("ai-agent.intent.user-prompt-without-history-template"), message);
        assertTrue(message.contains("ai-agent.intent.max-candidate-options"), message);
    }

    @Test
    @DisplayName("评测模板缺 {agents} 或 {skills} 视为结构性配置错误")
    void routeEvalTemplateWithoutDirectoryPlaceholdersFailsStartupValidation() {
        AiAgentProperties properties = AgentPropertiesFixture.fromApplicationYaml();
        properties.getRouteEval().setSystemPromptTemplate("只输出 JSON，没有目录占位符");

        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> new AiAgentConfigValidator(properties).afterPropertiesSet());

        String message = ex.getMessage();
        assertTrue(message.contains("ai-agent.route-eval.system-prompt-template.{agents}"), message);
        assertTrue(message.contains("ai-agent.route-eval.system-prompt-template.{skills}"), message);
    }

    @Test
    @DisplayName("DTO 消息键缺配置正文时启动期失败，键集合由注解反射收集")
    void missingValidationMessageFailsStartupValidation() {
        AiAgentProperties properties = AgentPropertiesFixture.fromApplicationYaml();
        String key = ValidationMessageKeys.collect().iterator().next();
        properties.getValidationMessages().remove(key);

        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> new AiAgentConfigValidator(properties).afterPropertiesSet());

        assertTrue(ex.getMessage().contains("ai-agent.validation-messages." + key), ex.getMessage());
    }
}
