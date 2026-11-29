package com.aidemo.api.bi.service.impl;
import com.aidemo.api.bi.entity.BiUserFavorite;
import com.aidemo.api.bi.mapper.BiUserFavoriteMapper;
import com.aidemo.api.bi.service.FavoriteService;
import com.aidemo.common.util.IdUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;
/**
 * FavoriteServiceImpl：业务服务实现。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FavoriteServiceImpl implements FavoriteService {
    private final BiUserFavoriteMapper favoriteMapper;
    /**
     * 查询指定用户的收藏列表，可按目标类型过滤。
     */
    @Override
    public List<BiUserFavorite> listByUser(Long userId, String targetType) {
        log.info("[listByUser] 查询用户收藏列表, userId={}, targetType={}", userId, targetType);
        List<BiUserFavorite> list = favoriteMapper.selectByUserId(userId, targetType);
        log.debug("[listByUser] 查询完成, userId={}, 收藏数={}", userId, list.size());
        return list;
    }
    /**
     * 切换收藏状态：已收藏则取消（删除），未收藏则添加。
     * 返回收藏记录 ID，取消收藏时返回 null。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public Long toggleFavorite(Long userId, String targetType, Long targetId) {
        log.info("[toggleFavorite] 切换收藏状态, userId={}, targetType={}, targetId={}", userId, targetType, targetId);
        BiUserFavorite existing = favoriteMapper.selectOne(userId, targetType, targetId);
        if (existing != null) {
            favoriteMapper.deleteById(existing.getId());
            log.info("[toggleFavorite] 取消收藏, userId={}, targetId={}", userId, targetId);
            return null; // removed
        }
        BiUserFavorite entity = new BiUserFavorite();
        entity.setId(IdUtil.nextId());
        entity.setUserId(userId);
        entity.setTargetType(targetType);
        entity.setTargetId(targetId);
        favoriteMapper.insert(entity);
        log.info("[toggleFavorite] 添加收藏, favoriteId={}, userId={}, targetId={}", entity.getId(), userId, targetId);
        return entity.getId();
    }
    /**
     * 检查指定目标是否已被用户收藏。
     */
    @Override
    public boolean isFavorite(Long userId, String targetType, Long targetId) {
        log.info("[isFavorite] 检查收藏状态, userId={}, targetType={}, targetId={}", userId, targetType, targetId);
        boolean result = favoriteMapper.selectOne(userId, targetType, targetId) != null;
        log.debug("[isFavorite] 检查完成, userId={}, targetId={}, isFavorite={}", userId, targetId, result);
        return result;
    }
}
