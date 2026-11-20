//@AI-GEN:2026-11-11 [NEW] by [GLM] CHB - SEC-005 按钮级二次校验支撑类：抽自 SysUserController/SysRoleController/SysMenuController 私有实现，包内共享（直查 sys_user 库口径不变）
//@AI-GEN:2026-11-15 [FIX] by [GLM] CHB 评审缺陷修复：操作人身份不再解析原始 X-User-Id 头，改用 common ServletRequestUtil.getOperatorId(request)（网关 X-User-Ts/X-User-Sig HMAC 签名校验口径，COD-AUTH-01）——内网直连伪造身份头无法通过按钮权限反查提权
package com.aidemo.api.admin.support;

import com.aidemo.api.admin.service.TokenService;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.util.ServletRequestUtil;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 【SEC-005 / PRJ-AZL-01 红线3】按钮级权限后端二次校验（包内共享支撑类）。
 *
 * <p>网关仅按 api_path 前缀授权，同一 api_path 下的写操作必须核对具体按钮权限编码，
 * 防止仅有查看权限的账号调用写接口（前端 hasPermission 只是展示控制，不构成访问控制）。</p>
 *
 * <p>权限判定复用 {@link TokenService#hasPermissionCode}（按登录时权限快照/直查 sys_user 库，
 * 与网关 /check 同源同效）。原 SysUserController/SysRoleController/SysMenuController 的私有
 * requireButtonPermission 收敛到本类，新写 Controller 直接注入使用。</p>
 *
 * <p><b>【2026-11-15 FIX】操作人身份口径</b>：入参为 {@link HttpServletRequest}，操作人统一取
 * {@link ServletRequestUtil#getOperatorId(HttpServletRequest)}——优先 X-Operator-Id、兼容 X-User-Id，
 * 且必须通过网关身份头签名（X-User-Ts/X-User-Sig，HMAC-SHA256(userId:ts, 内部令牌)）与时间窗校验；
 * 签名缺失/伪造/过期一律按"缺少操作人身份"403 拒绝（fail-closed）。本服务部署已注入
 * AIDEMO_INTERNAL_TOKEN（docker-compose/26 均有），本地单服务调试可用
 * {@code aidemo.internal-auth.enabled=false} 显式放行。</p>
 */
@Slf4j
@Component
public class ButtonPermissionChecker {

    private final TokenService tokenService;

    public ButtonPermissionChecker(TokenService tokenService) {
        this.tokenService = tokenService;
    }

    /**
     * 校验操作人持有指定按钮权限码，无权限抛 403。
     *
     * @param request  当前 HTTP 请求（操作人身份按 ServletRequestUtil 签名校验口径解析）
     * @param permCode 按钮权限编码（如 user:delete）
     * @return 操作人 ID
     */
    public Long require(HttpServletRequest request, String permCode) {
        Long operatorId = resolveOperatorId(request);
        if (!tokenService.hasPermissionCode(operatorId, permCode)) {
            log.warn("【等保2.0】越权拦截: operatorId={}, 操作需要权限编码 {}", operatorId, permCode);
            throw new BusinessException(403, "无该操作的按钮权限");
        }
        return operatorId;
    }

    /**
     * 解析操作人 ID（COD-AUTH-01）：经 common ServletRequestUtil 走网关签名校验口径，
     * 缺失/签名不通过/非法（≤0）一律 403 拒绝，不降级、不信任原始头。
     */
    private Long resolveOperatorId(HttpServletRequest request) {
        Long operatorId = ServletRequestUtil.getOperatorId(request);
        if (operatorId == null || operatorId <= 0) {
            log.warn("【SEC-005】操作人身份缺失或签名校验未通过，拒绝: path={}",
                    request != null ? request.getRequestURI() : "unknown");
            throw new BusinessException(403, "缺少操作人身份");
        }
        return operatorId;
    }
}
