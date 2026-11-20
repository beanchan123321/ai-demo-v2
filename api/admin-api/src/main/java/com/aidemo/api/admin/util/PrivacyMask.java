//@AI-GEN:2026-10-23 [NEW] by [GLM] CHB
package com.aidemo.api.admin.util;

/**
 * 个人敏感信息展示脱敏工具。
 * 【等保2.0】个人信息保护：手机号/邮箱在列表、导出等批量展示场景按最小必要原则脱敏；
 * 编辑等需要完整值的场景通过详情接口获取（前端编辑前重新拉取详情）。
 */
public final class PrivacyMask {

    private PrivacyMask() {
    }

    /** 手机号脱敏：保留前 3 后 4，如 138****1234；空/位数异常返回 **** */
    public static String maskPhone(String phone) {
        if (phone == null || phone.isBlank()) {
            return phone;
        }
        String p = phone.trim();
        if (p.length() < 7) {
            return "****";
        }
        return p.substring(0, 3) + "****" + p.substring(p.length() - 4);
    }

    /** 邮箱脱敏：本地部分保留首字符，如 a***@example.com；无 @ 时整体掩码 */
    public static String maskEmail(String email) {
        if (email == null || email.isBlank()) {
            return email;
        }
        int at = email.indexOf('@');
        if (at <= 0) {
            return "***";
        }
        return email.charAt(0) + "***" + email.substring(at);
    }
}
