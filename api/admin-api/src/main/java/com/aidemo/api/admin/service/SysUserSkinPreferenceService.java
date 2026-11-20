//@AI-GEN:2026-11-15 [NEW] by [GLM] CHB（用户要求：外观切换数据表实现）
package com.aidemo.api.admin.service;

import com.aidemo.api.admin.entity.SysUserSkinPreference;
import com.aidemo.api.admin.mapper.SysUserSkinPreferenceMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * 用户外观皮肤偏好服务（self-scoped：只读写当前操作人自己的记录）。
 *
 * <p>皮肤 ID 合法性由 Controller 的 @Pattern 把关（^[a-z0-9-]{2,32}$）；
 * 前端未知 ID 会本地归一到默认皮肤，服务端不做白名单强枚举，便于后续加皮肤零后端改动。</p>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SysUserSkinPreferenceService {

    private final SysUserSkinPreferenceMapper mapper;

    /** 当前用户皮肤偏好；无记录返回 null（调用方回落默认皮肤） */
    public String getSkinId(Long userId) {
        SysUserSkinPreference pref = mapper.selectByUserId(userId);
        return pref == null ? null : pref.getSkinId();
    }

    /** 保存偏好（幂等 upsert）；影响行数断言，0 行视为写入失败抛业务异常 */
    public void save(Long userId, String skinId) {
        int rows = mapper.upsert(userId, skinId);
        if (rows == 0) {
            throw new com.aidemo.common.exception.BusinessException("外观偏好保存失败");
        }
        log.debug("[skin] 外观偏好已保存: userId={}, skinId={}", userId, skinId);
    }
}
