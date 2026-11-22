//@AI-GEN:2026-11-11 [NEW] by [GLM] CHB - SEC-005c（COD-GEN-11）数据源写操作归属校验器：
// create_by==操作人 放行，或操作人权限快照（Redis auth:permissions:{userId} 的 permCodes）含
// aidemo.warehouse.datasource-admin-perm（默认 warehouse:datasource:manage，init.sql 权限 1251 已有该码）放行，否则 403。
// 快照缺失/Redis 异常一律拒绝（fail-closed，与 video-detection ButtonPermissionChecker 同源同效语义）。
package com.aidemo.api.warehouse.support;

import com.aidemo.common.exception.BusinessException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

/**
 * 数据源写操作归属校验器（服务内防线，网关外直连兜底）。
 * <p>放行条件（满足其一）：</p>
 * <ol>
 *   <li>数据源 create_by 与当前操作人一致（创建者本人）；</li>
 *   <li>操作人权限快照 permCodes 持有管理权限码（默认 {@code warehouse:datasource:manage}，
 *       即 init.sql 权限 1251「数据源管理」；超管角色 1 与业务员角色 5 在种子里均持有，自然通过）。</li>
 * </ol>
 * <p>权限事实源 = admin-api 登录时写入的 Redis 快照 {@code auth:permissions:{userId}}
 * （menuPaths/permCodes/apiPaths），与网关 /check 同源同效；快照缺失、操作人身份缺失或
 * Redis 异常一律拒绝（fail-closed）。不跨库直查 sys_user（AGENTS 7.2 共库红线）。</p>
 */
@Slf4j
@Component
public class DatasourceAccessGuard {

    private static final String PERMISSION_PREFIX = "auth:permissions:";

    private final StringRedisTemplate stringRedisTemplate;
    private final ObjectMapper objectMapper;
    private final String adminPermCode;

    public DatasourceAccessGuard(StringRedisTemplate stringRedisTemplate,
                                 ObjectMapper objectMapper,
                                 @Value("${aidemo.warehouse.datasource-admin-perm:warehouse:datasource:manage}")
                                 String adminPermCode) {
        this.stringRedisTemplate = stringRedisTemplate;
        this.objectMapper = objectMapper;
        this.adminPermCode = adminPermCode;
    }

    /**
     * 校验当前操作人可对该数据源执行写操作，否则抛 403。
     *
     * @param owner             数据源 create_by（历史占位 "system"/null/空 视为无主，不满足本人条件）
     * @param operatorIdHeader  网关注入的 X-Operator-Id（直连/无身份时为 null）
     * @param operatorName      网关注入的 X-Operator-Name（日志与本人比对用）
     */
    public void assureWriteAccess(String owner, String operatorIdHeader, String operatorName) {
        if (owner != null && !owner.isBlank() && owner.equals(operatorName)) {
            return;
        }
        if (hasAdminPerm(operatorIdHeader)) {
            return;
        }
        log.warn("【等保 SEC-005c】数据源归属拦截: operatorId={}, operator={}, owner={}, 需管理权限码 {}",
                operatorIdHeader, operatorName, owner, adminPermCode);
        throw new BusinessException(403, "仅数据源创建者或数据源管理员可执行该操作");
    }

    /**
     * 读取权限快照判断是否持有管理权限码。
     * 快照缺失（未登录/会话过期）或 Redis 异常均返回 false（fail-closed）。
     */
    private boolean hasAdminPerm(String operatorIdHeader) {
        Long operatorId;
        try {
            operatorId = Long.valueOf(operatorIdHeader);
        } catch (Exception e) {
            log.warn("【等保 SEC-005c】操作人身份缺失/非法，按无权限处理: {}", operatorIdHeader);
            return false;
        }
        String json;
        try {
            json = stringRedisTemplate.opsForValue().get(PERMISSION_PREFIX + operatorId);
        } catch (Exception e) {
            log.error("【等保 SEC-005c】权限快照读取失败（拒绝）: operatorId={}, err={}", operatorId, e.getMessage());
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
                if (adminPermCode.equals(code.asText())) {
                    return true;
                }
            }
            return false;
        } catch (Exception e) {
            log.error("【等保 SEC-005c】权限快照解析失败（拒绝）: operatorId={}, err={}", operatorId, e.getMessage());
            return false;
        }
    }
}
