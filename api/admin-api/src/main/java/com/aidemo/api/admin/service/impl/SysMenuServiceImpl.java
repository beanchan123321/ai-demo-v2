// Sonar S8688：.now() 显式传入项目统一时区 TimeZones.CN
package com.aidemo.api.admin.service.impl;

import com.aidemo.api.admin.entity.SysMenu;
import com.aidemo.api.admin.mapper.SysMenuMapper;
import com.aidemo.api.admin.mapper.SysPermissionMapper;
import com.aidemo.api.admin.service.SysMenuService;
import com.aidemo.common.util.IdUtil;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import com.aidemo.common.util.TimeZones;

/**
 * 菜单 Service 实现类
 */
@Slf4j
@Service
public class SysMenuServiceImpl implements SysMenuService {

    private final SysMenuMapper sysMenuMapper;
    private final SysPermissionMapper sysPermissionMapper;
    private final HttpServletRequest request;

    @Autowired
    public SysMenuServiceImpl(SysMenuMapper sysMenuMapper, SysPermissionMapper sysPermissionMapper,
                              HttpServletRequest request) {
        this.sysMenuMapper = sysMenuMapper;
        this.sysPermissionMapper = sysPermissionMapper;
        this.request = request;
    }

    @Override
    public SysMenu getById(Long id) {
        log.info("[getById] 根据 ID 查询菜单，id={}", id);
        SysMenu menu = sysMenuMapper.selectById(id);
        log.debug("[getById] 查询结果：id={}, 存在={}", id, menu != null);
        return menu;
    }

    /** 查询所有未删除菜单 */
    @Override
    public List<SysMenu> listAll() {
        log.info("查询所有菜单列表");
        return sysMenuMapper.selectList();
    }

    @Override
    @Cacheable(value = "menuTree", key = "'all'")
    public List<SysMenu> getMenuTree() {
        log.info("调用 getMenuTree（缓存未命中，查询数据库）");
        // 查询所有菜单
        List<SysMenu> allMenus = sysMenuMapper.selectList();

        log.info("getMenuTree 查询到 {} 条菜单记录", allMenus.size());

        // 构建树形结构
        return buildMenuTree(allMenus, null);
    }

    /**
     * 递归构建菜单树
     */
    private static List<SysMenu> buildMenuTree(List<SysMenu> allMenus, Long parentId) {
        List<SysMenu> collected = allMenus.stream()
                .filter(menu -> {
                    if (parentId == null) {
                        // 根节点：parent_id 为 null 或 0
                        return menu.getParentId() == null || menu.getParentId() == 0L;
                    }
                    return parentId.equals(menu.getParentId());
                })
                                // sortOrder 为 NULL 时 comparingInt 拆箱 NPE，
                // 导致一条脏数据打挂全站 menu/tree（分配菜单/菜单管理等全部依赖页面报「系统繁忙」）。
                // null 视作排最后，不再中断建树。
                .sorted(Comparator.comparing(
                        (SysMenu m) -> m.getSortOrder() == null ? Integer.MAX_VALUE : m.getSortOrder()))
                .collect(Collectors.toList());
        // Sonar S3864：peek 副作用改为收集后统一挂子树（排序仅按 sortOrder，语义不变）
        collected.forEach(menu -> {
            List<SysMenu> children = buildMenuTree(allMenus, menu.getId());
            if (!children.isEmpty()) {
                menu.setChildren(children);
            }
        });
        return collected;
    }

    @Override
    public List<SysMenu> getCurrentUserMenuTree() {
        log.info("调用 getCurrentUserMenuTree（缓存未命中，查询数据库）");
        
        // 1. 身份取自网关签名的身份头（签名校验不通过时返回 null，不采信伪造身份）
        Long currentUserId = com.aidemo.common.util.ServletRequestUtil.getOperatorId(request);
        if (currentUserId == null) {
            log.warn("未获取到可信用户身份（签名缺失或不匹配）");
        }
        
        // 2. 缺少用户 ID 时必须拒绝返回菜单，不能以“返回全部菜单”降级，避免权限旁路。
        if (currentUserId == null) {
            log.warn("未提供有效 X-User-Id header，拒绝返回当前用户菜单");
            return new ArrayList<>();
        }

        // 3. 根据 userId 查询角色绑定的页面权限（perm_type=0）对应菜单。
        // 左侧菜单以页面权限为准，按钮/API 权限不能决定菜单是否显示。
        List<Long> menuIds = sysPermissionMapper.selectMenuIdsByUserId(currentUserId);
        Set<Long> authorizedMenuIds = new HashSet<>(menuIds);
        log.info("用户 {} 有权访问 {} 个页面菜单", currentUserId, menuIds.size());
        
        // 4. 查询所有菜单并过滤
        List<SysMenu> allMenus = sysMenuMapper.selectList();

        // 角色通常只保存叶子菜单；补齐祖先节点，确保仅分配“数据源管理”时，
        // “数据仓库”等父级菜单仍能作为路径显示，但不会凭空增加未授权的兄弟菜单。
        Map<Long, Long> parentById = allMenus.stream()
                .filter(m -> m.getId() != null)
                .collect(Collectors.toMap(SysMenu::getId, SysMenu::getParentId, (a, b) -> a));
        Set<Long> visibleMenuIds = new HashSet<>(authorizedMenuIds);
        for (Long menuId : authorizedMenuIds) {
            Long parentId = parentById.get(menuId);
            while (parentId != null && parentId > 0 && visibleMenuIds.add(parentId)) {
                parentId = parentById.get(parentId);
            }
        }

        List<SysMenu> filteredMenus = allMenus.stream()
                .filter(SysMenuServiceImpl::isEnabledAndVisible)
                .filter(m -> isMenuTypeVisible(m.getMenuType()))
                .filter(m -> visibleMenuIds.contains(m.getId()))
                .collect(Collectors.toList());
                
        log.info("getCurrentUserMenuTree 过滤后 {} 条菜单记录 (原始 {} 条)", filteredMenus.size(), allMenus.size());
        return buildMenuTree(filteredMenus, null);
    }

    /** 菜单可见性过滤谓词：启用且未隐藏（S1067 收口：条件符 4→2） */
    private static boolean isEnabledAndVisible(SysMenu menu) {
        return Integer.valueOf(1).equals(menu.getStatus())
                && Integer.valueOf(1).equals(menu.getVisible());
    }

    /** 菜单类型过滤谓词：目录(0)/菜单(1) 参与，空类型兼容存量按菜单处理 */
    private static boolean isMenuTypeVisible(Integer menuType) {
        return menuType == null || menuType == 0 || menuType == 1;
    }

    @Override
    @CacheEvict(value = "menuTree", allEntries = true)
    public boolean save(SysMenu menu) {
        log.info("操作：新增菜单，name: {}, parentId: {}", menu.getMenuName(), menu.getParentId());
        menu.setId(IdUtil.nextId());
        if (menu.getDeleted() == null) {
            menu.setDeleted(0);
        }
        LocalDateTime now = LocalDateTime.now(TimeZones.CN);
        menu.setCreateTime(now);
        menu.setUpdateTime(now);
        boolean result = sysMenuMapper.insert(menu) > 0;
        log.info("新增菜单结果：{}, id: {}", result ? "成功" : "失败", menu.getId());
        return result;
    }

    @Override
    @CacheEvict(value = "menuTree", allEntries = true)
    public boolean updateById(SysMenu menu) {
        log.info("操作：更新菜单，id: {}, name: {}", menu.getId(), menu.getMenuName());
        menu.setUpdateTime(LocalDateTime.now(TimeZones.CN));
        boolean result = sysMenuMapper.updateById(menu) > 0;
        log.info("更新菜单结果：{}, id: {}", result ? "成功" : "失败", menu.getId());
        return result;
    }

    @Override
    @CacheEvict(value = "menuTree", allEntries = true)
    public boolean removeById(Long id) {
        log.info("操作：删除菜单，id: {}", id);
        boolean result = sysMenuMapper.deleteById(id) > 0;
        log.info("删除菜单结果：{}, id: {}", result ? "成功" : "失败", id);
        return result;
    }

    @Override
    public long countByParentId(Long parentId) {
        log.info("[countByParentId] 统计子菜单数量，parentId={}", parentId);
        long count = sysMenuMapper.countByParentId(parentId);
        log.info("[countByParentId] 统计结果：parentId={}, count={}", parentId, count);
        return count;
    }
}
