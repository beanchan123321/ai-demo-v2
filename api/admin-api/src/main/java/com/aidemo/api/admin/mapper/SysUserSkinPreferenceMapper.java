//@AI-GEN:2026-11-15 [NEW] by [GLM] CHB（用户要求：外观切换数据表实现）
package com.aidemo.api.admin.mapper;

import com.aidemo.api.admin.entity.SysUserSkinPreference;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

/**
 * 用户外观皮肤偏好 Mapper（纯 XML，见 resources/mapper/SysUserSkinPreferenceMapper.xml）。
 */
@Mapper
public interface SysUserSkinPreferenceMapper {

    /** 按用户查询偏好；无记录返回 null */
    SysUserSkinPreference selectByUserId(@Param("userId") Long userId);

    /** 幂等 upsert（INSERT ... ON DUPLICATE KEY UPDATE），返回影响行数 */
    int upsert(@Param("userId") Long userId, @Param("skinId") String skinId);
}
