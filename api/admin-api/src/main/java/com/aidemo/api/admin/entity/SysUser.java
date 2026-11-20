//@AI-GEN:2026-10-23 [FIX] by [GLM] CHB
//@AI-GEN:2026-11-15 [FIX] by [GLM] CHB 凭据字段退出 toString：password/totpSecret 加 @ToString.Exclude，防日志/异常消息泄露凭据（COD-LOG-01）
package com.aidemo.api.admin.entity;

import lombok.Data;
import lombok.ToString;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 后台管理员实体类
 *
 * <p>【2026-11-15 FIX】凭据字段（password/totpSecret）标注 {@code @ToString.Exclude}：
 * {@code @Data} 生成的 toString 不再输出凭据，防止对象被日志/异常消息打印时泄露。
 * 注意：{@code @Data} 生成的 equals/hashCode 仍包含这两个字段（保持实体字段全等比较语义，
 * 无 Persistable/相等性歧义场景，无需排除），本修复只影响字符串呈现面。</p>
 */
@Data
public class SysUser implements Serializable {

    private static final long serialVersionUID = 1L;

    /**
     * 主键ID (雪花ID)
     */
    private Long id;

    /**
     * 用户名(登录账号)
     */
    private String username;

    /**
     * 密码(加密存储)
     */
    //@AI-GEN:2026-11-15 [FIX] by [GLM] CHB toString 排除凭据（COD-LOG-01）
    @ToString.Exclude
    private String password;

    /**
     * 真实姓名
     */
    private String realName;

    /**
     * 手机号
     */
    private String phone;

    /**
     * 邮箱
     */
    private String email;

    /**
     * 头像
     */
    private String avatar;

    /**
     * 性别 (0:未知, 1:男, 2:女)
     */
    private Integer gender;

    /**
     * 角色组ID列表(逗号分隔)，非数据库字段，落库到 sys_user_role_group 关联表
     * 注：用户-角色关联由 sys_user_role 表唯一承载（原 sys_user.role_ids 冗余列已删除，
     * API 契约中的 roleIds 由 VO 层查 sys_user_role 组装） 2026-10-23 [FIX] by [GLM] CHB
     */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
    private String groupIds;

    /**
     * 所属部门ID
     */
    private Long departmentId;

    /**
     * 岗位
     */
    private String post;

    /**
     * 状态 (0:禁用, 1:正常)
     */
    private Integer status;

    /**
     * 最后登录时间
     */
    private LocalDateTime lastLoginTime;

    /**
     * 密码修改时间：NULL=仍在使用初始密码（登录后需强制修改）
     */
    //@AI-GEN:2026-10-13 [NEW] by [GLM] ZR
    private LocalDateTime pwdResetTime;

    /**
     * 新人引导完成时间：NULL=未完成（首页自动弹出新人引导）
     */
    //@AI-GEN:2026-10-16 [NEW] by [GLM] ZR
    private LocalDateTime guideCompletedTime;

    /**
     * 最后登录IP
     */
    private String lastLoginIp;

    /**
     * TOTP 双因素密钥（SM4 加密存储，RFC6238 Base32 密文的 hex(iv+cipher)）
     * 【等保2.0 三级】口令+动态口令双因素 //AI-GEN:2026-10-24 [NEW] by [GLM] CHB
     */
    //@AI-GEN:2026-11-15 [FIX] by [GLM] CHB toString 排除凭据（COD-LOG-01）
    @ToString.Exclude
    private String totpSecret;

    /** TOTP 是否已启用: 0=未启用, 1=已启用（登录需输入动态码） */
    private Integer totpEnabled;

    /**
     * 逻辑删除 (0:未删除, 1:已删除)
     */
    private Integer deleted;

    /**
     * 创建时间
     */
    private LocalDateTime createTime;

    /**
     * 更新时间
     */
    private LocalDateTime updateTime;

    /**
     * 创建人ID
     */
    private Long createBy;

    /**
     * 更新人ID
     */
    private Long updateBy;
}
