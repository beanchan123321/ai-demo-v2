package com.aidemo.api.bi.service;
import com.aidemo.api.bi.entity.BiUserFavorite;
import java.util.List;
/**
 * FavoriteService：业务服务接口。
 */
public interface FavoriteService {
    /**
    * 对按用户 执行列出 操作。
     *
    * @param userId 参数。
     */
    List<BiUserFavorite> listByUser(Long userId, String targetType);
    /**
    * 对收藏 执行切换 操作。
     *
    * @param userId 参数。
    * @param targetType 参数。
     */
    Long toggleFavorite(Long userId, String targetType, Long targetId);
    /**
    * 处理is收藏。
     *
    * @param userId 参数。
    * @param targetType 参数。
     */
    boolean isFavorite(Long userId, String targetType, Long targetId);
}
