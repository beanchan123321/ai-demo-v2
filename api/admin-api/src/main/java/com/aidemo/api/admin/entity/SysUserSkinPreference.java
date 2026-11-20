//@AI-GEN:2026-11-15 [NEW] by [GLM] CHB（用户要求：外观切换数据表实现——用户皮肤偏好实体）
package com.aidemo.api.admin.entity;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 用户外观皮肤偏好（sys_user_skin_preference 表，一人一条）。
 *
 * <p>前端 localStorage 仅作首屏缓存，本表为跨设备/跨浏览器的权威偏好；
 * 皮肤 ID 白名单由前端注册表（store/skin.js SKINS）与后端 @Pattern 共同约束。</p>
 */
@Data
public class SysUserSkinPreference {

    /** 用户 ID（主键） */
    private Long userId;

    /** 皮肤 ID（national-green / ocean-blue / dark） */
    private String skinId;

    private LocalDateTime updateTime;
}
