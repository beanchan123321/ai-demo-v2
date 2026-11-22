//@AI-GEN:2026-11-13 [NEW] by [GLM] CHB 首页作用域解除独立 DTO：解除按 scopeType+scopeId 定位绑定，
// 不需要 panelId——原复用 HomeScopeRequest 后其 panelId @NotNull（11-11 补）误伤解除接口，
// 前端「取消我的首页」与角色组页解除绑定均报「大屏ID不能为空」
package com.aidemo.api.bi.vo;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 首页驾驶舱作用域解除请求（POST /home-scope/delete）
 */
@Data
public class HomeScopeDeleteRequest {

    /** 作用域类型：ROLE_GROUP=角色组，USER=个人（仅本人可解除） */
    @NotBlank(message = "作用域类型不能为空")
    private String scopeType;

    /** 作用域 ID：ROLE_GROUP=角色组 ID；USER=当前登录用户 ID */
    @NotNull(message = "作用域ID不能为空")
    private Long scopeId;
}
