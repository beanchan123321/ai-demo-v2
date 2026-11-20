package com.aidemo.api.admin.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 个人信息修改前的身份校验请求。
 *
 * <p>仅用于"本人修改本人资料"场景：用户点击修改后先校验当前登录密码，
 * 校验通过才允许进入资料编辑。因此这里只校验非空与长度上限，
 * 不套用 {@code PasswordValidator} 的复杂度规则——老口令可能不满足现行复杂度要求，
 * 复杂度只在设置新密码时约束。</p>
 */
@Data
@Schema(description = "个人信息修改身份校验请求")
public class SysUserProfileVerifyRequest {

    @Schema(description = "当前登录密码", example = "Abc@123456")
    @NotBlank(message = "请输入登录密码")
    @Size(max = 128, message = "密码长度不能超过128个字符")
    private String password;
}
