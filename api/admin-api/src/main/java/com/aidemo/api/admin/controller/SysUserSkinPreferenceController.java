//@AI-GEN:2026-11-15 [NEW] by [GLM] CHB（用户要求：外观切换数据表实现——GET/POST /api/admin/user/skin，self-scoped 无 ID 参数）
package com.aidemo.api.admin.controller;

import com.aidemo.api.admin.service.SysUserSkinPreferenceService;
import com.aidemo.common.annotation.OperationLog;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.result.Result;
import com.aidemo.common.util.ServletRequestUtil;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Pattern;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 用户外观（多皮肤）偏好接口 —— 用户菜单「外观」的服务端持久化。
 *
 * <p><b>安全边界（COD-AUTH-01）</b>：始终按网关签名校验后的操作人身份读写本人记录，
 * 接口不带任何用户 ID 参数，天然无 IDOR 面；未登录/身份缺失 401。</p>
 */
@Slf4j
@RestController
@RequestMapping("/api/admin/user/skin")
@RequiredArgsConstructor
public class SysUserSkinPreferenceController {

    /** 默认皮肤（无偏好记录时的回落值，与前端 DEFAULT_SKIN_ID 一致） */
    private static final String DEFAULT_SKIN_ID = "national-green";

    private final SysUserSkinPreferenceService service;

    /** 读取本人皮肤偏好 */
    @GetMapping
    public Result<Map<String, Object>> get(HttpServletRequest request) {
        Long userId = requireOperator(request);
        String skinId = service.getSkinId(userId);
        return Result.success(Map.of("skinId", skinId == null ? DEFAULT_SKIN_ID : skinId));
    }

    /** 保存本人皮肤偏好（幂等 upsert） */
    @PostMapping
    @OperationLog(module = "用户管理", operation = "修改外观偏好", description = "保存用户外观皮肤偏好")
    public Result<Void> save(@Valid @RequestBody SkinPreferenceRequest body, HttpServletRequest request) {
        Long userId = requireOperator(request);
        service.save(userId, body.getSkinId().trim());
        return Result.success();
    }

    @Data
    public static class SkinPreferenceRequest {
        /** 皮肤 ID：小写字母/数字/连字符（national-green、ocean-blue、dark） */
        @Pattern(regexp = "^[a-z0-9-]{2,32}$", message = "皮肤ID格式非法")
        private String skinId;
    }

    private Long requireOperator(HttpServletRequest request) {
        Long userId = ServletRequestUtil.getOperatorId(request);
        if (userId == null) {
            throw new BusinessException(401, "缺少操作人身份");
        }
        return userId;
    }
}
