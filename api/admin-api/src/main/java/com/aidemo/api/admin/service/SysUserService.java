//@AI-GEN:2026-10-23 [FIX] by [GLM] CHB
//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB - SEC-027 登录接口增加 clientIp 入参：用户不存在分支的失败计数改走 IP 维度限速
package com.aidemo.api.admin.service;

import com.aidemo.api.admin.entity.SysUser;
import com.aidemo.common.result.PageResult;

/**
 * 后台管理员 Service 接口
 */
public interface SysUserService {

    SysUser getById(Long id);

    SysUser getByUsername(String username);

    /**
     * 注册用户。
     *
     * @param roleIds 角色ID列表(逗号分隔，来自 VO 的 API 契约字段)，非空时写入 sys_user_role 关联表
     * 2026-10-23 [MOD] by [GLM] CHB：sys_user.role_ids 列已删除，roleIds 不再落列
     */
    boolean register(SysUser user, String roleIds);

    /**
     * 修改密码
     */
    boolean changePassword(Long userId, String oldPassword, String newPassword);

    /**
     * 查询用户角色ID列表(逗号分隔)。sys_user_role 是唯一事实来源（原 sys_user.role_ids 冗余列已删除）。
     * 2026-10-23 [NEW] by [GLM] CHB
     */
    String getRoleIdsCsv(Long userId);

    /**
     * 批量查询用户角色ID列表(逗号分隔)，用于列表页回填 VO.roleIds，避免逐行 N+1。
     * 无角色的用户不在返回 Map 中。
     * 2026-10-23 [NEW] by [GLM] CHB
     */
    java.util.Map<Long, String> getRoleIdsCsvByUserIds(java.util.List<Long> userIds);

    /**
     * 管理员重置密码（系统生成模式）：由后端生成 12 位强随机密码，加密落库并置
     * pwd_reset_time = NULL（该用户下次登录强制修改），返回明文供管理员弹窗一次性展示。
     * 明文仅通过返回值传递一次，禁止落日志。撞密码历史时自动重新生成（最多 5 次）。
     * //@AI-GEN:2026-11-18 [MOD] by [GLM] CHB 重置密码改系统生成（原用户输入路径移除，需求 2026-11-18）
     * 原 2026-10-23 [NEW] by [GLM] CHB
     */
    String resetPasswordWithGenerated(Long id);

    /**
     * 启用/禁用用户
     * 2026-10-23 [NEW] by [GLM] CHB
     */
    void updateStatus(Long id, Integer status);

    /** 新人引导是否已完成（guide_completed_time 非空） */
    //@AI-GEN:2026-10-16 [NEW] by [GLM] ZR
    boolean isGuideCompleted(Long userId);

    /**
     * 删除用户（逻辑删，级联清理角色/角色组关联）。
     * 内置保护：不允许删除超级管理员(id=1)与当前登录用户。
     *
     * @param id            目标用户 ID
     * @param currentUserId 当前登录用户 ID（来自网关 X-User-Id，可为 null）
     * 2026-10-23 [MOD] by [GLM] CHB
     */
    boolean removeById(Long id, Long currentUserId);

    /** 批量删除用户（逻辑删，批量 UPDATE 消除 N+1），同样内置超管/当前用户保护 */
    //@AI-GEN:2026-10-16 [NEW] by [GLM] ZR
    int batchDelete(java.util.List<Long> ids, Long currentUserId);

    /** 标记当前用户新人引导完成 */
    //@AI-GEN:2026-10-16 [NEW] by [GLM] ZR
    void completeGuide(Long userId);

    /**
     * 用户登录
     *
     * @param username 用户名
     * @param password 密码
     * @param clientIp 客户端 IP（SEC-027 用户不存在分支按 IP 限速；可为 null，null 时跳过 IP 限速）
     * //@AI-GEN:2026-11-11 [MOD] by [GLM] CHB
     */
    SysUser login(String username, String password, String clientIp);

    /**
     * 分页查询用户
     */
    PageResult<SysUser> pageUsers(Integer pageNum, Integer pageSize, String username, Integer status, Long departmentId);

    /**
     * 保存用户。
     *
     * @param roleIds 角色ID列表(逗号分隔)，非空时写入 sys_user_role 关联表；null 表示不同步角色
     * 2026-10-23 [MOD] by [GLM] CHB：sys_user.role_ids 列已删除
     */
    boolean save(SysUser user, String roleIds);

    /**
     * 更新用户。
     *
     * @param roleIds 角色ID列表(逗号分隔)，非空时同步 sys_user_role 关联表；null 表示不同步角色
     * 2026-10-23 [MOD] by [GLM] CHB：sys_user.role_ids 列已删除
     */
    boolean updateById(SysUser user, String roleIds);

    /**
     * 更新用户部分字段（不同步角色关系），用于密码重置、状态更新等场景
     */
    boolean updateFields(SysUser user);

    /**
     * 查询本人最新资料（个人信息弹窗打开时刷新展示，避免只读登录快照）。
     *
     * @param userId 当前登录用户 ID（网关签名头 X-User-Id 解析所得，不来自请求体）
     */
    SysUser getSelfProfile(Long userId);

    /**
     * 个人信息修改前的身份校验：BCrypt 比对当前登录密码，成功后写入短时编辑凭据（Redis）。
     * 连续失败按用户计数并限流，超限短期内拒绝再次校验。
     *
     * @param userId   当前登录用户 ID
     * @param password 当前登录密码（不落日志）
     * @return true=校验通过并已签发编辑凭据
     */
    boolean verifyProfilePassword(Long userId, String password);

    /**
     * 本人资料更新：姓名、性别、手机号、邮箱四个字段。
     * 必须先通过 {@link #verifyProfilePassword(Long, String)} 校验并持有未过期的编辑凭据，
     * 更新成功后凭据立即失效。
     *
     * @param userId  当前登录用户 ID
     * @param request 四个可修改字段
     */
    void updateSelfProfile(Long userId, com.aidemo.api.admin.vo.SysUserProfileUpdateRequest request);

    /**
     * 更新最后登录时间和IP
     */
    boolean updateLoginTime(SysUser user, String ip);

    /**
     * 【等保2.0】退出登录 - Access Token 加入黑名单使其立即失效；
     * 同时注销 Refresh Token（body 提供则按 token 注销，解析出 userId 则按用户反向索引全部注销）并清除权限缓存
     *
     * @param token        JWT access token
     * @param refreshToken 可选的 refresh token（前端登出时回传）
     * 2026-10-23 [MOD] by [GLM] CHB
     */
    void logout(String token, String refreshToken);
}
