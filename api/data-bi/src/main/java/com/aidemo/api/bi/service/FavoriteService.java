package com.aidemo.api.bi.service;

import com.aidemo.api.bi.entity.BiUserFavorite;
import java.util.List;

public interface FavoriteService {
    List<BiUserFavorite> listByUser(Long userId, String targetType);
    Long toggleFavorite(Long userId, String targetType, Long targetId);
    boolean isFavorite(Long userId, String targetType, Long targetId);
}
