//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S6213：受限标识符 record 改名（语义不变）
package com.aidemo.api.admin.mapper;

import com.aidemo.api.admin.entity.SysUserPasswordHistory;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 用户密码历史 Mapper：用于改密时校验新密码不得与最近 N 次重复
 */
@Mapper
public interface SysUserPasswordHistoryMapper {

    int insert(SysUserPasswordHistory passwordHistory);

    /** 最近使用的密码哈希（新到旧） */
    List<SysUserPasswordHistory> selectRecent(@Param("userId") Long userId, @Param("limit") int limit);

    long countByUser(@Param("userId") Long userId);

    /** 仅保留最近 keep 条 */
    int deleteBeyond(@Param("userId") Long userId, @Param("keep") int keep);
}
