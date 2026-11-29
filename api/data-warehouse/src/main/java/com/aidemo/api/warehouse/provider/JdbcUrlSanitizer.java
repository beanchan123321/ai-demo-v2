// by [GLM] ZR
// by [GLM] CHB - Sonar S3776/S1854/S1481：assertHostAllowed 的 IPv4 段提取为独立方法、删未使用 lower 局部变量
package com.aidemo.api.warehouse.provider;
import com.aidemo.common.exception.BusinessException;
import java.util.Set;
import java.util.regex.Pattern;
/**
 * JDBC 连接串安全构造器（等保 2.0 越权/注入整改）。
 *
 * <p>数据源的 host/port/database/jdbcUrl 均来自用户可编辑配置，直接拼 URL 存在两类风险：
 * ① database/charset 夹带 {@code ?}&{@code &}/{@code /} 改写连接参数；② jdbc 直连模式指向
 * 任意主机并附加恶意驱动参数（如 allowLoadLocalInfile/autoDeserialize）。统一在此校验后拼装。
 */
public final class JdbcUrlSanitizer {
    private JdbcUrlSanitizer() {
    }
    /** 数据库名/charset：标识符白名单 */
    private static final Pattern IDENTIFIER = Pattern.compile("^[A-Za-z0-9_$]{1,64}$");
    /**
     * 对外错误文案只展示中文字段名，不回显内部配置键（host/database/jdbcUrl 等）；
     * 未知键统一显示“配置项”，避免把内部字段名暴露给最终用户。
     */
    private static String fieldLabel(String field) {
        if (field == null) {
            return "配置项";
        }
        return switch (field) {
            case "host" -> "主机地址";
            case "port" -> "端口";
            case "database" -> "数据库名";
            case "charset" -> "字符集";
            case "schema" -> "模式名称";
            case "jdbcUrl" -> "JDBC 连接地址";
            case "sslMode" -> "SSL 模式";
            default -> "配置项";
        };
    }
    /** host：主机名或 IPv4/IPv6（禁 @ , / ? 空格等 URL 元字符） */
    private static final Pattern HOST = Pattern.compile("^[A-Za-z0-9.\\-_:\\[\\]]{1,253}$");
    /** MySQL JDBC URL 禁用的高危驱动参数（任意文件读取/反序列化 RCE） */
    private static final Set<String> FORBIDDEN_MYSQL_PARAMS = Set.of(
            "allowloadlocalinfile", "allowurlinlocalinfile", "autodeserialize",
            "maxallowedpacket", "statementinterceptors", "queryinterceptors");
    private static final Pattern JDBC_MYSQL_PREFIX = Pattern.compile("^jdbc:mysql://[A-Za-z0-9.\\-_:\\[\\]]{1,253}:\\d{1,5}/[A-Za-z0-9_$]{1,64}\\?.*$");
    private static final Pattern JDBC_PG_PREFIX = Pattern.compile("^jdbc:postgresql://[A-Za-z0-9.\\-_:\\[\\]]{1,253}:\\d{1,5}/[A-Za-z0-9_$]{1,64}\\?.*$");
    public static String requireIdentifier(String value, String field) {
        if (value == null || !IDENTIFIER.matcher(value).matches()) {
            throw new BusinessException("数据源配置非法：" + fieldLabel(field)
                    + "仅允许字母、数字、下划线（_）和美元符（$），长度不超过 64 个字符");
        }
        return value;
    }
    public static String requireHost(String value, String field) {
        if (value == null || !HOST.matcher(value).matches()) {
            throw new BusinessException("数据源配置非法：" + fieldLabel(field) + "不是合法的主机名或 IP 地址");
        }
        assertHostAllowed(value, field);
        return value;
    }
    /** 校验用户提供的 jdbc 直连 URL：仅允许 mysql/postgresql 前缀 + 主机形结构，参数键不在禁用清单 */
    public static String sanitizeJdbcUrl(String jdbcUrl) {
        if (jdbcUrl == null || jdbcUrl.isBlank()) {
            throw new BusinessException("直连模式未配置 JDBC 连接地址");
        }
        boolean mysql = JDBC_MYSQL_PREFIX.matcher(jdbcUrl).matches();
        boolean pg = JDBC_PG_PREFIX.matcher(jdbcUrl).matches();
        if (!mysql && !pg) {
            throw new BusinessException("JDBC 连接地址仅支持 jdbc:mysql:// 或 jdbc:postgresql:// 形式的主机连接串");
        }
        int q = jdbcUrl.indexOf('?');
        String query = q >= 0 ? jdbcUrl.substring(q + 1) : "";
        for (String pair : query.split("&")) {
            String key = pair.contains("=") ? pair.substring(0, pair.indexOf('=')) : pair;
            if (FORBIDDEN_MYSQL_PARAMS.contains(key.toLowerCase())) {
                throw new BusinessException("JDBC 连接地址包含禁用的驱动参数：" + key);
            }
        }
        java.util.regex.Matcher hostMatcher = java.util.regex.Pattern
                .compile("^jdbc:(?:mysql|postgresql)://(\\[[^\\]]+\\]|[^:/?]+):(\\d{1,5})/")
                .matcher(jdbcUrl);
        if (hostMatcher.find()) {
            assertHostAllowed(hostMatcher.group(1), "jdbcUrl");
        }
        return jdbcUrl;
    }
    /**
     * MySQL 直连 URL 兜底超时（单位毫秒）：URL 未显式配置 connectTimeout/socketTimeout 时补齐。
     * 用户直连串可能不带超时参数，源库不可达或半开连接会让调用线程无限挂起，进而占满线程池。
     * // by [GLM] CHB 压测 P0：直连模式超时兜底
     */
    public static String withMysqlTimeoutDefaults(String jdbcUrl, int connectTimeoutMs, int socketTimeoutMs) {
        return withTimeoutDefaults(jdbcUrl,
                "connectTimeout", String.valueOf(connectTimeoutMs),
                "socketTimeout", String.valueOf(socketTimeoutMs));
    }
    /** PostgreSQL 直连 URL 兜底超时（单位秒，PG JDBC 协议如此） */
    public static String withPostgresTimeoutDefaults(String jdbcUrl, int connectTimeoutSec, int socketTimeoutSec) {
        return withTimeoutDefaults(jdbcUrl,
                "connectTimeout", String.valueOf(connectTimeoutSec),
                "socketTimeout", String.valueOf(socketTimeoutSec));
    }
    private static String withTimeoutDefaults(String jdbcUrl, String key1, String val1, String key2, String val2) {
        if (jdbcUrl == null || jdbcUrl.isBlank()) {
            return jdbcUrl;
        }
        String lower = jdbcUrl.toLowerCase();
        StringBuilder sb = new StringBuilder(jdbcUrl);
        boolean hasConnect = lower.contains(key1.toLowerCase() + "=");
        boolean hasSocket = lower.contains(key2.toLowerCase() + "=");
        if (!hasConnect) {
            sb.append(sb.indexOf("?") >= 0 ? '&' : '?').append(key1).append('=').append(val1);
        }
        if (!hasSocket) {
            sb.append(sb.indexOf("?") >= 0 ? '&' : '?').append(key2).append('=').append(val2);
        }
        return sb.toString();
    }
    /** 云元数据主机名/保留名：任何业务数据源都不应指向 */
    private static final Set<String> BLOCKED_HOSTS = Set.of(
            "localhost", "metadata", "metadata.google.internal", "instance-data");
    private static final Pattern IPV4 = Pattern.compile("^(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})\\.(\\d{1,3})$");
    private static final Pattern IPV6 = Pattern.compile("^[0-9a-f:]{2,45}$");
    /**
     * 【等保2.0】SSRF 防护：拒绝回环、链路本地、云元数据地址；
     * 内网段默认拒绝，确需连接内网数据源时通过环境变量 DATASOURCE_INTERNAL_WHITELIST 显式放行。
     */
    static void assertHostAllowed(String host, String field) {
        String h = normalizeHost(host);
        if (isBlockedSpecialHost(h)) {
            throw new BusinessException("数据源配置非法：" + fieldLabel(field) + "不允许指向本机或云元数据地址");
        }
        if (IPV4.matcher(h).matches()) {
            assertIpv4Allowed(h, field);
            return;
        }
        if (isBlockedIpv6(h)) {
            throw new BusinessException("数据源配置非法：" + fieldLabel(field)
                    + "不允许指向 IPv6 内网或链路本地地址");
        }
    }

    /** 主机名归一化：去空白、小写、剥 IPv6 方括号 // by [GLM] CHB S1541/S1067 拆分 */
    private static String normalizeHost(String host) {
        String h = host == null ? "" : host.trim().toLowerCase();
        if (h.startsWith("[") && h.endsWith("]")) {
            h = h.substring(1, h.length() - 1);
        }
        return h;
    }

    /** 回环/全零/云元数据等特殊地址（含 IPv6 ::1 与 ::） */
    private static boolean isBlockedSpecialHost(String h) {
        if (h.isEmpty() || BLOCKED_HOSTS.contains(h)) {
            return true;
        }
        return "0.0.0.0".equals(h) || "::1".equals(h) || "::".equals(h);
    }

    /** IPv6 内网/链路本地地址判定（白名单放行） */
    private static boolean isBlockedIpv6(String h) {
        if (!IPV6.matcher(h).matches()) {
            return false;
        }
        boolean internal = h.startsWith("fe80") || h.startsWith("fc") || h.startsWith("fd");
        return internal && !isWhitelisted(h);
    }

    /** IPv4 段校验：八位组合法性、回环/链路本地/CGNAT 永拒、内网段白名单放行 // by [GLM] CHB S3776/S1541 拆分 */
    private static void assertIpv4Allowed(String h, String field) {
        String[] parts = h.split("\\.");
        int a = Integer.parseInt(parts[0]);
        int b = Integer.parseInt(parts[1]);
        int c = Integer.parseInt(parts[2]);
        int d = Integer.parseInt(parts[3]);
        assertOctetsValid(a, b, c, d, field);
        assertNotReservedIpv4(a, b, field);
        assertPrivateIpv4Allowed(a, b, h, field);
    }

    /** 八位组合法性：0-255 */
    private static void assertOctetsValid(int a, int b, int c, int d, String field) {
        if (a > 255 || b > 255 || c > 255 || d > 255) {
            throw new BusinessException("数据源配置非法：" + fieldLabel(field) + "不是合法的 IPv4 地址");
        }
    }

    /** 回环/链路本地/CGNAT 永不放行（原实现先判白名单可被 127.0.0.1 绕过，安全回归修复后保持永拒语义） */
    private static void assertNotReservedIpv4(int a, int b, String field) {
        boolean loopback = a == 127 || a == 0;
        boolean linkLocal = a == 169 && b == 254;
        boolean cgnat = a == 100 && b >= 64 && b <= 127;
        if (loopback || linkLocal || cgnat) {
            throw new BusinessException("数据源配置非法：" + fieldLabel(field)
                    + "不允许指向回环、链路本地或 CGNAT 地址");
        }
    }

    /** 内网段默认拒绝，白名单显式放行 */
    private static void assertPrivateIpv4Allowed(int a, int b, String h, String field) {
        boolean isPrivate = a == 10 || isPrivate172(a, b) || isPrivate192(a, b);
        if (isPrivate && !isWhitelisted(h)) {
            throw new BusinessException("数据源配置非法：" + fieldLabel(field) + "指向内网地址 " + h
                    + "，如需连接请联系管理员加入内网白名单");
        }
    }

    /** 172.16.0.0/12 私网段 */
    private static boolean isPrivate172(int a, int b) {
        return a == 172 && b >= 16 && b <= 31;
    }

    /** 192.168.0.0/16 私网段 */
    private static boolean isPrivate192(int a, int b) {
        return a == 192 && b == 168;
    }
    /**
     * 内网白名单（Nacos 配置 {@code warehouse.datasource.internal-whitelist}，支持热更新）。
     * 逗号分隔，支持三种写法：精确主机（192.168.1.29）、网段前缀（192.168.1.）、通配（192.168.1.*）。
     * 由 DatasourceWhitelistConfig 在启动与配置变更时写入；环境变量作为兜底，便于无 Nacos 场景。
     */
    private static volatile String whitelist =
            System.getenv().getOrDefault("DATASOURCE_INTERNAL_WHITELIST", "");
    /** 供配置绑定组件调用；支持 Nacos 热更新后即时生效 */
    public static void setWhitelist(String value) {
        whitelist = value == null ? "" : value.trim();
    }
    public static String getWhitelist() {
        return whitelist;
    }
    /**
     * 判断某个主机（域名或 IP）是否命中内网白名单。
     * 供 JDBC 与 API 数据源共用同一份 {@code warehouse.datasource.internal-whitelist}；
     * JDBC 侧用配置里的 host 判断，API 侧同时用配置 host 与 DNS 解析出的 IP 判断（防 DNS 重绑定）。
     */
    public static boolean isWhitelistedHost(String host) {
        if (host == null || host.isBlank()) {
            return false;
        }
        String h = host.trim().toLowerCase(java.util.Locale.ROOT);
        if (h.startsWith("[") && h.endsWith("]")) {
            h = h.substring(1, h.length() - 1);
        }
        return isWhitelisted(h);
    }
    private static boolean isWhitelisted(String host) {
        String cfg = whitelist;
        if (cfg == null || cfg.isBlank()) {
            return false;
        }
        for (String item : cfg.split(",")) {
            String allow = item.trim().toLowerCase();
            if (allow.isEmpty()) {
                continue;
            }
            if (allow.equals(host) || host.startsWith(allow)) {
                return true;
            }
            // 通配写法：192.168.1.* 等价于前缀 192.168.1.
            if (allow.contains("*")) {
                String prefix = allow.substring(0, allow.indexOf('*'));
                if (host.startsWith(prefix)) {
                    return true;
                }
            }
        }
        return false;
    }
}
