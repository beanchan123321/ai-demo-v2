package com.aidemo.api.bi.entity;

import lombok.Data;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 大屏分享实体 — 对应表 bi_panel_share。
 *
 * <p>记录大屏的分享授权信息，支持将大屏分享给指定用户或角色。
 * 通过 targetType + targetId 定义分享目标，一条记录对应一个分享授权。
 *
 * <p>状态说明:
 * <ul>
 *   <li>targetType: user=分享给用户 / role=分享给角色</li>
 * </ul>
 *
 * @see bi_panel_share
 * @see BiPanelGroup#id 被分享的大屏
 */
@Data
public class BiPanelShare implements Serializable {
    private static final long serialVersionUID = 1L;

    /** 主键 ID */
    private Long id;

    /** 被分享的大屏 ID，关联 bi_panel_group.id */
    private Long panelId;

    /** 分享目标类型: user=分享给用户 / role=分享给角色 */
    private String targetType;

    /** 分享目标 ID，当 targetType=user 时为用户 ID，为 role 时为角色 ID */
    private Long targetId;

    /** 分享时间 */
    private LocalDateTime createTime;
}
