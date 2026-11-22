//@AI-GEN:2026-10-10 [NEW] by [GLM] CHB
package com.aidemo.api.bi.vo;

import lombok.Data;

import java.util.List;

@Data
public class PublishRequest {
    /** 大屏ID（原路径参数 /publish/{id}，改为请求体传递） */
    private Long id;
    /** ALL=所有已登录用户；SELECTED=仅指定用户；ROLE=指定角色；ROLE_GROUP=指定角色组 */
    private String scope;
    private List<Long> targetUserIds;
    /** scope=ROLE 时的角色ID列表（AI-GEN:2026-10-15 [NEW] by [GLM] ZR） */
    private List<Long> targetRoleIds;
    /** scope=ROLE_GROUP 时的角色组ID列表（AI-GEN:2026-10-15 [NEW] by [GLM] ZR） */
    private List<Long> targetRoleGroupIds;
}
