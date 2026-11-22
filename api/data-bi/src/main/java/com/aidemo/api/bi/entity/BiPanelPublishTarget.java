//@AI-GEN:2026-10-15 [NEW] by [GLM] ZR
package com.aidemo.api.bi.entity;

import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 大屏发布目标（角色/角色组）— 对应表 bi_panel_publish_target。
 *
 * <p>publish_scope=ROLE / ROLE_GROUP 时，记录可查看该已发布大屏的授权目标。
 * 用户可见性判定：用户角色命中 ROLE 行，或用户所属角色组命中 ROLE_GROUP 行。
 */
@Data
public class BiPanelPublishTarget implements Serializable {
    private static final long serialVersionUID = 1L;

    /** 主键（雪花ID） */
    private Long id;

    /** 大屏ID */
    private Long panelId;

    /** 目标类型：ROLE=角色 / ROLE_GROUP=角色组 */
    private String targetType;

    /** 目标ID（sys_role.id / sys_role_group.id） */
    private Long targetId;

    /** 创建时间 */
    private LocalDateTime createTime;
}
