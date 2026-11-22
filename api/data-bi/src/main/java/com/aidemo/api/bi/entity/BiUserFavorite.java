package com.aidemo.api.bi.entity;

import lombok.Data;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 用户收藏实体 — 对应表 bi_user_favorite。
 *
 * <p>记录用户的收藏数据，支持收藏大屏或其他资源对象。
 * 通过 targetType + targetId 指向被收藏的资源，同一用户对同一资源只能收藏一次。
 *
 * <p>状态说明:
 * <ul>
 *   <li>targetType: panel=收藏大屏 / dataset=收藏数据集</li>
 * </ul>
 *
 * @see bi_user_favorite
 */
@Data
public class BiUserFavorite implements Serializable {
    private static final long serialVersionUID = 1L;

    /** 主键 ID */
    private Long id;

    /** 用户 ID，收藏者 */
    private Long userId;

    /** 收藏目标类型: panel=大屏 / dataset=数据集 */
    private String targetType;

    /** 收藏目标 ID，当 targetType=panel 时为大屏 ID，为 dataset 时为数据集 ID */
    private Long targetId;

    /** 收藏时间 */
    private LocalDateTime createTime;
}
