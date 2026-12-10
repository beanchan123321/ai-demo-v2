package com.aidemo.api.agent;

import com.aidemo.api.agent.service.DatasetQuestionParser;
import com.aidemo.api.agent.service.ActionTokenPolicy;
import com.aidemo.api.agent.service.DatasetCapabilityRule;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 问句解析器单测：所有断言都只依赖「问句语法 + 数据集认知卡片」，
 * 覆盖换业务对象、换日期写法、换枚举格式时仍然可用的通用行为。
 */
class DatasetQuestionParserTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 5);

    @Test
    void shouldParseCountIntentAndExplicitDate() {
        DatasetQuestionParser.QuestionShape shape =
                DatasetQuestionParser.analyze("12月3日有多少异常数据", TODAY);

        assertEquals(DatasetQuestionParser.Intent.COUNT, shape.intent());
        assertEquals(LocalDate.of(2026, 12, 3), shape.scope().day());
        assertFalse(shape.scope().hasRecent());
        assertFalse(shape.personBreakdown());
    }

    @Test
    void shouldNotTreatRatioOrRateQuestionsAsCountIntent() {
        DatasetQuestionParser.QuestionShape ratioWithHowMuch =
                DatasetQuestionParser.analyze("今日操作日志失败的比例是多少？", TODAY);
        assertFalse(ratioWithHowMuch.countIntent());
        assertEquals(TODAY, ratioWithHowMuch.scope().day());
        assertTrue(DatasetQuestionParser.isRatioOrDerivedQuestion("今日操作日志失败的比例是多少？"));
        assertTrue(DatasetQuestionParser.isRatioOrDerivedQuestion("今日操作日志失败率"));
        assertFalse(DatasetQuestionParser.isRatioOrDerivedQuestion("今日有多少条操作日志"));
    }

    @Test
    void shouldParsePersonBreakdownWithoutInventingConditions() {
        // 「他们是谁」不能被当成「他们 = 谁」的过滤条件
        DatasetQuestionParser.QuestionShape shape = DatasetQuestionParser.analyze(
                "今天有多少人登录过系统，他们是谁，访问过什么模块", TODAY);

        assertEquals(DatasetQuestionParser.Intent.COUNT, shape.intent());
        assertTrue(shape.personBreakdown());
        assertEquals(TODAY, shape.scope().day());
        assertTrue(DatasetQuestionParser.extractConditions(
                "今天有多少人登录过系统，他们是谁，访问过什么模块").isEmpty());
    }

    @Test
    void shouldExtractSubjectOperatorValueCondition() {
        List<DatasetQuestionParser.Condition> conditions =
                DatasetQuestionParser.extractConditions("12月3日异常等级为高的数据有多少条");

        assertEquals(1, conditions.size());
        assertEquals("异常等级", conditions.get(0).subject());
        assertEquals("为", conditions.get(0).op());
        assertEquals("高", conditions.get(0).value());
    }

    @Test
    void shouldReportUnresolvedConditionInsteadOfDroppingIt() {
        JsonNode card = card(new String[][]{
                {"id", "ID", "BIGINT", "", ""},
                {"create_time", "时间", "DATETIME", "", ""}});

        DatasetQuestionParser.FilterResolution resolution =
                DatasetQuestionParser.resolveFilters(card, "12月3日异常等级为高的数据有多少条");

        assertFalse(resolution.fullyResolved());
        assertEquals(1, resolution.unresolved().size());
        assertTrue(resolution.filters().isEmpty());
    }

    @Test
    void shouldResolveJsonObjectEnumByCodeOrLabel() {
        JsonNode success = field("success", "是否成功", "STRING",
                "{\"1\":\"成功\",\"0\":\"失败\",\"true\":\"成功\",\"false\":\"失败\"}");

        assertEquals("1", DatasetQuestionParser.resolveEnumValue(success, "成功"));
        assertEquals("0", DatasetQuestionParser.resolveEnumValue(success, "失败"));
        assertEquals("true", DatasetQuestionParser.resolveEnumValue(success, "TRUE"));
        assertNull(DatasetQuestionParser.resolveEnumValue(success, "部分成功到一半"));
    }

    @Test
    void shouldResolveArrayAndDelimitedEnums() {
        JsonNode method = field("http_method", "HTTP方法", "STRING", "[\"GET\",\"POST\"]");
        JsonNode level = field("level", "等级", "STRING", "高,中,低");

        assertEquals("POST", DatasetQuestionParser.resolveEnumValue(method, "post"));
        assertEquals("高", DatasetQuestionParser.resolveEnumValue(level, "高"));
        assertNull(DatasetQuestionParser.resolveEnumValue(level, "极高"));
    }

    @Test
    void shouldTurnEnumLabelInQuestionIntoFilter() {
        JsonNode card = card(new String[][]{
                {"success", "是否成功", "STRING", "{\"1\":\"成功\",\"0\":\"失败\"}", ""}});

        List<DatasetQuestionParser.ResolvedFilter> filters =
                DatasetQuestionParser.enumLabelFilters(card, "今天成功的访问有多少次", Set.of());

        assertEquals(1, filters.size());
        assertEquals("success", filters.get(0).column());
        assertEquals("1", filters.get(0).filter().get("value"));
    }

    @Test
    void shouldMapConfiguredActionWordToUriFilter() {
        JsonNode card = card(new String[][]{
                {"access_uri", "访问URI", "STRING", "", ""}});

        List<DatasetQuestionParser.ResolvedFilter> filters = DatasetQuestionParser.uriActionFilters(
                card, "今天有多少人登录过系统", Map.of("登录", policy("登录", "login", null)));

        assertEquals(1, filters.size());
        assertEquals("access_uri", filters.get(0).filter().get("field"));
        assertEquals("like", filters.get(0).filter().get("op"));
        assertEquals("%login%", filters.get(0).filter().get("value"));
    }

    @Test
    void shouldNotInventUriFilterWhenActionWordUnknown() {
        JsonNode card = card(new String[][]{
                {"access_uri", "访问URI", "STRING", "", ""}});

        assertTrue(DatasetQuestionParser.uriActionFilters(
                card, "今天有多少人上传了文件", Map.of("登录", policy("登录", "login", null))).isEmpty());
    }

    @Test
    void shouldPreferLongestConfiguredActionTerm() {
        JsonNode card = card(new String[][]{
                {"access_uri", "访问URI", "STRING", "", ""}});
        Map<String, ActionTokenPolicy> policies = Map.of(
                "登录", policy("登录", "login", null),
                "退出登录", policy("退出登录", "logout", null));

        ActionTokenPolicy matched = DatasetQuestionParser.matchActionToken("今天有多少人退出登录", policies);

        assertNotNull(matched);
        assertEquals("logout", matched.uri());
        assertEquals("%logout%", DatasetQuestionParser.uriActionFilters(
                card, "今天有多少人退出登录", policies).get(0).filter().get("value"));
    }

    @Test
    void shouldExposeConfiguredFallbackPolicy() {
        ActionTokenPolicy policy = policy("登录", "login", "ACTIVE_USERS");

        assertTrue(policy.fallbackToActiveUsers());
        assertFalse(policy("登出", "logout", null).fallbackToActiveUsers());
    }

    private static ActionTokenPolicy policy(String term, String uri, String fallback) {
        return new ActionTokenPolicy(term, uri, fallback, null);
    }

    @Test
    void shouldDeriveReadableModuleWhenDeclaredValueIsOpaque() {
        // 采集端把「目标服务」写成 Pod IP 时，不能把 IP 当模块名展示
        assertEquals("monitor", DatasetQuestionParser.moduleLabel(
                "172.30.0.15", "/api/monitor/alert-event/unread", "其他"));
        assertEquals("admin", DatasetQuestionParser.moduleLabel(
                "378852044603129856", "/api/admin/message/unread-count", "其他"));
        // 脱敏后的 IP 仍属不可读值：掩码不能让它重新变成「模块名」
        assertEquals("monitor", DatasetQuestionParser.moduleLabel(
                "172.30.*.*", "/api/monitor/alert-event/unread", "其他"));
        assertEquals("monitor", DatasetQuestionParser.moduleLabel(
                "172.30.0.*", "/api/monitor/alert-event/unread", "其他"));
        // 历史数据里出现过「完整下游 URL」写进服务字段，同样按访问路径归并
        assertEquals("monitor", DatasetQuestionParser.moduleLabel(
                "http://172.20.0.15:8091/api/monitor/alert-event/unread?limit=20",
                "/api/monitor/alert-event/unread", "其他"));
        // 声明值本身可读时优先使用数据集自己的模块字段
        assertEquals("订单服务", DatasetQuestionParser.moduleLabel(
                "订单服务", "/api/order/list", "其他"));
        assertEquals("其他", DatasetQuestionParser.moduleLabel(null, "", "其他"));
    }

    @Test
    void shouldInferTimeFieldAndSkipDurationColumns() {
        JsonNode card = card(new String[][]{
                {"execution_time", "耗时(ms)", "BIGINT", "", ""},
                {"create_time", "访问时间", "DATETIME", "", ""}});

        assertEquals("create_time", DatasetQuestionParser.inferTimeField(card));
    }

    @Test
    void shouldResolveUserKeyAndLabelBySemantics() {
        JsonNode card = card(new String[][]{
                {"username", "用户名", "STRING", "", ""},
                {"user_id", "用户ID", "BIGINT", "", ""}});

        assertEquals("user_id", DatasetQuestionParser.findUserKeyField(card));
        assertEquals("username", DatasetQuestionParser.findUserLabelField(card));
    }

    @Test
    void shouldPreferDeclaredModuleFieldOverUriSegments() {
        JsonNode withModule = card(new String[][]{
                {"access_uri", "访问URI", "STRING", "", ""},
                {"service_name", "所属模块", "STRING", "", ""}});
        JsonNode withoutModule = card(new String[][]{
                {"access_uri", "访问URI", "STRING", "", ""}});

        assertEquals("service_name", DatasetQuestionParser.findModuleField(withModule));
        assertNull(DatasetQuestionParser.findModuleField(withoutModule));
    }

    @Test
    void shouldResolveFieldsByDeclaredSemanticRoleWhenColumnNamesAreOpaque() {
        JsonNode card = cardWithRoles(new String[][]{
                {"col_a", "操作员编号", "PERSON_ID"},
                {"col_b", "操作员", "PERSON_NAME"},
                {"col_c", "访问地址", "URI"},
                {"col_d", "所属模块", "MODULE"}});

        assertEquals("col_a", DatasetQuestionParser.findUserKeyField(card));
        assertEquals("col_b", DatasetQuestionParser.findUserLabelField(card));
        assertEquals("col_c", DatasetQuestionParser.findUriField(card));
        assertEquals("col_d", DatasetQuestionParser.findModuleField(card));
        assertEquals(List.of("col_a", "col_b"), DatasetQuestionParser.findUserFields(card));
    }

    @Test
    void shouldPreferDeclaredRoleOverConflictingColumnNameRegex() {
        // user_id 会被正则命中，但数据集已声明 col_b 才是人员名称列：以声明为准
        JsonNode card = cardWithRoles(new String[][]{
                {"user_id", "用户ID", ""},
                {"col_b", "操作员", "PERSON_NAME"}});

        assertEquals(List.of("col_b"), DatasetQuestionParser.findUserFields(card));
        assertEquals("col_b", DatasetQuestionParser.findUserLabelField(card));
    }

    @Test
    void shouldDeriveModuleFromPathSegments() {
        assertEquals("monitor", DatasetQuestionParser.moduleOf("/api/monitor/overview", "其他"));
        assertEquals("admin", DatasetQuestionParser.moduleOf("/api/v1/admin/user/list?x=1", "其他"));
        assertEquals("admin", DatasetQuestionParser.moduleOf(
                "http://172.20.0.15:8091/api/admin/user/login", "其他"));
        assertEquals("其他", DatasetQuestionParser.moduleOf("/123/456", "其他"));
    }

    @Test
    void shouldParseRelativeAndRecentDateRanges() {
        assertEquals(LocalDate.of(2026, 12, 4), DatasetQuestionParser.parseDay("昨天有多少条", TODAY));
        assertEquals(LocalDate.of(2026, 12, 3), DatasetQuestionParser.parseDay("前天有多少条", TODAY));
        assertEquals(LocalDate.of(2026, 11, 30),
                DatasetQuestionParser.parseDay("本周有多少条", TODAY));
        assertEquals(LocalDate.of(2026, 12, 3),
                DatasetQuestionParser.parseDay("2026-12-03 有多少条", TODAY));
        assertNull(DatasetQuestionParser.parseDay("有多少条", TODAY), "没写日期不能默认成今天");
        assertEquals(7, DatasetQuestionParser.parseRecentDays("最近7天每天有多少条", 0));
        assertEquals(30, DatasetQuestionParser.parseRecentDays("最近一个月有多少条", 0));
    }

    @Test
    void shouldRejectAmbiguousFieldMatch() {
        JsonNode card = card(new String[][]{
                {"exception_level", "异常等级", "STRING", "", ""},
                {"operation_level", "操作等级", "STRING", "", ""}});

        assertNull(DatasetQuestionParser.matchField(card, "等级"), "同名歧义必须返回 null 交给模型澄清");
        assertNotNull(DatasetQuestionParser.matchField(card, "异常等级"));
    }

    @Test
    void shouldModelWeekAndMonthAsWholeRanges() {
        DatasetQuestionParser.QuestionShape lastWeek =
                DatasetQuestionParser.analyze("上周有多少异常数据", TODAY);
        assertTrue(lastWeek.scope().hasRange());
        assertFalse(lastWeek.scope().hasDay());
        assertEquals(LocalDate.of(2026, 11, 23), lastWeek.scope().startDay());
        assertEquals(LocalDate.of(2026, 11, 29), lastWeek.scope().endDay());

        DatasetQuestionParser.QuestionShape thisWeek =
                DatasetQuestionParser.analyze("本周有多少异常数据", TODAY);
        assertEquals(LocalDate.of(2026, 11, 30), thisWeek.scope().startDay());
        assertEquals(TODAY, thisWeek.scope().endDay());

        DatasetQuestionParser.QuestionShape lastMonth =
                DatasetQuestionParser.analyze("上个月有多少异常数据", TODAY);
        assertEquals(LocalDate.of(2026, 11, 1), lastMonth.scope().startDay());
        assertEquals(LocalDate.of(2026, 11, 30), lastMonth.scope().endDay());

        DatasetQuestionParser.QuestionShape lastQuarter =
                DatasetQuestionParser.analyze("上季度有多少异常数据", TODAY);
        assertEquals(LocalDate.of(2026, 7, 1), lastQuarter.scope().startDay());
        assertEquals(LocalDate.of(2026, 9, 30), lastQuarter.scope().endDay());
    }

    @Test
    void shouldDeriveRangeForRecentDays() {
        DatasetQuestionParser.QuestionShape shape =
                DatasetQuestionParser.analyze("最近7天异常数据有多少条", TODAY);

        assertTrue(shape.scope().hasRange());
        assertEquals(7, shape.scope().recentDays());
        assertEquals(LocalDate.of(2026, 11, 29), shape.scope().startDay());
        assertEquals(TODAY, shape.scope().endDay());
    }

    @Test
    void shouldDetectFieldExplanationQuestion() {
        assertTrue(DatasetQuestionParser.isFieldExplanationQuestion("异常日志有哪些字段，分别是什么意思"));
        assertTrue(DatasetQuestionParser.isFieldExplanationQuestion("操作日志的字段含义"));
        assertTrue(DatasetQuestionParser.isFieldExplanationQuestion("访问日志表结构说明"));
        assertFalse(DatasetQuestionParser.isFieldExplanationQuestion("异常日志有多少个字段"));
        assertFalse(DatasetQuestionParser.isFieldExplanationQuestion("12月3日有多少异常数据"));
    }

    @Test
    void shouldRequireCapabilityRolesFromConfiguredCues() {
        List<DatasetCapabilityRule> rules = List.of(
                new DatasetCapabilityRule(List.of("多少人", "谁"), List.of("PERSON_ID"), List.of()),
                new DatasetCapabilityRule(List.of("模块"), List.of("MODULE"), List.of()),
                new DatasetCapabilityRule(List.of("访问过"), List.of("URI"), List.of()));
        Map<String, ActionTokenPolicy> actions = Map.of(
                "登录", new ActionTokenPolicy("登录", "login", null, null, "成功"));

        DatasetQuestionParser.CapabilityProfile profile = DatasetQuestionParser.capabilityProfile(
                "今天有多少人登录过系统，他们是谁，访问过什么模块", rules, actions);

        assertEquals(List.of("PERSON_ID", "MODULE", "URI"), profile.requiredRoles());
        assertEquals("成功", profile.outcomeLabel());

        JsonNode operationLog = cardWithDatasetRoles(
                List.of("PERSON_ID", "PERSON_NAME", "URI", "MODULE", "TIME", "ENUM"),
                List.of("成功", "失败"));
        JsonNode accessLog = cardWithDatasetRoles(
                List.of("PERSON_ID", "PERSON_NAME", "URI", "TIME", "ENUM"),
                List.of("成功", "失败"));

        assertTrue(DatasetQuestionParser.satisfiesCapability(operationLog, profile));
        assertFalse(DatasetQuestionParser.satisfiesCapability(accessLog, profile),
                "缺少 MODULE 能力的数据集不能承接「访问过什么模块」");
    }

    @Test
    void shouldKeepGenericLogQuestionFreeOfPersonCapability() {
        List<DatasetCapabilityRule> rules = List.of(
                new DatasetCapabilityRule(List.of("多少人", "谁"), List.of("PERSON_ID"), List.of()),
                new DatasetCapabilityRule(List.of("模块"), List.of("MODULE"), List.of()));
        Map<String, ActionTokenPolicy> actions = Map.of(
                "登录", new ActionTokenPolicy("登录", "login", null, null, "成功"));

        DatasetQuestionParser.CapabilityProfile profile = DatasetQuestionParser.capabilityProfile(
                "12月3日有多少异常数据", rules, actions);

        assertTrue(profile.isEmpty(), "普通日志计数不应被人员/模块能力约束");
    }

    @Test
    void shouldMapConfiguredOutcomeLabelToEnumCode() {
        ObjectNode card = MAPPER.createObjectNode();
        ArrayNode fields = card.putArray("fields");
        ObjectNode status = fields.addObject();
        status.put("name", "status");
        status.put("displayName", "结果");
        status.put("enumValues", "{\"1\":\"成功\",\"0\":\"失败\"}");

        DatasetQuestionParser.ResolvedFilter filter =
                DatasetQuestionParser.outcomeLabelFilter(card, "成功", Set.of());

        assertNotNull(filter);
        assertEquals("status", filter.column());
        assertEquals("1", filter.filter().get("value"));
        assertNull(DatasetQuestionParser.outcomeLabelFilter(card, "不存在", Set.of()));
    }

    @Test
    void shouldRankPreferenceRolesWithoutExcludingCandidates() {
        DatasetQuestionParser.CapabilityProfile profile = new DatasetQuestionParser.CapabilityProfile(
                List.of("PERSON_ID"), List.of(), null, List.of("MODULE"));
        JsonNode withModule = cardWithDatasetRoles(List.of("PERSON_ID", "MODULE"), List.of());
        JsonNode withoutModule = cardWithDatasetRoles(List.of("PERSON_ID"), List.of());

        assertTrue(DatasetQuestionParser.satisfiesCapability(withModule, profile));
        assertTrue(DatasetQuestionParser.satisfiesCapability(withoutModule, profile),
                "prefer 只排序，不能排除候选");
        assertEquals(1, DatasetQuestionParser.preferenceScore(withModule, profile));
        assertEquals(0, DatasetQuestionParser.preferenceScore(withoutModule, profile));
    }

    /** 数据集级能力声明：semanticRoles + enumFields（清单卡片形状） */
    private static JsonNode cardWithDatasetRoles(List<String> roles, List<String> enumLabels) {
        ObjectNode card = MAPPER.createObjectNode();
        card.put("datasetId", "1");
        card.put("name", "测试数据集");
        ArrayNode roleArray = card.putArray("semanticRoles");
        roles.forEach(roleArray::add);
        if (!enumLabels.isEmpty()) {
            ArrayNode enumFields = card.putArray("enumFields");
            ObjectNode field = enumFields.addObject();
            field.put("name", "status");
            ArrayNode labels = field.putArray("labels");
            enumLabels.forEach(labels::add);
        }
        return card;
    }

    private static JsonNode card(String[][] fields) {
        ObjectNode card = MAPPER.createObjectNode();
        card.put("datasetId", "1");
        card.put("name", "测试数据集");
        ArrayNode array = card.putArray("fields");
        for (String[] row : fields) {
            ObjectNode node = array.addObject();
            node.put("name", row[0]);
            node.put("displayName", row[1]);
            node.put("type", row[2]);
            if (!row[3].isBlank()) {
                node.put("enumValues", row[3]);
            }
            if (!row[4].isBlank()) {
                node.put("description", row[4]);
            }
        }
        return card;
    }

    /** 仅声明语义角色的最小卡片：name / displayName / semanticRole */
    private static JsonNode cardWithRoles(String[][] fields) {
        ObjectNode card = MAPPER.createObjectNode();
        card.put("datasetId", "1");
        card.put("name", "测试数据集");
        ArrayNode array = card.putArray("fields");
        for (String[] row : fields) {
            ObjectNode node = array.addObject();
            node.put("name", row[0]);
            node.put("displayName", row[1]);
            if (!row[2].isBlank()) {
                node.put("semanticRole", row[2]);
            }
        }
        return card;
    }

    private static JsonNode field(String name, String displayName, String type, String enumValues) {
        ObjectNode node = MAPPER.createObjectNode();
        node.put("name", name);
        node.put("displayName", displayName);
        node.put("type", type);
        node.put("enumValues", enumValues);
        return node;
    }
}
