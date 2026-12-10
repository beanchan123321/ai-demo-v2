package com.aidemo.common.config;

import lombok.AccessLevel;
import lombok.Data;
import lombok.Setter;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.List;

/**
 * 安全配置属性 - 从环境变量直接读取 JWT 和 SM4 配置
 * 【等保 2.0】生产环境必须通过环境变量注入真实密钥！
 *
 * 密钥字段（jwt.secret / sm4Key）不提供 setter：防止 Nacos 等配置源中的
 * 公开占位密钥在 @ConfigurationProperties 绑定阶段覆盖环境变量注入的真实值
 * （曾发现 nacos-common.yaml 的占位 jwt.secret 会静默覆盖 JWT_SECRET）。
 * 密钥只能来自环境变量；其余开关类属性仍可通过 Nacos 绑定（改后需重启生效）。
 */
// S9438 局部抑制：@Data 生成 setter 供 Spring @ConfigurationProperties 绑定（开关类属性需可写），
// 字段在构造后仍会被赋值，加 final 会破坏属性绑定；Sonar 未识别 Lombok 生成方法。
@SuppressWarnings("java:S9438")
@Data
@Slf4j
// ignoreInvalidFields：jwt.secret / sm4Key 刻意不提供 setter（防 Nacos 占位密钥覆盖环境变量），
// 绑定器遇到无 setter 字段需跳过而非抛异常，否则 Nacos 推送的占位 jwt.secret 会让服务启动失败。
@ConfigurationProperties(prefix = "aidemo.security", ignoreInvalidFields = true)
public class SecurityProperties implements InitializingBean {

    /** 本地开发占位密钥标记（devMode 判定与告警共用；出现即说明未注入真实环境变量） */
    private static final String PLACEHOLDER_DEV_ONLY = "DEV_ONLY";
    private static final String PLACEHOLDER_CHANGE_ME = "CHANGE_ME";
    /** 默认 JWT 过期时间（24 小时，毫秒） */
    private static final long DEFAULT_JWT_EXPIRATION_MS = 86_400_000L;

    private JwtProperties jwt;
    @Setter(AccessLevel.NONE)
    private String sm4Key;
    /** Explicit control for requiring SM4 on eligible request bodies. */
    private Boolean requireSm4Encryption = false;
    /**
     * 下行（响应）SM4 加密开关：开启后网关把 /api/** 的 JSON 响应加密为
     * Base64(ivHex+cipherHex) 并附带 X-Encrypt-Type: SM4+BASE64 响应头，
     * 前端按该头解密；SSE(text/event-stream)/二进制/空体响应不加密。
     * Nacos aidemo.security.sm4-response-encryption 配置，默认关闭；
     * 实测 Nacos 运行期修改不会 rebind 本类，改开关需重启网关。
     */
    private Boolean sm4ResponseEncryption = false;
    /**
     * 下行加密的响应体大小阈值（字节）：超过该大小的 JSON 响应跳过加密、明文透传。
     * SM4 加密需在网关堆内缓冲全量响应，经 hex + Base64 后峰值占用约为明文的 9 倍，
     * dashboard 并发大响应会打爆网关堆（2026-10-23 实测 -Xmx768m 被打穿 2 次）；
     * 大响应明文透传后前端拦截器按 X-Encrypt-Type 头自适应，无需前端改动。
     * 默认 64MB：dataset/list pageSize=1000 的 JSON 响应 >256KB，低于此阈值会触发
     * DataBufferLimitException 中断路径（chunked 响应无 Content-Length 预判）导致前端收到"系统繁忙"。
     * 默认 64MB 与 Nacos 生产配置对齐，消除环境差异依赖。
     */
    private long sm4ResponseEncryptMaxBytes = 64L * 1024 * 1024;
    /**
     * 下行加密豁免路径前缀：命中前缀的响应明文透传（不设 X-Encrypt-Type 头）。
     * 默认豁免数据集发布 API 的外部调用端点——外部消费方无 SM4 密钥，密文对其无意义。
     * Nacos aidemo.security.sm4-response-encrypt-exclude-paths 可覆盖；改后需重启网关。
     * 数据集发布 API 的外部调用端点豁免加密。
     * 默认值不带尾斜杠：若写成 open/，startsWith 匹配放行的是 /open/**，
     *     匹配放行的是 /open/**，而 /open 本身（POST 调用端点）不命中，外部消费方会收到
     *     无法解密的 SM4 密文。依据：传输加密域（SM4 下行豁免清单必须覆盖端点本体）。
     */
    private List<String> sm4ResponseEncryptExcludePaths =
            List.of("/api/warehouse/publish-api/open");
    /**
     * SM4 报文完整性认证（Encrypt-then-MAC，HMAC-SM3）开关：
     * true 时上行密文必须携带 64 字符 MAC（解密前校验，篡改即拒），下行密文自动附带 MAC；
     * false 回退无 MAC 老格式（应急回退用，需前端同步 VITE_SM4_HMAC=false 重建）。
     * MAC 密钥由 SM4 主密钥派生（SM3(key+"aidemo-sm4-mac")），无需新增密钥。
     * 改后需重启网关（@ConfigurationProperties 不随 Nacos 热刷新）。
     */
    private Boolean requireSm4Mac = false;
    /**
     * SM4 防重放开关：开启后强制校验 X-Request-Timestamp（±300s）与 X-Request-Nonce（Redis 一次性去重）；
     * 默认 false 以兼容未升级客户端，但只要请求携带了上述防重放头即始终校验。
     */
    private Boolean requireSm4ReplayProtection = false;
    /**
     * SM4 强制加密白名单路径，由 Nacos aidemo.security.sm4-whitelist-paths 配置，代码内置默认值兜底。
     * 登录/注册路径不得加入白名单：请求体携带账号密码，必须与其他写请求一样加密
     * （前端 sm4.js 的 AUTH_PATHS 白名单需与此保持同步）。
     * 【等保2.0 B3-26】/v3/api-docs、/swagger-ui 已从白名单移除：生产已关闭 springdoc，
     * 保留豁免只会让这两个路径成为无需加密的探测面。
     */
    private List<String> sm4WhitelistPaths = List.of(
            "/api/admin/user/logout",
            "/api/auth/refresh",
            "/api/auth/health",
            "/api/auth/check",
            "/favicon.ico");
    private Boolean devMode;

    /**
     * 【等保2.0 三级】密码有效期（天）：上次改密时间超过该天数后登录将被强制修改密码。
     * 0 = 不启用。等保三级身份鉴别要求定期更换口令，默认 90 天。
     */
    private long passwordMaxAgeDays = 90;

    /**
     * 【等保2.0】登录图形验证码开关（默认开启）：账号锁定之上叠加一次性验证码防自动化爆破。
     * Nacos aidemo.security.captcha-enabled 配置（改后需重启 admin-api）。
     */
    private Boolean captchaEnabled = true;

    private static String cachedJwtSecret;
    private static String cachedSm4Key;
    private static Boolean cachedDevMode = false;

    static {
        // 静态块执行，确保在类加载时就读取环境变量
        try {
            cachedJwtSecret = System.getenv("JWT_SECRET");
            cachedSm4Key = System.getenv("SM4_KEY");
            
            log.info("=== SecurityProperties.StaticBlock === JWT_SECRET={}, SM4_KEY={}", 
                     cachedJwtSecret != null ? "SET" : "NOT FOUND",
                     cachedSm4Key != null ? "SET" : "NOT FOUND");
            
            validateSecrets();
            cachedDevMode = isDevMode();
            
            log.info("=== SecurityProperties.StaticBlock.Finished DevMode={} ===", cachedDevMode);
        } catch (Exception e) {
            log.error("SecurityProperties Static block failed: {}", e.getMessage(), e);
            throw (RuntimeException) e;
        }
    }

    public SecurityProperties() {
        log.info("SecurityProperties.constructor called");

        // 构建 JwtProperties 对象（直接字段赋值，不走 setter）
        this.jwt = new JwtProperties();
        this.jwt.secret = cachedJwtSecret;
        this.jwt.setExpirationMs(DEFAULT_JWT_EXPIRATION_MS);

        this.sm4Key = cachedSm4Key;
        this.devMode = cachedDevMode;
    }

    /**
     * 绑定完成后对最终生效值做兜底校验：确保密钥非空且不是仓库公开的占位值。
     */
    @Override
    public void afterPropertiesSet() {
        String secret = this.jwt.getSecret();
        if (secret == null || secret.isBlank()) {
            throw new IllegalStateException(
                "【安全配置错误】JWT 密钥未配置！必须通过环境变量 JWT_SECRET 注入密钥");
        }
        if (isPlaceholderSecret(secret)) {
            throw new IllegalStateException(
                "【安全配置错误】JWT 密钥是公开占位值（your-jwt-secret-key...），禁止使用！"
                + "必须通过环境变量 JWT_SECRET 注入真实密钥");
        }
        if (this.sm4Key == null || this.sm4Key.isBlank()) {
            throw new IllegalStateException(
                "【安全配置错误】SM4 密钥未配置！必须通过环境变量 SM4_KEY 注入密钥");
        }
        log.info("SecurityProperties 绑定完成，密钥最终值校验通过：JWT_LEN={}, SM4_LEN={}",
                 secret.length(), this.sm4Key.length());
    }

    /**
     * 仅识别仓库/文档中公开出现过的占位密钥（这类密钥人人可见，等于没有密钥）。
     * DEV_ONLY / CHANGE_ME 是本地开发显式声明的占位（devMode 依据），沿用静态块的告警放行策略，不在此拒绝。
     */
    private static boolean isPlaceholderSecret(String secret) {
        return secret.contains("your-jwt-secret-key");
    }

    public String getSm4() {
        return sm4Key;
    }

    private static void validateSecrets() {
        if (cachedJwtSecret == null || cachedJwtSecret.isBlank()) {
            log.error("=== SecurityProperties.validateSecrets.JWT_SECRET=NULL/EMPTY ===");
            throw new IllegalStateException(
                "【安全配置错误】JWT 密钥未配置！必须通过环境变量 JWT_SECRET 注入密钥");
        }
        if (cachedJwtSecret.contains(PLACEHOLDER_DEV_ONLY) || cachedJwtSecret.contains(PLACEHOLDER_CHANGE_ME)) {
            log.error("╔════════════════════════════════════════════════════════════════╗");
            log.error("║ [安全错误] JWT 密钥使用的是开发占位值，禁止在生产环境使用！    ║");
            log.error("╚════════════════════════════════════════════════════════════════╝");
        }

        if (cachedSm4Key == null || cachedSm4Key.isBlank()) {
            log.error("=== SecurityProperties.validateSecrets.SM4_KEY=NULL/EMPTY ===");
            throw new IllegalStateException(
                "【安全配置错误】SM4 密钥未配置！必须通过环境变量 SM4_KEY 注入密钥");
        }
        if (cachedSm4Key.contains(PLACEHOLDER_DEV_ONLY) || cachedSm4Key.contains(PLACEHOLDER_CHANGE_ME)) {
            log.error("╔════════════════════════════════════════════════════════════════╗");
            log.error("║ [安全错误] SM4 密钥使用的是开发占位值，禁止在生产环境使用！    ║");
            log.error("╚════════════════════════════════════════════════════════════════╝");
        }

        log.info("=== SecurityProperties.validateSecrets.SUCCESS === JWT_LEN={}, SM4_LEN={}", 
                 cachedJwtSecret.length(), cachedSm4Key.length());
    }

    private static boolean isDevMode() {
        boolean jwtPlaceholder = cachedJwtSecret != null
                && (cachedJwtSecret.contains(PLACEHOLDER_DEV_ONLY)
                    || cachedJwtSecret.contains(PLACEHOLDER_CHANGE_ME));
        boolean sm4Placeholder = cachedSm4Key != null
                && (cachedSm4Key.contains(PLACEHOLDER_DEV_ONLY)
                    || cachedSm4Key.contains(PLACEHOLDER_CHANGE_ME));
        return (jwtPlaceholder || sm4Placeholder);
    }

    /**
     * JWT 配置内部类（secret 不提供 setter，杜绝配置源覆盖环境变量密钥）
     */
    @SuppressWarnings("java:S9438")
    @Data
    public static class JwtProperties {
        @Setter(AccessLevel.NONE)
        private String secret;
        private Long expirationMs;
    }
}
