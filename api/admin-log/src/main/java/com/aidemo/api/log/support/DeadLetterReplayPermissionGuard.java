//@AI-GEN:2026-11-11 [NEW] by [GLM] CHB - N19/SEC：死信重放高危操作服务内二次校验（仿 video-detection ButtonPermissionChecker 模式，
// 读 Redis auth:permissions:{userId} 的 permCodes，与网关 /check 同源同效；快照缺失/Redis 不可用一律拒绝 fail-closed）
//@AI-GEN:2026-11-15 [FIX] by [GLM] CHB - 默认权限码 log:deadLetter:replay（camelCase）改为 log:deadletter:replay：
//  与 init.sql 权限码命名约定（log:operation:view 等全小写）一致，并由 mysql/migration/20261115-admin-log-dlq-perm.sql
//  登记种子 + 授予超管；原 camelCase 码在任何种子中都不存在，导致按默认配置校验时永远 403（白名单之外无人可用）
package com.aidemo.api.log.support;

import com.aidemo.common.exception.BusinessException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 死信重放操作二次校验器（N19 高危操作防线）。
 *
 * <p>死信重放会把"重试耗尽"的审计流水整批重投回生产主题，一旦被误触/越权调用，
 * 会放大写流量并污染哈希链时间线——网关按 api_path 放行后，服务内再按操作人二次校验：</p>
 * <ul>
 *   <li>权限编码：操作人 Redis 权限快照 {@code auth:permissions:{userId}} 的 permCodes
 *       含 {@code aidemo.audit.deadletter-replay-perm}（默认 {@code log:deadletter:replay}，
 *       权限种子见 mysql/migration/20261115-admin-log-dlq-perm.sql，授予超管角色）；</li>
 *   <li>或操作人白名单：X-Operator-Name 命中 {@code aidemo.audit.deadletter-operators}
 *       （默认 {@code admin}，逗号分隔多账号），供权限快照尚未覆盖该编码时的受控放行。</li>
 * </ul>
 *
 * <p>两条均不满足（或无法判定：无操作人、快照缺失、Redis 异常）一律抛 403（fail-closed）。
 * 身份头由网关剥离伪造值后重写（X-Operator-Id/X-Operator-Name），直连服务无头即拒绝。</p>
 */
@Slf4j
@Component
public class DeadLetterReplayPermissionGuard {

    private static final String PERMISSION_PREFIX = "auth:permissions:";

    /** 默认权限编码：与迁移种子 mysql/migration/20261115-admin-log-dlq-perm.sql 一致（全小写，随仓库权限码约定） */
    static final String DEFAULT_REPLAY_PERM = "log:deadletter:replay";

    private final StringRedisTemplate stringRedisTemplate;
    private final ObjectMapper objectMapper;
    private final String requiredPerm;
    private final Set<String> allowedOperators;

    public DeadLetterReplayPermissionGuard(
            StringRedisTemplate stringRedisTemplate,
            ObjectMapper objectMapper,
            @Value("${aidemo.audit.deadletter-replay-perm:log:deadletter:replay}") String requiredPerm,
            @Value("${aidemo.audit.deadletter-operators:admin}") String allowedOperators) {
        this.stringRedisTemplate = stringRedisTemplate;
        this.objectMapper = objectMapper;
        this.requiredPerm = requiredPerm == null || requiredPerm.isBlank() ? DEFAULT_REPLAY_PERM : requiredPerm.trim();
        this.allowedOperators = Arrays.stream(
                        (allowedOperators == null || allowedOperators.isBlank() ? "admin" : allowedOperators).split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .collect(Collectors.toUnmodifiableSet());
    }

    /**
     * 校验操作人可执行死信重放，不满足即抛 BusinessException 403。
     *
     * @param operatorIdHeader   网关注入的 X-Operator-Id（未登录/直连时为 null）
     * @param operatorNameHeader 网关注入的 X-Operator-Name（未登录/直连时为 null）
     */
    public void requireReplayAllowed(String operatorIdHeader, String operatorNameHeader) {
        // 1. 操作人白名单（用户名精确匹配，不依赖 Redis）
        String operatorName = operatorNameHeader == null ? "" : operatorNameHeader.trim();
        if (!operatorName.isEmpty() && allowedOperators.contains(operatorName)) {
            return;
        }

        // 2. 按钮权限编码（Redis 权限快照）
        Long operatorId = parseOperatorId(operatorIdHeader);
        if (operatorId != null && hasPermissionCode(operatorId, requiredPerm)) {
            return;
        }

        log.warn("【N19 二次校验】死信重放被拒绝: operatorId={}, operatorName={}, requiredPerm={}, allowedOperators={}",
                operatorIdHeader, operatorNameHeader, requiredPerm, allowedOperators);
        throw new BusinessException(403, "无死信重放权限（需权限编码 " + requiredPerm
                + " 或运维白名单操作人）");
    }

    /** 身份头转 Long；非法/缺失返回 null（不抛异常，统一走 fail-closed 拒绝） */
    private Long parseOperatorId(String operatorIdHeader) {
        if (operatorIdHeader == null || operatorIdHeader.isBlank()) {
            return null;
        }
        try {
            return Long.valueOf(operatorIdHeader.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /**
     * 读取权限快照判断是否持有权限编码。
     * 快照缺失（未登录/已过期）或 Redis 异常均返回 false（fail-closed）。
     */
    boolean hasPermissionCode(Long operatorId, String permCode) {
        if (operatorId == null || permCode == null || permCode.isEmpty()) {
            return false;
        }
        String json;
        try {
            json = stringRedisTemplate.opsForValue().get(PERMISSION_PREFIX + operatorId);
        } catch (Exception e) {
            log.error("按钮权限快照读取失败（拒绝）: operatorId={}, err={}", operatorId, e.getMessage());
            return false;
        }
        if (json == null || json.isEmpty()) {
            return false;
        }
        try {
            JsonNode codes = objectMapper.readTree(json).path("permCodes");
            if (!codes.isArray()) {
                return false;
            }
            for (JsonNode code : codes) {
                if (permCode.equals(code.asText())) {
                    return true;
                }
            }
            return false;
        } catch (Exception e) {
            log.error("按钮权限快照解析失败（拒绝）: operatorId={}, err={}", operatorId, e.getMessage());
            return false;
        }
    }
}
