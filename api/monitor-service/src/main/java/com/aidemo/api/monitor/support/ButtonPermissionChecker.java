//@AI-GEN:2026-11-11 [FIX] by [GLM] CHB 按钮级权限服务内二次校验（COD-AUTH 服务内校验/网关外直连防线，
//  仿 video-detection-service ButtonPermissionChecker 模式）：网关按 api_path 放行后，
//  高危读写端点再按权限编码（permCode，与前端 hasPermission v-if、init.sql 智能监控种子三方同源）校验操作人。
//  权限事实源=admin-api 登录时写入的 Redis 快照 auth:permissions:{userId} 的 permCodes（与网关 /check 同源同效）；
//  v2 口径（2026-11-24）：监控表并入 sys_user 库，权限事实源仍是 Redis 快照 auth:permissions:{userId}，不直查权限表。
//  快照缺失/Redis 不可用/解析失败一律拒绝（fail-closed，等保语义）。
//@AI-GEN:2026-11-29 [FIX] by [GLM] CHB ADV-152 Sonar：S2221 catch 收窄 NumberFormatException / S1166 记录异常 /
// S109 403 常量化 / S1142 返回收敛 / S1176 Javadoc 补齐
package com.aidemo.api.monitor.support;

import com.aidemo.common.exception.BusinessException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * 按钮级权限二次校验器（服务内防线）。
 * <p>网关（api_path 前缀/METHOD 匹配）挡路径，本组件按权限编码（permCode）挡操作：
 * 与前端 v-if、权限种子（mysql/init/init.sql 智能监控段 + zz-add-button-permissions-20261028.sql）
 * 三方共用同一套编码（monitor:rule:* / monitor:channel:* / monitor:history:* / monitor:alert-event:*）。
 * <p>快照由 admin-api 登录时写入（menuPaths/permCodes/apiPaths/mustChangePwd），
 * 权限变更后重登即生效——与网关行为一致。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ButtonPermissionChecker {

    /** 无操作身份/越权时的 HTTP 403 状态码（S109 常量化） */
    private static final int FORBIDDEN_STATUS = 403;

    private static final String PERMISSION_PREFIX = "auth:permissions:";

    private final StringRedisTemplate stringRedisTemplate;
    private final ObjectMapper objectMapper;

    /**
     * 校验操作人持有指定按钮权限编码，不持有即抛 403。
     *
     * @param operatorIdHeader 网关注入的 X-Operator-Id（未登录/直连时为 null）
     * @param permCode         按钮权限编码（如 monitor:rule:delete）
     */
    public void require(String operatorIdHeader, String permCode) {
        Long operatorId;
        try {
            operatorId = Long.valueOf(operatorIdHeader);
        } catch (NumberFormatException e) {
            log.warn("缺少操作人身份: {}", e.getMessage());
            throw new BusinessException(FORBIDDEN_STATUS, "缺少操作人身份");
        }
        if (!hasPermissionCode(operatorId, permCode)) {
            log.warn("【等保2.0】越权拦截: operatorId={}, 操作需要权限编码 {}", operatorId, permCode);
            throw new BusinessException(FORBIDDEN_STATUS, "无该操作的按钮权限");
        }
    }

    /**
     * 读取权限快照判断是否持有权限编码。
     * 快照缺失（未登录/已过期）或 Redis 异常均返回 false（fail-closed）。
     *
     * @param operatorId 操作人用户 ID
     * @param permCode   按钮权限编码
     * @return true=持有该权限编码
     */
    public boolean hasPermissionCode(Long operatorId, String permCode) {
        if (operatorId == null || permCode == null || permCode.isEmpty()) {
            return false;
        }
        String json = readPermissionSnapshot(operatorId);
        return json != null && containsPermission(json, operatorId, permCode);
    }

    /**
     * 读取权限快照 JSON；Redis 异常时记日志并返回 null（fail-closed）
     *
     * @param operatorId 操作人用户 ID
     * @return 权限快照 JSON；缺失或异常返回 null
     */
    private String readPermissionSnapshot(Long operatorId) {
        try {
            return stringRedisTemplate.opsForValue().get(PERMISSION_PREFIX + operatorId);
        } catch (Exception e) {
            log.error("按钮权限快照读取失败（拒绝）: operatorId={}, err={}", operatorId, e.getMessage());
            return null;
        }
    }

    /**
     * 解析权限快照并判定是否包含指定编码；解析异常记日志并返回 false
     *
     * @param json       权限快照 JSON
     * @param operatorId 操作人用户 ID（日志用）
     * @param permCode   按钮权限编码
     * @return true=快照 permCodes 数组包含该编码
     */
    private boolean containsPermission(String json, Long operatorId, String permCode) {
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
