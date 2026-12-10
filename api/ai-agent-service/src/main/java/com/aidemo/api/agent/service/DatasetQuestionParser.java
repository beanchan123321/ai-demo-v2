package com.aidemo.api.agent.service;

import com.fasterxml.jackson.databind.JsonNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.DateTimeException;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 数据集问句解析器：把自然语言问题拆成「时间范围 + 聚合意图 + 分组粒度 + 显式条件」，
 * 并负责把数据集认知卡片里的 AI 字段语义与枚举字典翻译成物理列与合法取值。
 *
 * <p><b>设计红线</b>：本类不允许出现任何具体业务对象（异常、操作日志、登录……）或物理表名。
 * 所有业务含义都来自数据集认知卡片；问句只提供与业务无关的语法信号。
 * 这样换一个数据集、换一种问法，走的仍是同一套解析与校验逻辑。
 */
public final class DatasetQuestionParser {

    /**
     * 字段语义来源决策日志。日志级别由 {@code ai-agent.semantic.trace-level}
     * （Nacos 可覆盖）控制，默认 INFO，便于在运行态核对「声明优先、正则兜底」。
     */
    private static final Logger SEMANTIC_LOG = LoggerFactory.getLogger("dataset-semantic");

    private DatasetQuestionParser() {
    }

    /** 聚合意图：计数 / 列举明细 / 其它 */
    public enum Intent {
        COUNT, LIST, UNKNOWN
    }

    /**
     * 时间范围：单日 / 最近 N 天 / 明确区间（本周、上周、本月、上月、本季度、上季度）/ 无。
     *
     * <p>{@code rangeStart/rangeEnd} 为闭区间；「最近 N 天」同时给出 {@code recentDays}
     * 与推导出的区间，便于按区间总计或逐日展开。
     */
    public record TimeScope(LocalDate day, int recentDays, boolean byDay,
                            LocalDate rangeStart, LocalDate rangeEnd) {
        public TimeScope(LocalDate day, int recentDays, boolean byDay) {
            this(day, recentDays, byDay, null, null);
        }

        public boolean hasDay() {
            return day != null;
        }

        public boolean hasRecent() {
            return recentDays > 0;
        }

        public boolean hasRange() {
            return rangeStart != null && rangeEnd != null && !rangeEnd.isBefore(rangeStart);
        }

        /** 区间起始日；单日问题返回该日，无时间范围返回 null */
        public LocalDate startDay() {
            return hasRange() ? rangeStart : day;
        }

        /** 区间结束日（含）；单日问题返回该日，无时间范围返回 null */
        public LocalDate endDay() {
            return hasRange() ? rangeEnd : day;
        }

        public boolean isSingleDay() {
            return hasDay() && !hasRange();
        }

        public static TimeScope none() {
            return new TimeScope(null, 0, false);
        }
    }

    /** 问句形状：只描述语法，不描述业务 */
    public record QuestionShape(Intent intent, TimeScope scope, boolean personBreakdown) {
        public boolean countIntent() {
            return intent == Intent.COUNT;
        }
    }

    /** 问句里显式写出的条件：主语 运算符 取值（如「异常等级 为 高」） */
    public record Condition(String subject, String op, String value) {
        @Override
        public String toString() {
            return subject + op + value;
        }
    }

    /** 已解析成物理列与合法取值的过滤条件 */
    public record ResolvedFilter(String column, String label, Map<String, Object> filter) {
    }

    /** 条件解析结果：unresolved 里是「问句写了条件但数据集语义接不住」的部分，必须如实暴露 */
    public record FilterResolution(List<ResolvedFilter> filters, List<Condition> unresolved) {
        public boolean fullyResolved() {
            return unresolved.isEmpty();
        }

        public String describe() {
            if (filters.isEmpty()) {
                return "";
            }
            StringBuilder sb = new StringBuilder("（");
            for (int i = 0; i < filters.size(); i++) {
                ResolvedFilter filter = filters.get(i);
                if (i > 0) {
                    sb.append('、');
                }
                sb.append(filter.label()).append(filter.filter().get("op")).append(filter.filter().get("value"));
            }
            return sb.append('）').toString();
        }

        public String describeColumns() {
            if (filters.isEmpty()) {
                return "";
            }
            StringBuilder sb = new StringBuilder("，过滤字段：");
            for (int i = 0; i < filters.size(); i++) {
                if (i > 0) {
                    sb.append('、');
                }
                sb.append(filters.get(i).column());
            }
            return sb.toString();
        }
    }

    /**
     * 数据集能力要求：问句要求「必须具备什么字段能力」。
     *
     * <p>由配置线索（{@code ai-agent.dataset-capability-cues}）与动作策略共同推导，
     * 解析器本身不内置任何业务词。
     *
     * @param requiredRoles  全部必须具备的语义角色
     * @param anyOfGroups    每组至少具备其一即可的语义角色
     * @param outcomeLabel   动作要求的结果枚举标签；为空表示不要求
     * @param preferredRoles 多个候选都满足硬性要求时优先具备的语义角色（只排序，不排除）
     */
    public record CapabilityProfile(List<String> requiredRoles, List<List<String>> anyOfGroups,
                                    String outcomeLabel, List<String> preferredRoles) {
        public static CapabilityProfile none() {
            return new CapabilityProfile(List.of(), List.of(), null, List.of());
        }

        public boolean isEmpty() {
            return requiredRoles.isEmpty() && anyOfGroups.isEmpty()
                    && (outcomeLabel == null || outcomeLabel.isBlank())
                    && preferredRoles.isEmpty();
        }
    }

    // ------------------------------------------------------------------
    // 问句形状
    // ------------------------------------------------------------------

    private static final Pattern COUNT_WORDS = Pattern.compile(
            "多少|几(?:条|个|次|人|位|家)?|数量|总数|条数|合计|统计|总计|count|number", Pattern.CASE_INSENSITIVE);
    private static final Pattern RATIO_OR_DERIVED_WORDS = Pattern.compile(
            "比例|占比|比率|百分比|率|均值|平均|同比|环比|ratio|rate|percentage|avg|average",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern LIST_WORDS = Pattern.compile(
            "有哪些|哪些|列出|清单|列表|明细|明细记录|看看|展示|显示|top\\s*\\d+|前\\s*\\d+", Pattern.CASE_INSENSITIVE);
    private static final Pattern BY_DAY_WORDS = Pattern.compile("按天|按日|每天|每日|逐日|趋势|日报");
    private static final Pattern PERSON_WORDS = Pattern.compile("人|用户|账号|谁|哪些模块|哪个模块|访问了");
    private static final Pattern RECENT_PATTERN = Pattern.compile(
            "最近\\s*(\\d{1,2})\\s*天|近\\s*(\\d{1,2})\\s*天|过去\\s*(\\d{1,2})\\s*天");
    private static final Pattern RELATIVE_WEEK = Pattern.compile("最近\\s*(?:一|1)\\s*(?:周|星期|礼拜)");
    private static final Pattern RELATIVE_MONTH = Pattern.compile("最近\\s*(?:一|1)\\s*个?月");

    /** 字段解释类问句的「对象」信号：问的是字段/列/表结构，而不是数据行 */
    private static final Pattern FIELD_SUBJECT_WORDS = Pattern.compile(
            "字段|列名|表结构|schema|元数据", Pattern.CASE_INSENSITIVE);
    /** 字段解释类问句的「动作」信号：要求解释含义，而不是只要数量 */
    private static final Pattern FIELD_EXPLAIN_WORDS = Pattern.compile(
            "哪些|有什么|含义|意思|解释|说明|分别|定义|用途|结构|长什么样");
    /** 出现这些词时，「多少」问的是字段含义/结构，而不是字段个数 */
    private static final Pattern FIELD_MEANING_WORDS = Pattern.compile(
            "含义|意思|解释|说明|定义|用途|结构");

    /**
     * 是否为「字段解释」类问题（如「异常日志有哪些字段，分别是什么意思」）。
     *
     * <p>这类问题应由数据集认知卡片直接作答，而不是去预览对象数据行：
     * 预览接口返回的是记录，模型只能从记录键名猜字段含义，容易反复调用同一工具直到熔断。
     */
    public static boolean isFieldExplanationQuestion(String question) {
        if (question == null || question.isBlank()) {
            return false;
        }
        if (!FIELD_SUBJECT_WORDS.matcher(question).find()) {
            return false;
        }
        if (!FIELD_EXPLAIN_WORDS.matcher(question).find()) {
            return false;
        }
        // 「有多少个字段」是计数问题，不是解释问题
        return !COUNT_WORDS.matcher(question).find() || FIELD_MEANING_WORDS.matcher(question).find();
    }

    public static boolean isRatioOrDerivedQuestion(String question) {
        return question != null && !question.isBlank() && RATIO_OR_DERIVED_WORDS.matcher(question).find();
    }

    public static QuestionShape analyze(String question, LocalDate today) {
        if (question == null || question.isBlank()) {
            return new QuestionShape(Intent.UNKNOWN, TimeScope.none(), false);
        }
        boolean ratioOrDerived = isRatioOrDerivedQuestion(question);
        Intent intent = (!ratioOrDerived && COUNT_WORDS.matcher(question).find()) ? Intent.COUNT
                : (LIST_WORDS.matcher(question).find() ? Intent.LIST : Intent.UNKNOWN);
        boolean byDay = BY_DAY_WORDS.matcher(question).find();
        boolean person = PERSON_WORDS.matcher(question).find();
        return new QuestionShape(intent, resolveTimeScope(question, today, byDay), person);
    }

    public static TimeScope resolveTimeScope(String question, LocalDate today, boolean byDay) {
        if (question == null || question.isBlank()) {
            return TimeScope.none();
        }
        LocalDate base = today == null ? LocalDate.now() : today;
        int recentDays = parseRecentDays(question, 0);
        if (recentDays > 0) {
            LocalDate start = base.minusDays(recentDays - 1L);
            return new TimeScope(null, recentDays, byDay, start, base);
        }
        TimeScope namedRange = parseNamedRange(question, base, byDay);
        if (namedRange != null) {
            return namedRange;
        }
        LocalDate day = parseDay(question, today);
        return day == null ? TimeScope.none() : new TimeScope(day, 0, byDay);
    }

    /**
     * 解析「本周 / 上周 / 本月 / 上月 / 本季度 / 上季度」这类整段区间。
     *
     * <p>历史实现把「上周」解析成上周一这一天，用户问整周却只统计一天，
     * 结果数字看起来正常但口径是错的。这里把区间显式建模，单日与区间不再混用。
     */
    static TimeScope parseNamedRange(String question, LocalDate base, boolean byDay) {
        if (question == null) {
            return null;
        }
        LocalDate weekStart = base.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        if (question.contains("上周") || question.contains("上星期") || question.contains("上个星期")) {
            LocalDate start = weekStart.minusWeeks(1);
            return new TimeScope(null, 0, byDay, start, start.plusDays(6));
        }
        if (question.contains("本周") || question.contains("这周") || question.contains("本星期")) {
            return new TimeScope(null, 0, byDay, weekStart, base);
        }
        LocalDate monthStart = base.withDayOfMonth(1);
        if (question.contains("上个月") || question.contains("上月")) {
            LocalDate prevStart = monthStart.minusMonths(1);
            return new TimeScope(null, 0, byDay, prevStart, monthStart.minusDays(1));
        }
        if (question.contains("本月") || question.contains("这个月")) {
            return new TimeScope(null, 0, byDay, monthStart, base);
        }
        LocalDate quarterStart = base.withMonth((base.getMonthValue() - 1) / 3 * 3 + 1).withDayOfMonth(1);
        if (question.contains("上季度") || question.contains("上个季度")) {
            LocalDate prevStart = quarterStart.minusMonths(3);
            return new TimeScope(null, 0, byDay, prevStart, quarterStart.minusDays(1));
        }
        if (question.contains("本季度") || question.contains("这个季度")) {
            return new TimeScope(null, 0, byDay, quarterStart, base);
        }
        return null;
    }

    /**
     * 解析「最近N天 / 近N天 / 过去N天 / 最近一周 / 最近一个月」，上限 31 天。
     * 返回 0 表示问句里没有区间表达。
     */
    public static int parseRecentDays(String question, int fallback) {
        if (question == null) {
            return fallback;
        }
        Matcher matcher = RECENT_PATTERN.matcher(question);
        if (matcher.find()) {
            for (int group = 1; group <= matcher.groupCount(); group++) {
                String value = matcher.group(group);
                if (value != null && !value.isBlank()) {
                    return Math.min(Math.max(Integer.parseInt(value), 1), 31);
                }
            }
        }
        if (RELATIVE_WEEK.matcher(question).find()) {
            return 7;
        }
        if (RELATIVE_MONTH.matcher(question).find()) {
            return 30;
        }
        return fallback;
    }

    /**
     * 解析具体日期：今天/今日、昨天/昨日、前天、本周、上周、N月N日、YYYY-MM-DD、YYYY年N月N日。
     * 无法确定时返回 null（绝不默认成今天，避免把「没写日期」当成「今天」）。
     */
    public static LocalDate parseDay(String question, LocalDate today) {
        if (question == null || question.isBlank()) {
            return null;
        }
        LocalDate base = today == null ? LocalDate.now() : today;
        if (question.contains("今天") || question.contains("今日") || question.contains("当天")) {
            return base;
        }
        if (question.contains("昨天") || question.contains("昨日")) {
            return base.minusDays(1);
        }
        if (question.contains("前天")) {
            return base.minusDays(2);
        }
        if (question.contains("上周") || question.contains("上星期")) {
            return base.minusWeeks(1).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        }
        if (question.contains("本周") || question.contains("这周") || question.contains("本星期")) {
            return base.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        }
        Matcher iso = Pattern.compile("(\\d{4})[-/年](\\d{1,2})[-/月](\\d{1,2})").matcher(question);
        if (iso.find()) {
            return safeDate(Integer.parseInt(iso.group(1)), Integer.parseInt(iso.group(2)),
                    Integer.parseInt(iso.group(3)));
        }
        Matcher cn = Pattern.compile("(\\d{1,2})月(\\d{1,2})[日号]").matcher(question);
        if (cn.find()) {
            return safeDate(base.getYear(), Integer.parseInt(cn.group(1)), Integer.parseInt(cn.group(2)));
        }
        return null;
    }

    private static LocalDate safeDate(int year, int month, int day) {
        try {
            return LocalDate.of(year, month, day);
        } catch (DateTimeException ignored) {
            return null;
        }
    }

    // ------------------------------------------------------------------
    // 显式条件抽取（与业务无关的语法模式）
    // ------------------------------------------------------------------

    private static final Pattern CONDITION_PATTERN = Pattern.compile(
            "(?<subject>[\\u4e00-\\u9fa5A-Za-z][\\u4e00-\\u9fa5A-Za-z0-9_]{1,15})\\s*"
                    + "(?<op>不等于|大于等于|小于等于|大于|小于|等于|为|是|!=|>=|<=|=|>|<)\\s*"
                    + "[“\"']?(?<value>[^\\s，,。;；？?、）)\"'“”]+)");

    /** 取值是疑问词而不是具体值时，不能当成条件（「数量为多少」不是条件） */
    private static final Set<String> INTERROGATIVE_VALUES = Set.of(
            "多少", "多少条", "多少条数据", "多少条记录", "几个", "几位", "几次", "几",
            "什么", "哪些", "哪些人", "哪位", "哪几位", "谁", "何人", "何", "怎样", "如何");

    /** 主语是时间词时不能当成条件字段（「今天为…」不是条件） */
    private static final Set<String> TIME_SUBJECTS = Set.of(
            "今天", "今日", "昨天", "昨日", "前天", "本周", "上周", "最近", "目前", "现在", "当前");

    /**
     * 抽取问句里所有「主语 运算符 取值」结构。
     * 这是业务无关的语法模式：无论主语是「异常等级」还是「订单状态」「知识空间」，都走同一条路径。
     */
    public static List<Condition> extractConditions(String question) {
        List<Condition> conditions = new ArrayList<>();
        if (question == null || question.isBlank()) {
            return conditions;
        }
        Matcher matcher = CONDITION_PATTERN.matcher(stripTimeExpressions(question));
        while (matcher.find()) {
            String subject = matcher.group("subject").trim();
            String value = normalizeValue(matcher.group("value"));
            if (subject.isEmpty() || value.isEmpty()) {
                continue;
            }
            if (TIME_SUBJECTS.contains(subject) || INTERROGATIVE_VALUES.contains(value)) {
                continue;
            }
            conditions.add(new Condition(subject, matcher.group("op"), value));
        }
        return conditions;
    }

    private static final List<Pattern> TIME_EXPRESSIONS = List.of(
            Pattern.compile("\\d{4}\\s*[-/年]\\s*\\d{1,2}\\s*[-/月]\\s*\\d{1,2}\\s*[日号]?"),
            Pattern.compile("\\d{1,2}\\s*月\\s*\\d{1,2}\\s*[日号]"),
            Pattern.compile("(?:最近|近|过去)\\s*\\d{1,2}\\s*天"),
            Pattern.compile("(?:最近|近|过去)\\s*(?:一|1)\\s*(?:周|星期|礼拜|个?月)"),
            Pattern.compile("今天|今日|当天|昨天|昨日|前天|本周|这周|上周|上星期|本星期"));

    /**
     * 去掉问句里的时间表达再抽条件：否则「12月3日异常等级为高」会把「日异常等级」
     * 当成主语，只能靠字段名模糊包含去碰运气。
     */
    static String stripTimeExpressions(String question) {
        String cleaned = question;
        for (Pattern pattern : TIME_EXPRESSIONS) {
            cleaned = pattern.matcher(cleaned).replaceAll(" ");
        }
        return cleaned;
    }

    /** 取值可能带上定语（「高的异常数据」），只保留到「的」之前 */
    private static String normalizeValue(String raw) {
        String value = raw == null ? "" : raw.trim();
        int cut = value.indexOf('的');
        if (cut > 0) {
            value = value.substring(0, cut);
        }
        return value;
    }

    public static String normalizeOp(String rawOp) {
        if (rawOp == null) {
            return "=";
        }
        return switch (rawOp) {
            case "不等于", "!=" -> "!=";
            case "大于", ">" -> ">";
            case "小于", "<" -> "<";
            case "大于等于", ">=" -> ">=";
            case "小于等于", "<=" -> "<=";
            default -> "=";
        };
    }

    // ------------------------------------------------------------------
    // 枚举字典：兼容 JSON 对象 / JSON 数组 / 分隔符列表
    // ------------------------------------------------------------------

    private static final Pattern ENUM_SEPARATOR = Pattern.compile("[,，|、/;；]");

    /**
     * 枚举字典 code -> label。
     *
     * <p>生产上三种写法并存：
     * <ul>
     *   <li>{@code {"1":"成功","0":"失败"}}（码值字典）</li>
     *   <li>{@code ["GET","POST"]}（纯码值）</li>
     *   <li>{@code 高,中,低}（分隔符列表）</li>
     * </ul>
     * 历史实现只按逗号切分，会把 JSON 对象切成 `{"1":"成功"` 这种非法片段，
     * 导致「成功」这类合法取值永远匹配不上，只能静默回退。
     */
    public static LinkedHashMap<String, String> enumDictionary(JsonNode field) {
        LinkedHashMap<String, String> dict = new LinkedHashMap<>();
        String raw = field == null ? "" : field.path("enumValues").asText("");
        if (raw == null || raw.isBlank()) {
            return dict;
        }
        String text = raw.trim();
        if (text.startsWith("{")) {
            Matcher pair = Pattern.compile("\"([^\"]*)\"\\s*:\\s*\"([^\"]*)\"").matcher(text);
            while (pair.find()) {
                dict.put(pair.group(1), pair.group(2));
            }
            if (!dict.isEmpty()) {
                return dict;
            }
        }
        if (text.startsWith("[")) {
            Matcher quoted = Pattern.compile("\"([^\"]*)\"").matcher(text);
            while (quoted.find()) {
                dict.put(quoted.group(1), quoted.group(1));
            }
            if (!dict.isEmpty()) {
                return dict;
            }
        }
        for (String part : ENUM_SEPARATOR.split(text)) {
            String trimmed = part.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            int colon = trimmed.indexOf(':');
            int fullWidthColon = trimmed.indexOf('：');
            int splitAt = colon >= 0 ? colon : fullWidthColon;
            if (splitAt > 0 && splitAt < trimmed.length() - 1) {
                String code = trimmed.substring(0, splitAt).trim();
                String label = trimmed.substring(splitAt + 1).trim();
                dict.put(code, label.isEmpty() ? code : label);
            } else {
                dict.put(trimmed, trimmed);
            }
        }
        return dict;
    }

    /**
     * 取值归一：码值或中文标签都能命中，忽略大小写；仍不命中则返回 null。
     *
     * <p>字段没有声明枚举时：文本型字段接受原值（自由文本过滤），非文本字段只接受 ASCII 码值，
     * 避免把「高」这类口语硬塞进数值列。
     */
    public static String resolveEnumValue(JsonNode field, String rawValue) {
        String token = rawValue == null ? "" : rawValue.trim();
        if (token.isEmpty()) {
            return null;
        }
        LinkedHashMap<String, String> dict = enumDictionary(field);
        if (dict.isEmpty()) {
            return isTextual(field) || isAsciiCode(token) ? token : null;
        }
        for (Map.Entry<String, String> entry : dict.entrySet()) {
            if (entry.getKey().equalsIgnoreCase(token)) {
                return entry.getKey();
            }
        }
        for (Map.Entry<String, String> entry : dict.entrySet()) {
            if (entry.getValue() != null && entry.getValue().equalsIgnoreCase(token)) {
                return entry.getKey();
            }
        }
        // 标签包含问句词（「成功」命中标签「成功/通过」）时采用，且必须唯一。
        // 方向只允许 label.contains(token)：反方向会把「不成功」「部分成功到一半」误判成「成功」。
        String fuzzy = null;
        for (Map.Entry<String, String> entry : dict.entrySet()) {
            String label = entry.getValue() == null ? "" : entry.getValue();
            if (label.isBlank()) {
                continue;
            }
            if (label.contains(token)) {
                if (fuzzy != null && !fuzzy.equals(entry.getKey())) {
                    return null;
                }
                fuzzy = entry.getKey();
            }
        }
        return fuzzy;
    }

    private static boolean isAsciiCode(String token) {
        return token.chars().allMatch(c -> c < 128) && token.chars().anyMatch(Character::isLetterOrDigit);
    }

    private static boolean isTextual(JsonNode field) {
        String type = field == null ? "" : field.path("type").asText("").toUpperCase(Locale.ROOT);
        return type.contains("CHAR") || type.contains("TEXT") || type.contains("STRING") || type.contains("ENUM");
    }

    // ------------------------------------------------------------------
    // 字段匹配：把问句里的主语对到卡片里的真实列
    // ------------------------------------------------------------------

    public static String fieldLabel(JsonNode field) {
        if (field == null) {
            return "";
        }
        String display = field.path("displayName").asText("").trim();
        if (!display.isEmpty()) {
            return display;
        }
        return field.path("name").asText("").trim();
    }

    /**
     * 主语 → 字段。评分优先级：中文名精确 > 物理列名精确 > 中文名包含 > 描述包含。
     * 只有唯一最优解才返回，避免「等级」同时命中「异常等级」「操作等级」时猜错。
     */
    public static JsonNode matchField(JsonNode card, String subject) {
        if (card == null || subject == null || subject.isBlank()) {
            return null;
        }
        JsonNode fields = card.get("fields");
        if (fields == null || !fields.isArray()) {
            return null;
        }
        String target = subject.trim();
        JsonNode best = null;
        int bestScore = 0;
        boolean tie = false;
        for (JsonNode field : fields) {
            String column = field.path("name").asText("");
            String display = field.path("displayName").asText("");
            String description = field.path("description").asText("");
            int score = 0;
            if (!display.isBlank() && display.equals(target)) {
                score = 100;
            } else if (!column.isBlank() && column.equalsIgnoreCase(target)) {
                score = 90;
            } else if (!display.isBlank() && (display.contains(target) || target.contains(display))) {
                score = 60 + Math.min(display.length(), target.length());
            } else if (!column.isBlank() && column.toLowerCase(Locale.ROOT).contains(target.toLowerCase(Locale.ROOT))
                    && target.length() >= 4) {
                score = 50;
            } else if (!description.isBlank() && description.contains(target)) {
                score = 40;
            }
            if (score > bestScore) {
                bestScore = score;
                best = field;
                tie = false;
            } else if (score == bestScore && score > 0) {
                tie = true;
            }
        }
        return tie ? null : best;
    }

    /** 条件主语 -> 认知卡片字段；找不到返回 null（供调用方区分「没有该字段」和「取值不支持」） */
    public static JsonNode findFieldBySubject(JsonNode card, String subject) {
        return matchField(card, subject);
    }

    /** 把问句条件解析成物理过滤条件；接不住的条件放进 unresolved，绝不静默丢弃 */
    public static FilterResolution resolveFilters(JsonNode card, String question) {
        List<ResolvedFilter> filters = new ArrayList<>();
        List<Condition> unresolved = new ArrayList<>();
        for (Condition condition : extractConditions(question)) {
            JsonNode field = matchField(card, condition.subject());
            if (field == null) {
                unresolved.add(condition);
                continue;
            }
            String column = field.path("name").asText("");
            String value = resolveEnumValue(field, condition.value());
            if (column.isBlank() || value == null) {
                unresolved.add(condition);
                continue;
            }
            Map<String, Object> filter = new LinkedHashMap<>();
            filter.put("field", column);
            filter.put("op", normalizeOp(condition.op()));
            filter.put("value", value);
            filters.add(new ResolvedFilter(column, fieldLabel(field), filter));
        }
        return new FilterResolution(filters, unresolved);
    }

    /** 中文标签最短匹配长度：单字标签（如「高」以外的「是」）容易误命中，不参与匹配 */
    private static final int MIN_LABEL_MATCH_LENGTH = 2;

    /**
     * 枚举标签命中：问句里直接出现某个字段声明过的中文标签时（例如「成功」「高」「失败」），
     * 生成该字段的等值过滤。
     *
     * <p>这一步完全由认知卡片的枚举字典驱动，不预设任何业务词，因此换成「订单状态=已发货」
     * 或「任务优先级=高」时同样生效。同一字段命中多个标签时取最长者（「部分成功」优先于「成功」），
     * 命中长度相同则视为歧义并跳过，交给模型澄清。
     *
     * @param excludeColumns 已被「主语 运算符 取值」显式条件覆盖的字段，避免重复过滤
     */
    public static List<ResolvedFilter> enumLabelFilters(JsonNode card, String question, Set<String> excludeColumns) {
        List<ResolvedFilter> filters = new ArrayList<>();
        JsonNode fields = card == null ? null : card.get("fields");
        if (fields == null || !fields.isArray() || question == null || question.isBlank()) {
            return filters;
        }
        for (JsonNode field : fields) {
            String column = field.path("name").asText("");
            if (column.isBlank() || (excludeColumns != null && excludeColumns.contains(column))) {
                continue;
            }
            LinkedHashMap<String, String> dict = enumDictionary(field);
            if (dict.isEmpty()) {
                continue;
            }
            String bestCode = null;
            String bestLabel = null;
            boolean ambiguous = false;
            for (Map.Entry<String, String> entry : dict.entrySet()) {
                String label = entry.getValue();
                if (label == null || label.length() < MIN_LABEL_MATCH_LENGTH
                        || !containsCjk(label) || !question.contains(label)) {
                    continue;
                }
                if (bestLabel == null || label.length() > bestLabel.length()) {
                    bestCode = entry.getKey();
                    bestLabel = label;
                    ambiguous = false;
                } else if (label.length() == bestLabel.length() && !entry.getKey().equals(bestCode)) {
                    ambiguous = true;
                }
            }
            if (bestCode == null || ambiguous) {
                continue;
            }
            Map<String, Object> filter = new LinkedHashMap<>();
            filter.put("field", column);
            filter.put("op", "=");
            filter.put("value", bestCode);
            filters.add(new ResolvedFilter(column, fieldLabel(field) + "=" + bestLabel, filter));
        }
        return filters;
    }

    private static boolean containsCjk(String text) {
        return text != null && text.codePoints().anyMatch(c -> c >= 0x4E00 && c <= 0x9FFF);
    }

    /**
     * 从问句推导数据集能力要求。
     *
     * <p>线索词、必须具备的角色与「至少其一」的角色组都来自配置；
     * 动作词额外要求结果标签时（如只统计成功的动作），也在这里汇总成能力要求。
     * 没有命中任何线索时返回空要求，调用方应保持原有匹配行为。
     */
    public static CapabilityProfile capabilityProfile(String question,
                                                      List<DatasetCapabilityRule> rules,
                                                      Map<String, ActionTokenPolicy> actionTokens) {
        if (question == null || question.isBlank()) {
            return CapabilityProfile.none();
        }
        List<String> required = new ArrayList<>();
        List<List<String>> anyOfGroups = new ArrayList<>();
        List<String> preferred = new ArrayList<>();
        if (rules != null) {
            for (DatasetCapabilityRule rule : rules) {
                if (rule == null || rule.isEmpty() || !matchesAnyTerm(question, rule.terms())) {
                    continue;
                }
                for (String role : DatasetCapabilityRule.normalizeRoles(rule.allOf())) {
                    if (!required.contains(role)) {
                        required.add(role);
                    }
                }
                List<String> group = DatasetCapabilityRule.normalizeRoles(rule.anyOf());
                group.removeAll(required);
                if (!group.isEmpty() && !anyOfGroups.contains(group)) {
                    anyOfGroups.add(group);
                }
                for (String role : DatasetCapabilityRule.normalizeRoles(rule.prefer())) {
                    if (!preferred.contains(role)) {
                        preferred.add(role);
                    }
                }
            }
        }
        ActionTokenPolicy action = matchActionToken(question, actionTokens);
        String outcomeLabel = action != null && action.requiresOutcome() ? action.outcomeLabel().trim() : null;
        return new CapabilityProfile(List.copyOf(required), List.copyOf(anyOfGroups), outcomeLabel,
                List.copyOf(preferred));
    }

    private static boolean matchesAnyTerm(String question, List<String> terms) {
        if (terms == null) {
            return false;
        }
        for (String term : terms) {
            if (term != null && !term.isBlank() && question.contains(term.trim())) {
                return true;
            }
        }
        return false;
    }

    /**
     * 数据集声明的语义角色集合。
     *
     * <p>优先读 catalog 的数据集级 {@code semanticRoles}（清单卡片也有）；
     * 旧响应没有该字段时回退到字段级 {@code semanticRole}，保证滚动升级期间可用。
     */
    public static Set<String> datasetSemanticRoles(JsonNode card) {
        Set<String> roles = new java.util.LinkedHashSet<>();
        if (card == null) {
            return roles;
        }
        JsonNode declared = card.get("semanticRoles");
        if (declared != null && declared.isArray()) {
            for (JsonNode role : declared) {
                String text = role.asText("");
                if (!text.isBlank()) {
                    roles.add(text.trim().toUpperCase(Locale.ROOT));
                }
            }
        }
        if (!roles.isEmpty()) {
            return roles;
        }
        JsonNode fields = card.get("fields");
        if (fields != null && fields.isArray()) {
            for (JsonNode field : fields) {
                String role = field.path("semanticRole").asText("");
                if (!role.isBlank()) {
                    roles.add(role.trim().toUpperCase(Locale.ROOT));
                }
            }
        }
        return roles;
    }

    /** 该卡片是否带有可用的能力声明（旧清单接口没有，能力筛选必须整体跳过） */
    public static boolean declaresSemanticRoles(JsonNode card) {
        return !datasetSemanticRoles(card).isEmpty();
    }

    /** 候选数据集是否满足问句能力要求；空要求恒为真 */
    public static boolean satisfiesCapability(JsonNode card, CapabilityProfile profile) {
        if (profile == null || profile.isEmpty()) {
            return true;
        }
        Set<String> roles = datasetSemanticRoles(card);
        for (String role : profile.requiredRoles()) {
            if (!roles.contains(role)) {
                return false;
            }
        }
        for (List<String> group : profile.anyOfGroups()) {
            boolean matched = false;
            for (String role : group) {
                if (roles.contains(role)) {
                    matched = true;
                    break;
                }
            }
            if (!matched) {
                return false;
            }
        }
        String outcomeLabel = profile.outcomeLabel();
        return outcomeLabel == null || outcomeLabel.isBlank() || hasEnumLabel(card, outcomeLabel);
    }

    /**
     * 多个候选都满足硬性能力要求时的排序分：命中的「优先角色」越多越靠前。
     * 只做排序，不参与排除；没有配置 prefer 时恒为 0。
     */
    public static int preferenceScore(JsonNode card, CapabilityProfile profile) {
        if (card == null || profile == null || profile.preferredRoles() == null
                || profile.preferredRoles().isEmpty()) {
            return 0;
        }
        Set<String> roles = datasetSemanticRoles(card);
        int score = 0;
        for (String role : profile.preferredRoles()) {
            if (roles.contains(role)) {
                score++;
            }
        }
        return score;
    }

    /**
     * 卡片是否声明了指定枚举标签。
     *
     * <p>完整认知卡片从 {@code fields[].enumValues} 判断；清单卡片从
     * {@code enumFields[].labels} 判断。标签本身来自配置，不在代码里预设。
     */
    public static boolean hasEnumLabel(JsonNode card, String label) {
        if (card == null || label == null || label.isBlank()) {
            return false;
        }
        String target = label.trim();
        JsonNode fields = card.get("fields");
        if (fields != null && fields.isArray()) {
            for (JsonNode field : fields) {
                for (String value : enumDictionary(field).values()) {
                    if (value != null && value.trim().equals(target)) {
                        return true;
                    }
                }
            }
        }
        JsonNode enumFields = card.get("enumFields");
        if (enumFields != null && enumFields.isArray()) {
            for (JsonNode field : enumFields) {
                JsonNode labels = field.get("labels");
                if (labels == null || !labels.isArray()) {
                    continue;
                }
                for (JsonNode item : labels) {
                    if (item.isValueNode() && target.equals(item.asText("").trim())) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /**
     * 按配置的结果标签生成等值过滤（标签 -> 数据集枚举码值）。
     *
     * <p>只使用完整认知卡片：清单卡片只有标签没有码值，无法构造合法过滤。
     * 同一标签命中多个字段时视为歧义返回 null，由调用方如实披露或交回模型。
     */
    public static ResolvedFilter outcomeLabelFilter(JsonNode card, String label, Set<String> excludeColumns) {
        if (card == null || label == null || label.isBlank()) {
            return null;
        }
        String target = label.trim();
        JsonNode fields = card.get("fields");
        if (fields == null || !fields.isArray()) {
            return null;
        }
        ResolvedFilter found = null;
        for (JsonNode field : fields) {
            String column = field.path("name").asText("");
            if (column.isBlank() || (excludeColumns != null && excludeColumns.contains(column))) {
                continue;
            }
            for (Map.Entry<String, String> entry : enumDictionary(field).entrySet()) {
                if (entry.getValue() == null || !entry.getValue().trim().equals(target)) {
                    continue;
                }
                if (found != null && !found.column().equals(column)) {
                    return null;
                }
                Map<String, Object> filter = new LinkedHashMap<>();
                filter.put("field", column);
                filter.put("op", "=");
                filter.put("value", entry.getKey());
                found = new ResolvedFilter(column, fieldLabel(field) + "=" + target, filter);
                break;
            }
        }
        return found;
    }

    /**
     * 在问句里找命中的动作词策略：取最长命中词，避免「登录」压过「退出登录」这类歧义。
     * 策略内容（路径片段、空结果口径、披露文案）全部来自配置，代码不含业务词。
     */
    public static ActionTokenPolicy matchActionToken(String question,
                                                     Map<String, ActionTokenPolicy> tokens) {
        if (question == null || question.isBlank() || tokens == null || tokens.isEmpty()) {
            return null;
        }
        ActionTokenPolicy best = null;
        for (ActionTokenPolicy policy : tokens.values()) {
            if (policy == null || policy.term() == null || policy.term().isBlank()
                    || !question.contains(policy.term())) {
                continue;
            }
            if (best == null || policy.term().length() > best.term().length()) {
                best = policy;
            }
        }
        return best;
    }

    /**
     * 路径动作过滤：问句里的动作词经配置策略映射为路径片段，生成 {@code uriField like %xxx%}。
     *
     * <p>字典来自配置（{@code ai-agent.action-uri-tokens}），不是代码常量；数据集没有
     * 访问路径字段时直接返回空列表，由调用方改用「当天有访问记录」的明确口径。
     */
    public static List<ResolvedFilter> uriActionFilters(JsonNode card, String question,
                                                        Map<String, ActionTokenPolicy> tokens) {
        List<ResolvedFilter> filters = new ArrayList<>();
        String uriField = findUriField(card);
        if (uriField == null) {
            return filters;
        }
        ActionTokenPolicy policy = matchActionToken(question, tokens);
        if (policy == null || policy.uri() == null || policy.uri().isBlank()) {
            return filters;
        }
        Map<String, Object> filter = new LinkedHashMap<>();
        filter.put("field", uriField);
        filter.put("op", "like");
        filter.put("value", "%" + policy.uri().trim() + "%");
        filters.add(new ResolvedFilter(uriField, policy.term() + "（路径含 " + policy.uri().trim() + "）", filter));
        return filters;
    }

    // ------------------------------------------------------------------
    // 时间字段推断：推荐字段缺失时按字段类型/语义推断，而不是写死 create_time
    // ------------------------------------------------------------------

    private static final Pattern TIME_NAME = Pattern.compile(
            "time|date|timestamp|_at$|时间|日期", Pattern.CASE_INSENSITIVE);
    /** 耗时/时长类列以 time 结尾但不是时间轴，不能当时间字段 */
    private static final Pattern DURATION_NAME = Pattern.compile(
            "duration|elapsed|latency|cost|耗时|时长|用时", Pattern.CASE_INSENSITIVE);

    public static String inferTimeField(JsonNode card) {
        if (card == null) {
            return null;
        }
        JsonNode fields = card.get("fields");
        if (fields == null || !fields.isArray()) {
            return null;
        }
        String typed = null;
        String named = null;
        for (JsonNode field : fields) {
            String column = field.path("name").asText("");
            if (column.isBlank()) {
                continue;
            }
            String display = field.path("displayName").asText("");
            boolean durationLike = DURATION_NAME.matcher(column).find() || DURATION_NAME.matcher(display).find();
            String semanticType = field.path("semanticType").asText("").toUpperCase(Locale.ROOT);
            String type = field.path("type").asText("").toUpperCase(Locale.ROOT);
            if ("TIME".equals(semanticType)) {
                return column;
            }
            if (typed == null && !durationLike && (type.contains("DATE") || type.contains("TIME"))) {
                typed = column;
            }
            if (named == null && !durationLike && TIME_NAME.matcher(column).find()) {
                named = column;
            }
        }
        return typed != null ? typed : named;
    }

    // ------------------------------------------------------------------
    // 人员/访问类数据集识别：按字段能力判断，不按表名判断
    // ------------------------------------------------------------------

    private static final Pattern USER_FIELD = Pattern.compile(
            "user|operator|account|member|用户|操作人|账号|成员", Pattern.CASE_INSENSITIVE);
    private static final Pattern URI_FIELD = Pattern.compile(
            "uri|url|path|endpoint|route|接口|路径|地址", Pattern.CASE_INSENSITIVE);

    /**
     * 语义角色取值：与 data-warehouse 的 {@code SemanticRole} 枚举是同一份契约，
     * 由数据侧声明、此处只做匹配。新增角色须两侧同步并升级契约版本。
     */
    private static final String ROLE_PERSON_ID = "PERSON_ID";
    private static final String ROLE_PERSON_NAME = "PERSON_NAME";
    private static final String ROLE_URI = "URI";
    private static final String ROLE_MODULE = "MODULE";

    public static String findUserField(JsonNode card) {
        List<String> fields = findUserFields(card);
        return fields.isEmpty() ? null : fields.get(0);
    }

    /**
     * 所有「人员标识」类字段，按出现顺序返回。
     * 已声明语义角色时按 PERSON_ID → PERSON_NAME 排序（主键型在前、可读名称在后）；
     * 未声明时回落到列名/显示名正则，保持存量数据集行为不变。
     */
    public static List<String> findUserFields(JsonNode card) {
        List<String> declared = fieldsByRoles(card, ROLE_PERSON_ID, ROLE_PERSON_NAME);
        if (!declared.isEmpty()) {
            SEMANTIC_LOG.info("[dataset-semantic] person fields source=DECLARED fields={}", declared);
            return declared;
        }
        List<String> fields = new ArrayList<>();
        JsonNode array = card == null ? null : card.get("fields");
        if (array == null || !array.isArray()) {
            return fields;
        }
        for (JsonNode field : array) {
            String column = field.path("name").asText("");
            String display = field.path("displayName").asText("");
            if (column.isBlank()) {
                continue;
            }
            if (USER_FIELD.matcher(column).find() || USER_FIELD.matcher(display).find()) {
                fields.add(column);
            }
        }
        if (!fields.isEmpty()) {
            SEMANTIC_LOG.info("[dataset-semantic] person fields source=INFERRED fields={}", fields);
        }
        return fields;
    }

    public static String findUriField(JsonNode card) {
        String declared = firstFieldByRole(card, ROLE_URI);
        if (declared != null) {
            SEMANTIC_LOG.info("[dataset-semantic] uri field source=DECLARED field={}", declared);
            return declared;
        }
        String inferred = firstFieldMatching(card, URI_FIELD);
        if (inferred != null) {
            SEMANTIC_LOG.info("[dataset-semantic] uri field source=INFERRED field={}", inferred);
        }
        return inferred;
    }

    /** 模块/服务类字段：字段中文名或说明里明确是「模块 / 服务 / 系统 / module / service」 */
    private static final Pattern MODULE_FIELD = Pattern.compile(
            "模块|服务|系统|module|service|application", Pattern.CASE_INSENSITIVE);

    /**
     * 「访问过什么模块」优先按数据集自己的模块字段分组；没有该字段时返回 null，
     * 由调用方退回按访问路径的路径段归并。判断依据是字段语义，不是固定列名。
     */
    public static String findModuleField(JsonNode card) {
        JsonNode fields = card == null ? null : card.get("fields");
        if (fields == null || !fields.isArray()) {
            return null;
        }
        String uriField = findUriField(card);
        for (JsonNode field : fields) {
            String column = field.path("name").asText("");
            if (column.isBlank() || column.equals(uriField)) {
                continue;
            }
            if (ROLE_MODULE.equalsIgnoreCase(field.path("semanticRole").asText(""))) {
                SEMANTIC_LOG.info("[dataset-semantic] module field source=DECLARED field={}", column);
                return column;
            }
        }
        for (JsonNode field : fields) {
            String column = field.path("name").asText("");
            if (column.isBlank() || column.equals(uriField)) {
                continue;
            }
            String display = field.path("displayName").asText("");
            String description = field.path("description").asText("");
            if (MODULE_FIELD.matcher(display).find() || MODULE_FIELD.matcher(description).find()) {
                SEMANTIC_LOG.info("[dataset-semantic] module field source=INFERRED field={}", column);
                return column;
            }
        }
        return null;
    }

    /** 按声明角色取字段，按传入的角色顺序排序；未命中的角色不产生占位。 */
    private static List<String> fieldsByRoles(JsonNode card, String... roles) {
        List<String> ordered = new ArrayList<>();
        JsonNode array = card == null ? null : card.get("fields");
        if (array == null || !array.isArray()) {
            return ordered;
        }
        for (String role : roles) {
            for (JsonNode field : array) {
                String column = field.path("name").asText("");
                if (column.isBlank() || ordered.contains(column)) {
                    continue;
                }
                if (role.equalsIgnoreCase(field.path("semanticRole").asText(""))) {
                    ordered.add(column);
                }
            }
        }
        return ordered;
    }

    private static String firstFieldByRole(JsonNode card, String role) {
        List<String> fields = fieldsByRoles(card, role);
        return fields.isEmpty() ? null : fields.get(0);
    }

    private static final Pattern USER_LABEL_FIELD = Pattern.compile(
            "username|user_name|nickname|nick_name|display_name|real_name|姓名|用户名|昵称|名称",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern USER_KEY_FIELD = Pattern.compile(
            "(^|_)id$|_id$|账号|工号|编号", Pattern.CASE_INSENSITIVE);

    /** 人员可读名称列（username / 用户名 / 昵称…）；没有则返回 null */
    public static String findUserLabelField(JsonNode card) {
        String declared = firstFieldByRole(card, ROLE_PERSON_NAME);
        if (declared != null) {
            return declared;
        }
        List<String> userFields = findUserFields(card);
        for (String column : userFields) {
            if (USER_LABEL_FIELD.matcher(column).find()) {
                return column;
            }
        }
        return null;
    }

    /** 人员标识列（user_id / 工号…）：优先 id 型，其次第一个人员字段 */
    public static String findUserKeyField(JsonNode card) {
        String declared = firstFieldByRole(card, ROLE_PERSON_ID);
        if (declared != null) {
            return declared;
        }
        List<String> userFields = findUserFields(card);
        String label = findUserLabelField(card);
        for (String column : userFields) {
            if (column.equals(label)) {
                continue;
            }
            if (USER_KEY_FIELD.matcher(column).find()) {
                return column;
            }
        }
        for (String column : userFields) {
            if (!column.equals(label)) {
                return column;
            }
        }
        return userFields.isEmpty() ? null : userFields.get(0);
    }

    /**
     * 访问路径归并模块：跳过空段与 api/v1/v2 版本段后取第一个业务段；
     * 全是数字（纯 ID 路径）时返回 fallback。不依赖任何固定接口名。
     */
    public static String moduleOf(String uri, String fallback) {
        if (uri == null || uri.isBlank()) {
            return fallback;
        }
        String path = uri;
        int scheme = path.indexOf("://");
        if (scheme >= 0) {
            int slash = path.indexOf('/', scheme + 3);
            path = slash < 0 ? "" : path.substring(slash);
        }
        int query = path.indexOf('?');
        if (query >= 0) {
            path = path.substring(0, query);
        }
        String[] parts = path.split("/");
        int index = 0;
        while (index < parts.length && (parts[index].isBlank() || isPathVersion(parts[index])
                || parts[index].chars().allMatch(Character::isDigit))) {
            index++;
        }
        return index < parts.length && !parts[index].isBlank() ? parts[index] : fallback;
    }

    /**
     * 数据集声明了「模块/服务」字段，但值本身不可读（IP、纯数字 ID、哈希）时，
     * 退回按访问路径归并出模块名。判定只看值形态，不含任何业务词：
     * 采集端把目标服务写成 Pod IP 这类数据质量问题不应直接暴露给用户。
     */
    private static final Pattern OPAQUE_MODULE_VALUE = Pattern.compile(
            // 明文或已脱敏的 IPv4（如 172.30.0.15 / 172.30.*.* / 172.30.0.*）
            "^(?:\\d{1,3}|\\*)(?:\\.(?:\\d{1,3}|\\*)){3}(?::\\d+)?$"
                    // 以 IP 为主机的 URL（历史采集端曾把完整下游地址写进服务字段）
                    + "|^https?://(?:\\d{1,3}|\\*)(?:\\.(?:\\d{1,3}|\\*)){3}(?::\\d+)?(?:/.*)?$"
                    + "|^\\d+$|^[0-9a-fA-F]{8,}$");

    public static String moduleLabel(String declaredModule, String uri, String fallback) {
        String declared = declaredModule == null ? "" : declaredModule.trim();
        if (!declared.isEmpty() && !OPAQUE_MODULE_VALUE.matcher(declared).matches()) {
            return declared;
        }
        return moduleOf(uri, fallback);
    }

    private static boolean isPathVersion(String segment) {
        if (segment == null || segment.isBlank()) {
            return false;
        }
        return "api".equalsIgnoreCase(segment) || segment.matches("[vV]\\d+");
    }

    /** 成功/失败类字段：枚举标签里出现「成功」或「失败」的字段 */
    public static String findOutcomeField(JsonNode card) {
        JsonNode fields = card == null ? null : card.get("fields");
        if (fields == null || !fields.isArray()) {
            return null;
        }
        for (JsonNode field : fields) {
            LinkedHashMap<String, String> dict = enumDictionary(field);
            for (String label : dict.values()) {
                if (label != null && (label.contains("成功") || label.contains("失败"))) {
                    return field.path("name").asText("");
                }
            }
        }
        return null;
    }

    private static String firstFieldMatching(JsonNode card, Pattern pattern) {
        JsonNode fields = card == null ? null : card.get("fields");
        if (fields == null || !fields.isArray()) {
            return null;
        }
        for (JsonNode field : fields) {
            String column = field.path("name").asText("");
            String display = field.path("displayName").asText("");
            if (pattern.matcher(column).find() || pattern.matcher(display).find()) {
                return column;
            }
        }
        return null;
    }

    /** 在可见数据集里挑出最符合「人员访问轨迹」能力的一个；没有则返回 null */
    public static JsonNode matchUserActivityDataset(JsonNode cards) {
        if (cards == null || !cards.isArray()) {
            return null;
        }
        JsonNode best = null;
        int bestScore = 0;
        for (JsonNode card : cards) {
            int score = 0;
            if (findUserField(card) != null) {
                score += 2;
            }
            if (findUriField(card) != null) {
                score += 2;
            }
            if (findOutcomeField(card) != null) {
                score += 1;
            }
            if (score > bestScore) {
                bestScore = score;
                best = card;
            } else if (score == bestScore) {
                best = null;
            }
        }
        return bestScore >= 4 ? best : null;
    }

}
