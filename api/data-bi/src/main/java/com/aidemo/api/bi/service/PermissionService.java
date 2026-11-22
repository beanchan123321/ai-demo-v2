//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S1128：删除未用 import java.util.Map
// 创建记录 create_by，更新/删除前做归属校验（创建者本人/admin/无主或 system 放行）
//@AI-GEN:2026-11-15 [FIX] by [GLM] CHB COD-AUTH 读路径按创建者隔离：list 增 operator 过滤参数，
// create_by=operator 精确匹配（历史 NULL 行 fail-closed 隐藏），operator 缺失 401
package com.aidemo.api.bi.service;

import com.aidemo.api.bi.entity.BiRowPermission;
import com.aidemo.api.bi.entity.BiFieldPermission;
import java.util.List;

public interface PermissionService {
    /** 查询行级权限列表（按创建者隔离：仅返回 create_by=operator 的规则） //@AI-GEN:2026-11-15 [MOD] by [GLM] CHB COD-AUTH */
    List<BiRowPermission> listRowPermissions(Long datasetId, String operatorName);

    /**
     * 保存行级权限（新增或更新）。operatorName 为网关注入操作人：
     * 新增时写入 create_by 作为归属凭据；更新前先校验存量记录归属。
     */
    Long saveRowPermission(BiRowPermission entity, String operatorName);

    /** 删除行级权限（先查记录并校验归属：创建者本人/admin/历史无主或 system 占位放行） */
    void deleteRowPermission(Long id, String operatorName);

    /** 查询字段权限列表（按创建者隔离：仅返回 create_by=operator 的规则） //@AI-GEN:2026-11-15 [MOD] by [GLM] CHB COD-AUTH */
    List<BiFieldPermission> listFieldPermissions(Long datasetId, String operatorName);

    /**
     * 保存字段权限（新增或更新）。operatorName 语义同 saveRowPermission。
     */
    Long saveFieldPermission(BiFieldPermission entity, String operatorName);

    /** 删除字段权限（先查记录并校验归属，口径同 deleteRowPermission） */
    void deleteFieldPermission(Long id, String operatorName);
}
