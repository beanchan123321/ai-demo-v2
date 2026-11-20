//@AI-GEN:2026-10-23 [FIX] by [GLM] CHB
//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB - SEC-015 账号休眠：新增 selectDormantUserIds/disableDormantUsers（last_login 超期启用账号置禁用）
package com.aidemo.api.admin.mapper;

import com.aidemo.api.admin.entity.SysUser;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 后台管理员 Mapper 接口
 */
@Mapper
public interface SysUserMapper {

    SysUser selectById(Long id);

    /** 按 ID 集合批量查询未删除用户 2026-10-23 [NEW] by [GLM] CHB */
    List<SysUser> selectByIds(@Param("ids") List<Long> ids);

    SysUser selectByUsername(@Param("username") String username);

    List<SysUser> selectList(@Param("username") String username, @Param("status") Integer status, @Param("departmentId") Long departmentId);

    List<SysUser> selectPage(@Param("username") String username, @Param("status") Integer status, @Param("departmentId") Long departmentId, @Param("offset") int offset, @Param("limit") int limit);

    long countList(@Param("username") String username, @Param("status") Integer status, @Param("departmentId") Long departmentId);

    int insert(SysUser user);

    int updateById(SysUser user);

    int deleteById(Long id);

    /** 管理员重置密码：写新密码并强制 pwd_reset_time=NULL 2026-10-23 [NEW] by [GLM] CHB */
    int resetPassword(@Param("id") Long id, @Param("password") String password);

    /** 批量软删：改写 username 释放唯一索引（角色关联由 sys_user_role 级联清理） 2026-10-23 [NEW] by [GLM] CHB */
    int batchSoftDeleteWithRename(@Param("ids") List<Long> ids);

    /** 双因素：写 TOTP 密钥并置为未启用 //AI-GEN:2026-10-24 [NEW] by [GLM] CHB */
    int updateTotpSecret(SysUser user);

    /** 双因素：动态码校验通过后启用 //AI-GEN:2026-10-24 [NEW] by [GLM] CHB */
    int enableTotp(@Param("id") Long id);

    /** 双因素：停用并清空密钥 //AI-GEN:2026-10-24 [NEW] by [GLM] CHB */
    int disableTotp(@Param("id") Long id);

    /** 【SEC-015】查询休眠用户 ID：未删除、启用中、last_login_time 早于阈值（从未登录按创建时间判定） //@AI-GEN:2026-11-11 [NEW] by [GLM] CHB */
    List<Long> selectDormantUserIds(@Param("cutoff") java.time.LocalDateTime cutoff);

    /** 【SEC-015】批量禁用休眠用户（status=0，与人工禁用同语义） //@AI-GEN:2026-11-11 [NEW] by [GLM] CHB */
    int disableDormantUsers(@Param("cutoff") java.time.LocalDateTime cutoff);
}
