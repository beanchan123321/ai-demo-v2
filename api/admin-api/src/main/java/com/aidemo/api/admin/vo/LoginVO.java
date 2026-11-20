//@AI-GEN:2026-10-23 [FIX] by [GLM] CHB
package com.aidemo.api.admin.vo;

import com.aidemo.api.admin.entity.SysUser;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 用户登录响应VO - 包含token
 */
@Data
@Schema(description = "登录响应VO")
public class LoginVO implements Serializable {

    private static final long serialVersionUID = 1L;

    @Schema(description = "登录token（Access Token，4小时有效）")
    private String token;

    @Schema(description = "刷新token（Refresh Token，7天有效，Access Token过期后用此获取新Access Token）")
    private String refreshToken;

    @Schema(description = "用户信息")
    private UserInfo user;

    @Schema(description = "是否需要强制修改密码（true=仍在使用初始密码，前端需跳转改密页）")
    //@AI-GEN:2026-10-13 [NEW] by [GLM] ZR
    private Boolean mustChangePwd;

    /**
     * 【等保2.0 三级】双因素登录：true=口令已通过但需要第二步动态码，此时不签发 token。
     * 前端应展示动态码输入框并携带 preAuthToken 调用 /api/admin/user/login/totp。
     * //AI-GEN:2026-10-24 [NEW] by [GLM] CHB
     */
    @Schema(description = "是否需要双因素动态码（第一步口令已通过）")
    private Boolean needTotp;

    /** 双因素第一步签发的一次性凭证（5分钟有效），第二步登录接口回传 */
    @Schema(description = "双因素登录一次性凭证")
    private String preAuthToken;

    @Data
    @Schema(description = "登录用户信息")
    public static class UserInfo implements Serializable {
        private static final long serialVersionUID = 1L;

        @Schema(description = "用户ID")
        @JsonSerialize(using = ToStringSerializer.class)
        private Long id;
        @Schema(description = "用户名")
        private String username;
        @Schema(description = "真实姓名")
        private String realName;
        @Schema(description = "手机号")
        private String phone;
        @Schema(description = "邮箱")
        private String email;
        @Schema(description = "头像URL")
        private String avatar;
        @Schema(description = "性别(0=未知,1=男,2=女)")
        private Integer gender;
        @Schema(description = "角色ID列表(逗号分隔)")
        private String roleIds;
        @Schema(description = "状态(0=禁用,1=正常)")
        private Integer status;
        @Schema(description = "最后登录时间")
        private LocalDateTime lastLoginTime;
        @Schema(description = "创建时间")
        private LocalDateTime createTime;

        //@AI-GEN:2026-11-03 [NEW] by [GLM] 质量评分报告导出需要展示「所属单位」，登录时一并返回
        @Schema(description = "所属单位ID")
        @JsonSerialize(using = ToStringSerializer.class)
        private Long departmentId;
        @Schema(description = "所属单位名称")
        private String deptName;

        @Schema(description = "权限编码列表")
        private List<String> permCodes;

        @Schema(description = "API路径权限列表")
        private List<String> apiPaths;

        @Schema(description = "菜单路径列表")
        private List<String> menuPaths;
    }

    public static LoginVO of(String token, String refreshToken, SysUser user) {
        LoginVO vo = new LoginVO();
        vo.setToken(token);
        vo.setRefreshToken(refreshToken);
        UserInfo userInfo = new UserInfo();
        userInfo.setId(user.getId());
        userInfo.setUsername(user.getUsername());
        userInfo.setRealName(user.getRealName());
        userInfo.setPhone(user.getPhone());
        userInfo.setEmail(user.getEmail());
        userInfo.setAvatar(user.getAvatar());
        userInfo.setGender(user.getGender());
        // roleIds 由 Controller 登录后从 sys_user_role 关联表组装回填（sys_user.role_ids 列已删除）
        // 2026-10-23 [FIX] by [GLM] CHB
        userInfo.setStatus(user.getStatus());
        userInfo.setLastLoginTime(user.getLastLoginTime());
        userInfo.setCreateTime(user.getCreateTime());
        //@AI-GEN:2026-11-03 [NEW] by [GLM] deptName 由 Controller 查部门表回填，避免 VO 依赖 Service
        userInfo.setDepartmentId(user.getDepartmentId());
        vo.setUser(userInfo);
        //@AI-GEN:2026-10-13 [NEW] by [GLM] ZR
        vo.setMustChangePwd(user.getPwdResetTime() == null);
        return vo;
    }
}
