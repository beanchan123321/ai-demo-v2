//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S8688：.now() 显式传入项目统一时区 TimeZones.CN
package com.aidemo.api.admin.service.impl;

import com.aidemo.api.admin.entity.SysPermission;
import com.aidemo.api.admin.mapper.SysPermissionMapper;
import com.aidemo.api.admin.service.SysPermissionService;
import com.aidemo.common.result.PageResult;
import com.aidemo.common.util.IdUtil;
import com.aidemo.common.util.PageBounds;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import com.aidemo.common.util.TimeZones;

/**
 * 权限 Service 实现类
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SysPermissionServiceImpl implements SysPermissionService {

    /** 用户权限快照 Redis key 前缀（与 TokenService 存储约定一致） */
    private static final String PERMISSION_CACHE_PREFIX = "auth:permissions:";

    private final SysPermissionMapper sysPermissionMapper;
    private final StringRedisTemplate stringRedisTemplate;

    @Override
    public SysPermission getById(Long id) {
        log.info("根据ID查询权限, id: {}", id);
        return sysPermissionMapper.selectById(id);
    }

    /** 查询所有未删除权限 2026-10-23 [NEW] by [GLM] CHB */
    @Override
    public List<SysPermission> listAll() {
        log.info("查询所有权限列表");
        return sysPermissionMapper.selectList(null, null);
    }

    @Override
    public List<SysPermission> getByMenuId(Long menuId) {
        log.info("调用 getByMenuId, menuId: {}", menuId);
        return sysPermissionMapper.selectByMenuId(menuId);
    }

    @Override
    public List<SysPermission> getByPermType(Integer permType) {
        log.info("调用 getByPermType, permType: {}", permType);
        return sysPermissionMapper.selectByPermType(permType);
    }

    @Override
    public boolean save(SysPermission permission) {
        log.info("操作: 新增权限, name: {}, permType: {}", permission.getPermName(), permission.getPermType());
        permission.setId(IdUtil.nextId());
        if (permission.getDeleted() == null) {
            permission.setDeleted(0);
        }
        LocalDateTime now = LocalDateTime.now(TimeZones.CN);
        permission.setCreateTime(now);
        permission.setUpdateTime(now);
        boolean result = sysPermissionMapper.insert(permission) > 0;
        log.info("新增权限结果: {}, id: {}", result ? "成功" : "失败", permission.getId());
        // 新权限尚未关联任何角色，不影响存量用户权限快照，无需失效缓存
        return result;
    }

    @Override
    public boolean updateById(SysPermission permission) {
        log.info("操作: 更新权限, id: {}, name: {}", permission.getId(), permission.getPermName());
        permission.setUpdateTime(LocalDateTime.now(TimeZones.CN));
        boolean result = sysPermissionMapper.updateById(permission) > 0;
        // perm_code/api_path 变化影响持有者的权限快照，失效受影响用户缓存 2026-10-23 [FIX] by [GLM] CHB
        if (result) {
            invalidateUserPermissionCache(sysPermissionMapper.selectUserIdsByPermissionId(permission.getId()));
        }
        log.info("更新权限结果: {}, id: {}", result ? "成功" : "失败", permission.getId());
        return result;
    }

    @Override
    public boolean removeById(Long id) {
        log.info("操作: 删除权限, id: {}", id);
        // 先反查持有者再删，保证缓存失效覆盖到受影响用户 2026-10-23 [FIX] by [GLM] CHB
        List<Long> userIds = sysPermissionMapper.selectUserIdsByPermissionId(id);
        boolean result = sysPermissionMapper.deleteById(id) > 0;
        invalidateUserPermissionCache(userIds);
        log.info("删除权限结果: {}, id: {}", result ? "成功" : "失败", id);
        return result;
    }

    @Override
    public PageResult<SysPermission> pagePermissions(Integer pageNum, Integer pageSize, Integer permType, Long menuId) {
        log.info("分页查询权限, pageNum: {}, pageSize: {}, permType: {}, menuId: {}",
                pageNum, pageSize, permType, menuId);
        // 【等保2.0 B3-3】分页参数钳制：防一次拉全表与 offset int 溢出
        int pn = PageBounds.safePageNum(pageNum);
        int ps = PageBounds.safePageSize(pageSize);
        int offset = PageBounds.safeOffset(pn, ps);
        List<SysPermission> records = sysPermissionMapper.selectPage(permType, menuId, offset, ps);
        long total = sysPermissionMapper.countList(permType, menuId);

        return PageResult.of(records, total, pn, ps);
    }

    /**
     * 失效用户 Redis 权限缓存（权限快照在登录时写入，不清缓存权限码/路径变更不生效）
     * 2026-10-23 [NEW] by [GLM] CHB
     */
    private void invalidateUserPermissionCache(List<Long> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return;
        }
        for (Long userId : userIds) {
            stringRedisTemplate.delete(PERMISSION_CACHE_PREFIX + userId);
        }
        log.info("已失效用户权限缓存, 受影响用户数: {}", userIds.size());
    }
}
