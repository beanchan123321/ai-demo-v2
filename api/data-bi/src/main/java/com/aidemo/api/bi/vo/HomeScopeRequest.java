//@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB panelId 补 @NotNull：目标大屏是必达参数，原前后端均不校验（前端手动判空是唯一防线）
package com.aidemo.api.bi.vo;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 首页驾驶舱作用域设置请求
 */
@Data
public class HomeScopeRequest {

    /** 大屏ID（原路径参数 /home-scope/{id}，改为请求体传递） */
    @NotNull(message = "大屏ID不能为空")
    private Long panelId;

    /** 作用域类型：GLOBAL=全局（走 is_home），ROLE_GROUP=角色组，USER=个人（强制本人） */
    @NotBlank(message = "作用域类型不能为空")
    private String scopeType;

    /** 作用域 ID：ROLE_GROUP 必填；USER 忽略（强制当前用户）；GLOBAL 忽略 */
    private Long scopeId;

    /** 指定目标用户（仅 USER 作用域且管理员代设时使用；空=当前登录用户） //@AI-GEN:2026-10-16 [NEW] by [GLM] ZR */
    private Long targetUserId;
}
