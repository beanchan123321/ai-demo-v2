//@AI-GEN:2026-10-24 [NEW] by [GLM] CHB
package com.aidemo.api.admin.entity;

import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 用户密码历史（BCrypt 哈希）。
 * 【等保2.0 三级】改密不得与最近使用过的密码重复，保留最近 N 条用于比对。
 */
@Data
public class SysUserPasswordHistory implements Serializable {
    private static final long serialVersionUID = 1L;

    private Long id;
    private Long userId;
    /** BCrypt 哈希（与 sys_user.password 同格式） */
    private String password;
    private LocalDateTime createTime;
}
