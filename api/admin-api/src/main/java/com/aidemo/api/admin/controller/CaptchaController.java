//@AI-GEN:2026-10-24 [NEW] by [GLM] CHB
package com.aidemo.api.admin.controller;

import com.aidemo.api.admin.service.CaptchaService;
import com.aidemo.common.result.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 图形验证码接口（登录页匿名获取，已加入网关白名单 /api/admin/user/captcha）
 */
@Slf4j
@RestController
@RequestMapping("/api/admin/user")
@RequiredArgsConstructor
@Tag(name = "用户管理", description = "登录验证码")
public class CaptchaController {

    private final CaptchaService captchaService;

    @Operation(summary = "获取登录图形验证码")
    @GetMapping("/captcha")
    public Result<Map<String, String>> captcha() {
        CaptchaService.Captcha captcha = captchaService.generate();
        return Result.success(Map.of("key", captcha.key(), "image", captcha.image()));
    }
}
