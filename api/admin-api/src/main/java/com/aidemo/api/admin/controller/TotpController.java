// 审计操作名规范化：@OperationLog.operation 去英文裸名，统一中文业务描述
package com.aidemo.api.admin.controller;

import com.aidemo.api.admin.service.TotpService;
import com.aidemo.common.annotation.OperationLog;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.result.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * TOTP 双因素认证管理（自助绑定/启用/停用/状态查询）。
 * 【等保2.0 三级】口令 + 动态口令双因素；用户自愿开启，管理员账号建议开启。
 */
@Slf4j
@RestController
@RequestMapping("/api/admin/user/totp")
@RequiredArgsConstructor
@Tag(name = "用户管理", description = "双因素认证(TOTP)")
public class TotpController {

    private final TotpService totpService;
    private final com.aidemo.api.admin.mapper.SysUserMapper sysUserMapper;

    /** 动态码请求体 */
    @Data
    public static class TotpCodeRequest {
        @NotBlank(message = "动态码不能为空")
        private String code;
    }

    private Long requireUserId(String userIdHeader) {
        if (userIdHeader == null || userIdHeader.isBlank()) {
            throw new BusinessException(401, "未登录或缺少用户身份");
        }
        try {
            return Long.parseLong(userIdHeader);
        } catch (NumberFormatException e) {
            throw new BusinessException(401, "用户身份无效");
        }
    }

    @Operation(summary = "TOTP 状态查询")
    @GetMapping("/status")
    public Result<Map<String, Boolean>> status(@RequestHeader(value = "X-User-Id", required = false) String userIdHeader) {
        Long userId = requireUserId(userIdHeader);
        boolean enabled = totpService.isEnabled(sysUserMapper.selectById(userId));
        return Result.success(Map.of("enabled", enabled));
    }

    @OperationLog(module = "用户管理", operation = "查询双因素绑定状态", description = "绑定双因素验证器（生成密钥）")
    @Operation(summary = "绑定验证器：生成密钥与二维码 URI")
    @PostMapping("/bind")
    public Result<Map<String, String>> bind(@RequestHeader(value = "X-User-Id", required = false) String userIdHeader,
            @RequestHeader(value = "X-Username", required = false) String username) {
        Long userId = requireUserId(userIdHeader);
        return Result.success(totpService.bind(userId, username));
    }

    @OperationLog(module = "用户管理", operation = "启用双因素认证", description = "启用双因素认证", isAudit = true, riskLevel = "HIGH", resourceType = "SYS_USER")
    @Operation(summary = "启用双因素（校验动态码后生效）")
    @PostMapping("/enable")
    public Result<Void> enable(@RequestHeader(value = "X-User-Id", required = false) String userIdHeader,
            @Valid @RequestBody TotpCodeRequest request) {
        totpService.enable(requireUserId(userIdHeader), request.getCode());
        return Result.success();
    }

    @OperationLog(module = "用户管理", operation = "停用双因素认证", description = "停用双因素认证", isAudit = true, riskLevel = "HIGH", resourceType = "SYS_USER")
    @Operation(summary = "停用双因素（需当前动态码）")
    @PostMapping("/disable")
    public Result<Void> disable(@RequestHeader(value = "X-User-Id", required = false) String userIdHeader,
            @Valid @RequestBody TotpCodeRequest request) {
        totpService.disable(requireUserId(userIdHeader), request.getCode());
        return Result.success();
    }
}
