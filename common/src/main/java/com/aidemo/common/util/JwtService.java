package com.aidemo.common.util;

import com.aidemo.common.config.SecurityProperties;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.ExpiredJwtException;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * JWT 服务 - 从 Nacos 配置读取密钥，生成和验证 JSON Web Token
 */
@Slf4j
@Component
// S2143（INFO，Sonar 侧标记 Accepted）：jjwt 0.13 的 issuedAt/expiration 入参固定为 java.util.Date
// （框架 API 约束，无 java.time 重载），本类内部时间计算已全部使用 Instant，仅在传给 jjwt 时转换为 Date
public class JwtService {

    /** JWT claim 键名（签发与解析两端必须一致） */
    private static final String CLAIM_USER_ID = "userId";
    private static final String CLAIM_USERNAME = "username";

    /** HMAC 位长换算（位 = 字节 × 8） */
    private static final int BITS_PER_BYTE = 8;
    /** JWT 原始密钥最小长度（字符）：低于该长度拒绝派生签名密钥 */
    private static final int SECRET_MIN_LENGTH = 32;
    /** 数据集上下文令牌 TTL 上限（毫秒），不受全局 JWT 过期时间影响 */
    private static final long DATASET_CONTEXT_TTL_MS = 300_000L;

    private final SecurityProperties securityProperties;
    private final SecretKey key;

    public JwtService(SecurityProperties securityProperties) {
        this.securityProperties = securityProperties;
        String secret = securityProperties.getJwt().getSecret();
        this.key = buildSigningKey(secret);
        log.info("JwtService 初始化完成，密钥长度: {} bits", key.getEncoded().length * BITS_PER_BYTE);
    }

    /**
     * 将配置密钥稳定派生为满足 HS512 要求的 64 字节签名密钥。
     * 生成与校验使用同一派生规则，避免原始密钥长度不足导致 Token 无法校验。
     */
    private SecretKey buildSigningKey(String secret) {
        if (secret == null || secret.isBlank()) {
            throw new IllegalStateException("JWT 密钥不能为空");
        }
        if (secret.length() < SECRET_MIN_LENGTH) {
            // 拒绝弱密钥：SHA-512 派生虽能让任意长度密钥可用，但过短密钥熵不足，
            // 可被暴力穷举，伪造任意用户 Token。要求原始密钥至少 32 字符。
            throw new IllegalStateException(
                "JWT 密钥强度不足（当前 " + secret.length() + " 字符），至少需要 "
                + SECRET_MIN_LENGTH + " 字符的随机密钥，"
                + "请更换环境变量 JWT_SECRET");
        }
        try {
            byte[] digest = MessageDigest.getInstance("SHA-512")
                    .digest(secret.getBytes(StandardCharsets.UTF_8));
            return Keys.hmacShaKeyFor(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-512 算法不可用", e);
        }
    }

    /**
     * 生成 JWT token
     */
    public String generateToken(final Long userId, final String username) {
        Map<String, Object> claims = new HashMap<>();
        claims.put(CLAIM_USER_ID, userId);
        claims.put(CLAIM_USERNAME, username);

        Instant now = Instant.now();
        Instant expiration = now.plusMillis(securityProperties.getJwt().getExpirationMs());
        return Jwts.builder()
                .claims(claims)
                .subject(String.valueOf(userId))
                .issuedAt(Date.from(now)) // NOSONAR S2143 jjwt 签发 API 入参为 java.util.Date（框架约束），时间为 Instant 计算
                .expiration(Date.from(expiration))
                .signWith(key)
                .compact();
    }

    /**
     * 签发短期服务间令牌，绑定分享记录反查到的完整数据集上下文。
     */
    public String generateDatasetContextToken(Long userId, String username, Long deptId,
                                              List<String> deptIds) {
        if (missingUserContext(userId, username) || missingDeptContext(deptId, deptIds)) {
            throw new IllegalArgumentException("数据集上下文令牌需要完整用户和部门信息");
        }
        Map<String, Object> claims = new HashMap<>();
        claims.put(CLAIM_USER_ID, userId);
        claims.put(CLAIM_USERNAME, username);
        claims.put("contextType", "BI_DATASET_CONTEXT");
        claims.put("deptId", deptId);
        claims.put("deptIds", deptIds);
        long ttl = Math.min(securityProperties.getJwt().getExpirationMs(), DATASET_CONTEXT_TTL_MS);
        Instant now = Instant.now();
        return Jwts.builder().claims(claims).subject(String.valueOf(userId))
                .issuedAt(Date.from(now)).expiration(Date.from(now.plusMillis(ttl))) // NOSONAR S2143 同上
                .signWith(key).compact();
    }

    /** 数据集上下文令牌的用户段完整性校验（S1067 收口：拆分谓词，主表达式仅 1 个条件符） */
    private static boolean missingUserContext(Long userId, String username) {
        return userId == null || username == null || username.isBlank();
    }

    /** 数据集上下文令牌的部门段完整性校验 */
    private static boolean missingDeptContext(Long deptId, List<String> deptIds) {
        return deptId == null || deptIds == null || deptIds.isEmpty();
    }

    /**
     * 验证 JWT token 并获取 Claims
     */
    public Claims validateToken(String token) {
        try {
            return Jwts.parser()
                    .verifyWith(key)
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();
        } catch (ExpiredJwtException e) {
            log.warn("JWT已过期: {}", e.getMessage(), e);
        } catch (JwtException e) {
            log.warn("JWT验证失败: {}", e.getMessage(), e);
        }
        return null;
    }

    /**
     * 从 Claims 中获取用户ID
     */
    public Long getUserId(Claims claims) {
        if (claims == null) {
            return null;
        }
        Object userId = claims.get(CLAIM_USER_ID);
        if (userId instanceof Integer) {
            return ((Integer) userId).longValue();
        }
        return (Long) userId;
    }

    /**
     * 从 Claims 中获取用户名
     */
    public String getUsername(Claims claims) {
        if (claims == null) return null;
        return claims.get(CLAIM_USERNAME, String.class);
    }
}
