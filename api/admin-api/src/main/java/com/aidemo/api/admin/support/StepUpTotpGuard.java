//@AI-GEN:2026-11-11 [NEW] by [GLM] CHB - SEC-016 高危操作 step-up 双因素鉴别支撑类：已绑定 TOTP 的操作人必须携带有效动态码（开关 aidemo.security.stepup-required），未绑定放行并告警（渐进式强制）
//@AI-GEN:2026-11-15 [FIX] by [GLM] CHB 评审缺陷修复：fail-open 收敛——操作人查询异常/操作人不存在改为 fail-closed 抛 BusinessException（COD-AUTH-06），未绑定 TOTP 保持自愿放行；全路径补日志
package com.aidemo.api.admin.support;

import com.aidemo.api.admin.config.AdminSecurityProperties;
import com.aidemo.api.admin.entity.SysUser;
import com.aidemo.api.admin.service.SysUserService;
import com.aidemo.api.admin.service.TotpService;
import com.aidemo.common.exception.BusinessException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 【SEC-016】高危操作 step-up 双因素鉴别（COD-AUTH-06/PRJ-AZL-05）。
 *
 * <p>重置他人密码、删除用户、角色改绑等提权/破坏面操作，在既有按钮权限校验之上叠加
 * "已绑定 TOTP 的操作人必须现场再验一次动态码" 的二次鉴别。</p>
 *
 * <p>四态行为（开关 {@code aidemo.security.stepup-required}，默认 true）：
 * <ol>
 *   <li>操作人已启用 TOTP：动态码缺失/错误一律 403（文案不区分缺失与错误，避免探测空间）；</li>
 *   <li>操作人未绑定 TOTP：放行但 log.warn（自愿开启特性，渐进式强制，避免锁死未开启 TOTP 的存量管理员）；</li>
 *   <li>操作人查询异常或操作人不存在：fail-closed 抛 BusinessException——step-up 的前提是能确认操作人身份，
 *       "应存在却查不到/查不了"必须阻断高危操作而不是静默放行（2026-11-15 修复原 fail-open）；</li>
 *   <li>开关关闭：直通（保留应急回退路径）。</li>
 * </ol>
 * 动态码复用 {@link TotpService#verifyCode}（SM4 密钥解密 + RFC6238 时间窗校验 + 节流/重放拦截，
 * 与登录第二步同源）。</p>
 */
@Slf4j
@Component
public class StepUpTotpGuard {

    private final SysUserService sysUserService;
    private final TotpService totpService;
    private final AdminSecurityProperties adminSecurityProperties;

    public StepUpTotpGuard(SysUserService sysUserService, TotpService totpService,
                           AdminSecurityProperties adminSecurityProperties) {
        this.sysUserService = sysUserService;
        this.totpService = totpService;
        this.adminSecurityProperties = adminSecurityProperties;
    }

    /**
     * 高危操作 step-up 校验入口。
     *
     * @param operatorId 操作人 ID（网关注入 X-User-Id）
     * @param totpCode   请求携带的动态码（可选参数）
     */
    public void require(Long operatorId, String totpCode) {
        if (!adminSecurityProperties.isStepupRequired()) {
            log.debug("【SEC-016】step-up 开关关闭，直通: operatorId={}", operatorId);
            return;
        }
        SysUser operator;
        try {
            operator = sysUserService.getById(operatorId);
        } catch (Exception e) {
            log.warn("【SEC-016】step-up 操作人查询异常，fail-closed 拒绝: operatorId={}", operatorId, e);
            throw new BusinessException(403, "身份校验暂不可用，请稍后重试");
        }
        if (operator == null) {
            log.warn("【SEC-016】step-up 操作人不存在（应存在却查不到），fail-closed 拒绝: operatorId={}", operatorId);
            throw new BusinessException(403, "操作人身份不存在，拒绝执行该操作");
        }
        if (!totpService.isEnabled(operator)) {
            log.warn("【SEC-016】操作人未绑定 TOTP 执行高危操作（渐进式放行）: operatorId={}", operatorId);
            return;
        }
        if (totpCode == null || totpCode.isBlank() || !totpService.verifyCode(operator, totpCode)) {
            log.warn("【SEC-016】高危操作缺少有效动态码，拒绝: operatorId={}", operatorId);
            throw new BusinessException(403, "该操作需要动态码验证，请输入验证器动态码后重试");
        }
        log.info("【SEC-016】step-up 动态码校验通过: operatorId={}", operatorId);
    }
}
