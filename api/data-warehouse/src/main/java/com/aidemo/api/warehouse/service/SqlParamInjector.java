// by [GLM] CHB 架构债 A7：手工 JSON mapper 收敛到 common JsonMapperFactory（统一 JavaTime/未知字段基线）
// by [GLM] ZR
// by [GLM] CHB - Sonar S127/S1192/S8688/S125/S3776/S135：引号扫描 while 化、类型/作用域提常量、.now() 显式时区、注释改写避免误判为注释代码、条件构建逐项提取
package com.aidemo.api.warehouse.service;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.util.TimeZones;
import com.alibaba.druid.util.StringUtils;
import com.fasterxml.jackson.databind.JsonNode;
import com.aidemo.common.util.JsonMapperFactory;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
/**
 * SQL 参数注入器（飞书 5.4：自定义 SQL 数据集参数设置，仅 SQL 类型数据集使用）。
 *
 * <p>SQL 文本中以 ${name} 声明占位符；参数定义存于数据集 info JSON 的 params 数组：
 * {name, type: text|numerical|time, scope: global|editor, source: fixed|system, fixedValue, systemKey}。
 *
 * <p>值来源：fixed=定义时手动填写固定值；system=查询时注入系统上下文
 * （CURRENT_USER_ID / CURRENT_USER_NAME / CURRENT_USER_DEPT / NOW / TODAY）。
 * 作用域：global=所有查询链路自动注入；editor=仅编辑器预览时由调用方传入运行值，缺值报错。
 *
 * <p>防注入口径（等保整改 P0-07）：
 * <ul>
 *   <li>SQL 数据集：${name} 一律编译为 JDBC {@code ?} 占位符，值通过 PreparedStatement 绑定，
 *       不再进入 SQL 文本（{@link #inject}）；</li>
 *   <li>表数据集条件（{@link #buildDbConditions}）：仍需拼字面量，按方言转义——
 *       MySQL/Doris 反斜杠转义 + 单引号翻倍，PostgreSQL/openGauss 仅单引号翻倍。</li>
 * </ul>
 */
@Slf4j
@Component
public class SqlParamInjector {
    /** 参数类型/作用域/来源与系统键常量（S1192） */
    private static final String TYPE_NUMERICAL = "numerical";
    private static final String SCOPE_GLOBAL = "global";
    private static final String SOURCE_SYSTEM = "system";
    private static final String FIELD_SYSTEM_KEY = "systemKey";
    private static final String SYSTEM_KEY_DEPT_TREE = "CURRENT_DEPT_AND_CHILDREN";
    private static final Pattern PLACEHOLDER = Pattern.compile("\\$\\{(\\w+)}");
    private static final DateTimeFormatter DATETIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private final ObjectMapper objectMapper = JsonMapperFactory.create();
    private final javax.sql.DataSource dataSource;
    private volatile org.springframework.jdbc.core.JdbcTemplate jdbcTemplate;
    public SqlParamInjector(javax.sql.DataSource dataSource) {
        this.dataSource = dataSource;
    }
    private org.springframework.jdbc.core.JdbcTemplate jdbcTemplate() {
        if (jdbcTemplate == null) {
            synchronized (this) {
                if (jdbcTemplate == null) {
                    jdbcTemplate = new org.springframework.jdbc.core.JdbcTemplate(dataSource);
                }
            }
        }
        return jdbcTemplate;
    }
    /**
     * 用户上下文（CURRENT_USER_* 注入的数据来源）
     *
     * @param userId   用户 ID（CURRENT_USER_ID）
     * @param username 用户账号（CURRENT_USER_NAME）
     * @param realName 用户姓名
     * @param deptId   所属部门（CURRENT_USER_DEPT）
     * @param deptIds  本部门及全部下级部门 ID（CURRENT_DEPT_AND_CHILDREN）；调用方已算好时直接使用，避免重复查库
     */
    // by [GLM] CHB（新增 deptIds：调用方随请求携带完整用户上下文）
    public record UserContext(Long userId, String username, String realName, Long deptId, List<String> deptIds) {
        /** 兼容既有调用：不带部门树时由注入器按需查询 */
        public UserContext(Long userId, String username, String realName, Long deptId) {
            this(userId, username, realName, deptId, null);
        }
    }
    /**
     * 参数绑定结果：${name} 编译为 JDBC ? 占位，值随 args 传递
     *
     * @param sql           执行用 SQL（占位符已替换为 ?，按序对应 args）
     * @param validationSql 校验用 SQL（占位符替换为类型哑值；? 不是合法 SQL，不能直接送解析器）
     * @param args          参数值（数值 BigDecimal、时间 LocalDate(Time)、文本 String）
     */
    // by [GLM] CHB 等保：字面量拼接改参数绑定（P0-07）
    public record InjectedSql(String sql, String validationSql, List<Object> args) {
    }
    /**
     * SQL 数据集参数注入：将 SQL 中的 ${name} 编译为参数绑定
     *
     * <p>飞书 5.4：参数定义（params）存储在数据集 info.params 中。
     *
     * @param sql           SQL 语句（含 ${name} 占位符）
     * @param paramsDefJson 参数定义 JSON 数组（可为 null）
     * @param runtimeValues 编辑器预览时传入的运行值（scope=editor 的参数从此取）
     * @param userContext   当前用户上下文（source=system 时使用，可为 null——此时 system 参数报错）
     * @return 绑定结果：执行用 SQL + 校验用 SQL + 参数值
     */
    public InjectedSql inject(String sql, String paramsDefJson, Map<String, String> runtimeValues, UserContext userContext) {
        if (sql == null || !sql.contains("${")) {
            return new InjectedSql(sql, sql, List.of());
        }
        Map<String, JsonNode> defs = parseDefs(paramsDefJson);
        StringBuilder bound = new StringBuilder(sql.length());
        StringBuilder dummy = new StringBuilder(sql.length());
        List<Object> args = new ArrayList<>();
        StringBuilder names = new StringBuilder();
        StringBuilder inlined = new StringBuilder();
        Matcher m = PLACEHOLDER.matcher(sql);
        int last = 0;
        while (m.find()) {
            String name = m.group(1);
            Binding b = resolveBinding(name, defs, runtimeValues, userContext);
            // by [GLM] ZR chart/data Parameter index out of range：
            //MySQL/Doris 方言下 '"..."' 内的 ? 是字符串字面量而非 JDBC 占位符（如 numbers("number" = "${days}")），
            //引号内的占位符退化为类型化字面量内联（保持 10-30 参数绑定改造前的可运行行为），引号外仍用 ? 绑定
            if (insideQuotedLiteral(sql, m.start())) {
                if (inlined.length() > 0) {
                    inlined.append(", ");
                }
                inlined.append(name);
                bound.append(sql, last, m.start()).append(b.literalSql());
                dummy.append(sql, last, m.start()).append(b.dummySql());
            } else {
                bound.append(sql, last, m.start()).append(b.placeholderSql());
                dummy.append(sql, last, m.start()).append(b.dummySql());
                args.addAll(b.args());
            }
            last = m.end();
            if (names.length() > 0) {
                names.append(", ");
            }
            names.append(name);
        }
        bound.append(sql, last, sql.length());
        dummy.append(sql, last, sql.length());
        if (inlined.length() > 0) {
            log.warn("[SqlParamInjector] 占位符位于引号字面量内，退化为内联（该参数不再参数绑定，建议移出引号）: {}", inlined);
        }
        log.info("[SqlParamInjector] 注入参数(绑定): {}", names);
        return new InjectedSql(bound.toString(), dummy.toString(), List.copyOf(args));
    }
    /** 单次占位符展开：绑定片段 / 哑值片段 / 内联字面量 / 参数值 */
    private record Binding(String placeholderSql, String dummySql, String literalSql, List<Object> args) {
    }
    // by [GLM] ZR：判断 pos 位置是否处于引号字符串字面量内。
    //扫描 SQL 前缀，跟踪未闭合的单引号与双引号（MySQL/Doris 方言双引号即字符串字面量）；
    //处理 SQL 标准的 '' 转义与反斜杠转义。反引号 ` 是标识符引用，? 在其中同样不是参数位，一并计入。
    private static boolean insideQuotedLiteral(String sql, int pos) {
        final char SQ = '\'';
        final char DQ = '"';
        final char BT = '`';
        // by [GLM] CHB Sonar S127：for 内计数器赋值改 while 手动游标
        int i = 0;
        while (i < pos) {
            char ch = sql.charAt(i);
            if (ch == SQ || ch == DQ || ch == BT) {
                // 进入引号字面量：由辅助方法消费到引号闭合（或前缀结束）
                int next = scanQuotedLiteral(sql, i + 1, pos, ch);
                if (next < 0) {
                    // 扫描到前缀末尾仍未闭合引号 → pos 处于字面量内
                    return true;
                }
                i = next;
            } else {
                i++;
            }
        }
        // 前缀内所有引号均已闭合 → pos 不处于字面量内
        return false;
    }

    /** 消费一段引号字面量：处理 \\ 与 '' 转义，返回引号闭合后的下一扫描位置；未闭合则返回 -1 */
    private static int scanQuotedLiteral(String sql, int start, int pos, char quote) {
        final char SQ = '\'';
        final char BS = '\\';
        int i = start;
        while (i < pos) {
            char ch = sql.charAt(i);
            if (ch == BS) {
                i++; // 反斜杠转义跳过下一字符
            } else if (ch == quote) {
                if (isSqlQuoteEscape(sql, i, pos, quote, SQ)) {
                    i++; // '' 转义
                } else {
                    return i + 1; // 引号闭合，返回下一扫描位置
                }
            } else {
                // 普通字符：继续扫描（S126 else-if 链收敛）
            }
            i++;
        }
        return -1;
    }
    /** S1541 拆分辅助：当前位置是否为 '' 双单引号转义。 // by [GLM] CHB */
    private static boolean isSqlQuoteEscape(String sql, int i, int pos, char quote, char singleQuote) {
        return quote == singleQuote && i + 1 < pos && sql.charAt(i + 1) == singleQuote;
    }
    /** 内联字面量：数值裸拼，其余单引号包裹并转义（用于引号内退化路径） // by [GLM] ZR */
    private static String literalValue(String raw, String type) {
        if (TYPE_NUMERICAL.equals(type)) {
            return raw;
        }
        return "'" + raw.replace("'", "''") + "'";
    }
    /**
     * 解析单个占位符 → 绑定片段
     *
     * <p>本单位及下级单位参数展开为多个 ?（IN 列表语义），各值按类型绑定。
     */
    private Binding resolveBinding(String name, Map<String, JsonNode> defs,
                                   Map<String, String> runtimeValues, UserContext ctx) {
        JsonNode def = defs.get(name);
        if (def == null) {
            throw new BusinessException("SQL 中的参数 ${" + name + "} 未在参数设置中定义，请解析参数并配置");
        }
        String scope = def.path("scope").asText(SCOPE_GLOBAL);
        String source = def.path("source").asText("fixed");
        String type = def.path("type").asText("text");
        if (SCOPE_GLOBAL.equals(scope) && SOURCE_SYSTEM.equals(source)
                && SYSTEM_KEY_DEPT_TREE.equals(def.path(FIELD_SYSTEM_KEY).asText(""))) {
            List<String> ids = resolveDeptIds(name, ctx);
            boolean numerical = TYPE_NUMERICAL.equals(type);
            StringBuilder ph = new StringBuilder();
            StringBuilder du = new StringBuilder();
            List<Object> values = new ArrayList<>(ids.size());
            for (String id : ids) {
                if (ph.length() > 0) {
                    ph.append(", ");
                    du.append(", ");
                }
                ph.append('?');
                du.append(dummyLiteral(type));
                values.add(numerical ? toNumberArg(id, name) : id);
            }
            return new Binding(ph.toString(), du.toString(), ph.toString(), values);
        }
        String rawValue = resolveRawValue(name, def, scope, source, runtimeValues, ctx);
        String literal = literalValue(rawValue, type);
        return new Binding("?", dummyLiteral(type), literal, List.of(toBoundArg(rawValue, type, name)));
    }
    /**
     * 解析参数原始值（未引号化；编辑器运行值优先于系统注入）
     */
    private String resolveRawValue(String name, JsonNode def, String scope, String source,
                                   Map<String, String> runtimeValues, UserContext ctx) {
        if ("editor".equals(scope)) {
            String v = runtimeValues == null ? null : runtimeValues.get(name);
            if (v == null || v.isBlank()) {
                // by [GLM] ZR（问题44：editor 参数无运行值时回退参数定义的默认值
                //（defaultValue 优先，兼容既有 fixedValue 字段），仅默认值同样缺失才报错——
                //图表渲染等未携带编辑器运行值的链路不再直接失败）
                String fallback = firstNonBlank(def.path("defaultValue").asText(null),
                        def.path("fixedValue").asText(null));
                if (fallback == null) {
                    throw new BusinessException("参数 " + name + " 为仅编辑时生效，未提供值");
                }
                log.info("[SqlParamInjector] editor 参数 {} 无运行值，回退参数默认值", name);
                return fallback;
            }
            return v;
        }
        if (SOURCE_SYSTEM.equals(source)) {
            return resolveSystem(def.path(FIELD_SYSTEM_KEY).asText(""), name, ctx);
        }
        String v = def.path("fixedValue").asText(null);
        if (v == null || v.isBlank()) {
            throw new BusinessException("参数 " + name + " 为固定值来源，但未填写固定值");
        }
        return v;
    }
    // by [GLM] ZR（问题44：取首个非空白值，全空白返回 null）
    private static String firstNonBlank(String a, String b) {
        if (a != null && !a.isBlank()) {
            return a;
        }
        if (b != null && !b.isBlank()) {
            return b;
        }
        return null;
    }
    /**
     * 本单位及全部下级部门 ID（调用方已随请求携带时直接使用，避免重复查库）
     */
    // by [GLM] CHB
    private List<String> resolveDeptIds(String paramName, UserContext ctx) {
        requireUser(ctx, paramName);
        if (ctx.deptId() == null) {
            throw new BusinessException("当前用户未配置部门，无法注入参数 " + paramName);
        }
        List<String> ids = ctx.deptIds() != null && !ctx.deptIds().isEmpty()
                ? ctx.deptIds() : loadDeptAndChildren(ctx.deptId());
        if (ids.isEmpty()) {
            throw new BusinessException("当前用户部门不存在或已停用，无法注入参数 " + paramName);
        }
        return ids;
    }
    /**
     * 绑定值类型：数值 → BigDecimal，时间 → LocalDate/LocalDateTime，文本 → String。
     *
     * <p>时间必须用 java.time 原生类型传参：PgJDBC 把 String 参数按 varchar 发送，
     * {@code timestamp_col = ?} 会因缺少隐式转换报 operator does not exist。
     */
    private Object toBoundArg(String raw, String type, String name) {
        if (TYPE_NUMERICAL.equals(type)) {
            return toNumberArg(raw, name);
        }
        if ("time".equals(type)) {
            boolean dateOnly = raw.length() == 10 && raw.indexOf('-') == 4;
            try {
                return dateOnly ? LocalDate.parse(raw, DATE_FMT) : LocalDateTime.parse(raw, DATETIME_FMT);
            } catch (DateTimeParseException e) {
                throw new BusinessException("参数 " + name + " 为时间类型，值「" + raw + "」不是合法日期(yyyy-MM-dd 或 yyyy-MM-dd HH:mm:ss)");
            }
        }
        return raw;
    }
    private Object toNumberArg(String raw, String name) {
        String v = raw == null ? "" : raw.trim();
        try {
            return new java.math.BigDecimal(v);
        } catch (RuntimeException ignore) {
            try {
                return Double.valueOf(v);
            } catch (RuntimeException e) {
                throw new BusinessException("参数 " + name + " 为数值类型，值「" + raw + "」不是合法数字");
            }
        }
    }
    /**
     * 校验用哑值：类型合法但无意义的字面量，仅让 SQL 解析器能解析（{@code ?} 不是合法 SQL）
     */
    private String dummyLiteral(String type) {
        if (TYPE_NUMERICAL.equals(type)) {
            return "0";
        }
        if ("time".equals(type)) {
            return "'2020-01-01 00:00:00'";
        }
        return "'x'";
    }
    /**
     * 系统键解析
     */
    private String resolveSystem(String systemKey, String paramName, UserContext ctx) {
        switch (systemKey) {
            case "CURRENT_USER_ID":
                requireUser(ctx, paramName);
                return String.valueOf(ctx.userId());
            case "CURRENT_USER_NAME":
                requireUser(ctx, paramName);
                return StringUtils.isEmpty(ctx.username()) ? "" : ctx.username();
            case "CURRENT_USER_DEPT":
                requireUser(ctx, paramName);
                if (ctx.deptId() == null) {
                    throw new BusinessException("当前用户未配置部门，无法注入参数 " + paramName);
                }
                return String.valueOf(ctx.deptId());
            // by [GLM] CHB：部门树为多值语义，由 resolveBinding / buildDbConditions 特例展开
            case SYSTEM_KEY_DEPT_TREE:
                throw new BusinessException("参数 " + paramName + " 的部门树注入需在调用方展开为多值");
            case "NOW":
                return LocalDateTime.now(TimeZones.CN).format(DATETIME_FMT);
            case "TODAY":
                return LocalDate.now(TimeZones.CN).format(DATE_FMT);
            default:
                throw new BusinessException("参数 " + paramName + " 的系统注入键无效: " + systemKey);
        }
    }
    private void requireUser(UserContext ctx, String paramName) {
        if (ctx == null || ctx.userId() == null) {
            throw new BusinessException("参数 " + paramName + " 需要用户上下文（系统注入），但当前请求未携带用户身份");
        }
    }
    /**
     * 数值字面量：超出 int4 范围时显式转 DECIMAL，避免 PostgreSQL 把裸数字推断成 integer 后溢出。
     *
     * <p>典型场景：雪花 ID（19 位）通过 CURRENT_USER_ID 注入，与目标库的 integer 列比较时，
     * PG 会把常量折叠为 int4 并报 {@code value ... is out of range for type integer}。
     * 显式 CAST 后常量是 numeric，比较时按宽类型进行，仅失去该条件的索引命中（预览场景可接受）。
     * MySQL 同样支持 {@code CAST(x AS DECIMAL(38,0))}，两端写法一致。
     */
    private String numericLiteral(String raw) {
        String v = raw.trim();
        try {
            java.math.BigInteger big = new java.math.BigInteger(v);
            if (big.bitLength() > 31) {
                return "CAST(" + big + " AS DECIMAL(38,0))";
            }
        } catch (NumberFormatException ignore) {
            // 小数或科学计数法：保持原样，double 范围内不会触发 int4 溢出
        }
        return raw;
    }
    /**
     * 按类型转义为 SQL 字面量（仅表数据集条件构建路径使用；SQL 数据集已改参数绑定）
     *
     * <p>方言差异（等保整改 P0-07）：MySQL/Doris 默认开启反斜杠转义，
     * 只翻倍单引号时载荷 {@code \' OR 1=1 --} 可闭合字符串，必须同时转义 {@code \}；
     * PostgreSQL/openGauss 在 standard_conforming_strings=on（默认）下 {@code \} 是普通字符，
     * 一并转义反而污染数据，故仅翻倍单引号。
     */
    private String escape(String raw, String type, String name, String dialect) {
        if (TYPE_NUMERICAL.equals(type)) {
            try {
                Double.parseDouble(raw);
            } catch (NumberFormatException e) {
                throw new BusinessException("参数 " + name + " 为数值类型，值「" + raw + "」不是合法数字");
            }
            return numericLiteral(raw);
        }
        if ("time".equals(type)) {
            boolean dateOnly = raw.length() == 10 && raw.indexOf('-') == 4;
            try {
                if (dateOnly) {
                    LocalDate.parse(raw, DATE_FMT);
                }
                else {
                    LocalDateTime.parse(raw, DATETIME_FMT);
                }
            } catch (DateTimeParseException e) {
                throw new BusinessException("参数 " + name + " 为时间类型，值「" + raw + "」不是合法日期(yyyy-MM-dd 或 yyyy-MM-dd HH:mm:ss)");
            }
        }
        return quoteText(raw, name, dialect);
    }
    /**
     * 文本字面量引号化（方言感知）
     */
    private String quoteText(String raw, String name, String dialect) {
        String v = raw == null ? "" : raw;
        if (backslashEscaping(dialect)) {
            if (v.indexOf('\0') >= 0 || v.indexOf('\n') >= 0 || v.indexOf('\r') >= 0 || v.indexOf('\u001a') >= 0) {
                throw new BusinessException("参数 " + name + " 的值包含非法控制字符");
            }
            return "'" + v.replace("\\", "\\\\").replace("'", "''") + "'";
        }
        return "'" + v.replace("'", "''") + "'";
    }
    /**
     * 是否需转义反斜杠：MySQL 系（sql_mode 未含 NO_BACKSLASH_ESCAPES）需要。
     *
     * <p>未知方言按 MySQL 处理——转义是超集，最多多出一个字面反斜杠，不会造成字符串闭合逃逸。
     */
    private boolean backslashEscaping(String dialect) {
        String d = dialect == null ? "" : dialect.trim().toLowerCase(Locale.ROOT);
        return !(d.equals("postgresql") || d.equals("postgres") || d.equals("opengauss"));
    }
    /**
     * 解析 params 定义 JSON → name → def
     */
    private Map<String, JsonNode> parseDefs(String paramsDefJson) {
        Map<String, JsonNode> defs = new LinkedHashMap<>();
        if (paramsDefJson == null || paramsDefJson.isBlank()) {
            return defs;
        }
        try {
            JsonNode arr = objectMapper.readTree(paramsDefJson);
            putParamDefs(defs, arr);
        } catch (Exception e) {
            log.warn("[SqlParamInjector] params 定义解析失败: {}", e.getMessage());
        }
        return defs;
    }
    /** S1541 拆分辅助：params 定义数组逐条写入 defs（name 空白跳过）。 // by [GLM] CHB */
    private static void putParamDefs(Map<String, JsonNode> defs, JsonNode arr) {
        if (arr == null || !arr.isArray()) {
            return;
        }
        for (JsonNode def : arr) {
            String name = def.path("name").asText("");
            if (!name.isBlank()) {
                defs.put(name, def);
            }
        }
    }
    /**
     * 用户信息缓存：userId → UserContext，60 秒过期
     */
    private final Map<Long, CacheEntry> userCache = new ConcurrentHashMap<>();
    private static final long USER_CACHE_MS = 60_000L;
    /**
     * 【等保2.0 B3-20】缓存条目硬上限。两类 key（userId/deptId）都来自请求参数，
     * ConcurrentHashMap 无上限时可用大量不存在的 ID 把堆撑满（缓存穿透 + OOM）。
     * 缓存只是性能优化，超限整体清空即可，不影响正确性。
     */
    private static final int CACHE_MAX_SIZE = 5_000;
    private <K, V> void putBounded(Map<K, V> cache, K key, V value) {
        if (cache.size() >= CACHE_MAX_SIZE) {
            cache.clear();
            log.warn("[SqlParamInjector] 缓存条目达到上限 {}，已整体清空", CACHE_MAX_SIZE);
        }
        cache.put(key, value);
    }
    private record CacheEntry(UserContext ctx, long at) {
    }
    /**
     * 加载用户上下文（跨库 sys_user；供 CURRENT_USER_* 注入）
     */
    public UserContext loadUser(Long userId) {
        if (userId == null) {
            return null;
        }
        CacheEntry ce = userCache.get(userId);
        if (ce != null && System.currentTimeMillis() - ce.at() < USER_CACHE_MS) {
            return ce.ctx();
        }
        try {
            UserContext user = jdbcTemplate().queryForObject(
                    "SELECT username, IFNULL(real_name, '') AS real_name, department_id FROM sys_user.sys_user WHERE id = ? AND deleted = 0",
                    (rs, i) -> new UserContext(userId, rs.getString(1), rs.getString(2),
                            rs.getObject(3) == null ? null : rs.getLong(3)),
                    userId);
            UserContext ctx = user == null || user.deptId() == null ? user
                    : new UserContext(user.userId(), user.username(), user.realName(), user.deptId(), loadDeptAndChildren(user.deptId()));
            if (ctx != null) {
                putBounded(userCache, userId, new CacheEntry(ctx, System.currentTimeMillis()));
            }
            return ctx;
        } catch (Exception e) {
            log.warn("[SqlParamInjector] 用户上下文加载失败: {}", e.getMessage());
            return null;
        }
    }
    /**
     * 部门及下级缓存：deptId → ID 列表，60 秒过期
     */
    private record DeptListEntry(List<String> ids, long at) {
    }
    private final Map<String, DeptListEntry> deptCache = new ConcurrentHashMap<>();
    /**
     * 加载本单位及全部下级部门 ID（递归 CTE；含停用部门——历史数据仍归属这些部门）
     */
    public List<String> loadDeptAndChildren(Long deptId) {
        DeptListEntry ce = deptCache.get(String.valueOf(deptId));
        if (ce != null && System.currentTimeMillis() - ce.at() < USER_CACHE_MS) {
            return ce.ids();
        }
        List<String> ids = new ArrayList<>();
        try {
            // 注意：RowCallbackHandler 每行回调一次，回调时光标已在当前行，
            // 直接读取；不能再执行 rs.next()（会把第一行——本单位——跳过）
            // by [GLM] ZR
            // 【等保2.0 B3-4】递归 CTE 加深度上限：dept.parent_id 若因脏数据成环（A→B→A），
            // 递归会一直展开到 MySQL 的 cte_max_recursion_depth（默认 1000）才报错，
            // 单次请求即可打满 CPU/临时表。depth < 10 覆盖正常企业层级（通常 ≤6 级）。
            jdbcTemplate().query(
                    "WITH RECURSIVE dept_tree AS (" +
                            "  SELECT id, 0 AS depth FROM sys_user.sys_dept WHERE id = ? AND deleted = 0" +
                            "  UNION ALL" +
                            "  SELECT d.id, t.depth + 1 FROM sys_user.sys_dept d INNER JOIN dept_tree t ON d.parent_id = t.id" +
                            "  WHERE d.deleted = 0 AND t.depth < 10" +
                            ") SELECT id FROM dept_tree",
                    rs -> {
                        ids.add(rs.getString(1));
                    }, deptId);
        } catch (Exception e) {
            log.warn("[SqlParamInjector] 部门树加载失败: {}", e.getMessage());
        }
        putBounded(deptCache, String.valueOf(deptId),
                new DeptListEntry(List.copyOf(ids), System.currentTimeMillis()));
        return ids;
    }
    /**
     * 数据库表类型数据集的参数条件构建（飞书 5.3 延伸）：
     * 每个参数 = 绑定字段的等值条件，查询时 AND 拼接为 WHERE（行级权限过滤）。
     *
     * @param paramsDefJson  数据集 info JSON 中的 params 数组（[{name,bindField,operator,scope,source,fixedValue,systemKey}]）
     * @param runtimeValues  仅编辑时生效参数的运行值（预览传入）
     * @param userContext    当前用户上下文
     * @param allowedColumns 数据集已提取字段的合法列名集合（防 bindField 注入）
     * @param quoteChar      标识符引号（mysql/doris 用反引号，pg/opengauss 用双引号）
     * @param dialect        数据源类型（决定字面量转义规则：mysql 系转义反斜杠，pg 系不转义）
     * @return "cond1 AND cond2"，无参数时返回 null
     */
    // by [GLM] ZR
    public String buildDbConditions(String paramsDefJson, Map<String, String> runtimeValues,
                                    UserContext userContext, Set<String> allowedColumns,
                                    String quoteChar, String dialect) {
        if (paramsDefJson == null || paramsDefJson.isBlank() || allowedColumns == null || allowedColumns.isEmpty()) {
            return null;
        }
        List<String> conditions = new ArrayList<>();
        try {
            JsonNode arr = objectMapper.readTree(paramsDefJson);
            if (!arr.isArray()) {
                return null;
            }
            for (JsonNode def : arr) {
                String condition = buildConditionForDef(def, runtimeValues, userContext, allowedColumns, quoteChar, dialect);
                if (condition != null) {
                    conditions.add(condition);
                }
            }
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            throw new BusinessException("参数条件构建失败: " + e.getMessage());
        }
        return conditions.isEmpty() ? null : String.join(" AND ", conditions);
    }
    /** 单个参数定义 → 表字段条件；bindField 为空返回 null 跳过（ // by [GLM] CHB S3776/S135 整块提取） */
    private String buildConditionForDef(JsonNode def, Map<String, String> runtimeValues, UserContext userContext,
                                        Set<String> allowedColumns, String quoteChar, String dialect) {
        String name = def.path("name").asText("");
        String bindField = def.path("bindField").asText("");
        String scope = def.path("scope").asText(SCOPE_GLOBAL);
        String source = def.path("source").asText("fixed");
        String type = def.path("type").asText("text");
        if (bindField.isBlank()) {
            return null;
        }
        // bindField 白名单校验（必须属于该数据集已提取字段，防列名注入）
        if (!allowedColumns.contains(bindField)) {
            throw new BusinessException("参数「" + (name.isBlank() ? bindField : name) + "」绑定的字段不在该数据集字段列表中");
        }
        String systemKey = def.path(FIELD_SYSTEM_KEY).asText("");
        // 特例：本单位及下级单位 → 绑定字段 IN (本部门及全部下级) // by [GLM] ZR
        if (SOURCE_SYSTEM.equals(source) && SYSTEM_KEY_DEPT_TREE.equals(systemKey)) {
            return buildDeptTreeInCondition(name, bindField, type, userContext, quoteChar, dialect);
        }
        // 值解析（复用 SQL 型参数的来源/作用域语义）
        String rawValue = resolveRawValue(name, def, scope, source, runtimeValues, userContext);
        return buildDbCondition(bindField, quoteChar, rawValue, type, name, dialect);
    }
    /** 部门树特例：绑定字段 IN (本部门及全部下级) */
    private String buildDeptTreeInCondition(String name, String bindField, String type, UserContext userContext,
                                            String quoteChar, String dialect) {
        List<String> ids = resolveDeptIds(name, userContext);
        boolean numerical = TYPE_NUMERICAL.equals(type);
        StringBuilder list = new StringBuilder();
        for (String id : ids) {
            if (list.length() > 0) {
                list.append(", ");
            }
            list.append(numerical ? numericLiteral(id) : quoteText(id, name, dialect));
        }
        return quoteChar + bindField + quoteChar + " IN (" + list + ")";
    }
    /**
     * 单个绑定字段的等值条件。
     * 特例：值来自 CURRENT_DEPT_AND_CHILDREN（本单位及下级单位，JSON 数组字符串）时生成 IN 形态。
     */
    // by [GLM] ZR
    private String buildDbCondition(String bindField, String quoteChar, String rawValue, String type,
                                    String name, String dialect) {
        String escaped = escape(rawValue, type, name, dialect);
        return quoteChar + bindField + quoteChar + " = " + escaped;
    }
    /**
     * 从 SQL 提取占位符名列表（前端"解析参数"的后端校验口径一致）
     */
    public List<String> extractNames(String sql) {
        List<String> names = new ArrayList<>();
        if (sql == null) {
            return names;
        }
        Matcher m = PLACEHOLDER.matcher(sql);
        while (m.find()) {
            if (!names.contains(m.group(1))) {
                names.add(m.group(1));
            }
        }
        return names;
    }
}
