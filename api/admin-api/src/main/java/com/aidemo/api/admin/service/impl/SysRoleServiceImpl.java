// Sonar S8688：.now() 显式传入项目统一时区 TimeZones.CN；S3776：assignMenus/checkRoleMutexForUserAssignment 拆分私有方法（校验与写入顺序不变）
// SEC-011 三权互斥矩阵：assignUsers 逐用户校验"已持有角色+目标角色"是否命中互斥组（默认 SYS_ADMIN↔DATA_AUDITOR），命中抛 403；新增 getRoleCodesByIds
package com.aidemo.api.admin.service.impl;

import com.aidemo.api.admin.entity.SysMenu;
import com.aidemo.api.admin.entity.SysPermission;
import com.aidemo.api.admin.entity.SysRole;
import com.aidemo.api.admin.entity.SysRoleMenu;
import com.aidemo.api.admin.entity.SysRolePermission;
import com.aidemo.api.admin.entity.SysDepartment;
import com.aidemo.api.admin.entity.SysUserRole;
import com.aidemo.api.admin.mapper.SysMenuMapper;
import com.aidemo.api.admin.mapper.SysPermissionMapper;
import com.aidemo.api.admin.mapper.SysRoleMapper;
import com.aidemo.api.admin.mapper.SysRoleMenuMapper;
import com.aidemo.api.admin.mapper.SysRolePermissionMapper;
import com.aidemo.api.admin.mapper.SysUserRoleMapper;
import com.aidemo.api.admin.service.SysDepartmentService;
import com.aidemo.api.admin.service.SysRoleService;
import com.aidemo.api.admin.service.TokenService;
import com.aidemo.api.admin.vo.SysRoleDetailVO;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.result.PageResult;
import com.aidemo.common.util.IdUtil;
import com.aidemo.common.util.PageBounds;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import com.aidemo.common.util.TimeZones;
import com.aidemo.common.util.SqlLikeEscape;

/**
 * 角色 Service 实现类
 */
@Slf4j
@Service
public class SysRoleServiceImpl implements SysRoleService {

    /** 用户权限快照 Redis key 前缀（与 TokenService 存储约定一致） */
    private static final String PERMISSION_CACHE_PREFIX = "auth:permissions:";

    private final SysRoleMapper sysRoleMapper;
    private final SysRoleMenuMapper sysRoleMenuMapper;
    private final SysRolePermissionMapper sysRolePermissionMapper;
    private final SysUserRoleMapper sysUserRoleMapper;
    private final SysPermissionMapper sysPermissionMapper;
    private final SysMenuMapper sysMenuMapper;
    private final SysDepartmentService sysDepartmentService;
    private final org.springframework.data.redis.core.StringRedisTemplate stringRedisTemplate;
    private final TokenService tokenService;
    /** 【SEC-011】角色互斥策略（组定义见 AdminSecurityProperties#roleMutexGroups） */
    private final com.aidemo.api.admin.support.RoleMutexPolicy roleMutexPolicy;

    @Autowired
    public SysRoleServiceImpl(SysRoleMapper sysRoleMapper, SysRoleMenuMapper sysRoleMenuMapper,
                              SysRolePermissionMapper sysRolePermissionMapper,
                              SysUserRoleMapper sysUserRoleMapper,
                              SysPermissionMapper sysPermissionMapper, SysMenuMapper sysMenuMapper,
                              SysDepartmentService sysDepartmentService,
                              org.springframework.data.redis.core.StringRedisTemplate stringRedisTemplate,
                              TokenService tokenService,
                              com.aidemo.api.admin.support.RoleMutexPolicy roleMutexPolicy) {
        this.sysRoleMapper = sysRoleMapper;
        this.sysRoleMenuMapper = sysRoleMenuMapper;
        this.sysRolePermissionMapper = sysRolePermissionMapper;
        this.sysUserRoleMapper = sysUserRoleMapper;
        this.sysPermissionMapper = sysPermissionMapper;
        this.sysMenuMapper = sysMenuMapper;
        this.sysDepartmentService = sysDepartmentService;
        this.stringRedisTemplate = stringRedisTemplate;
        this.tokenService = tokenService;
        this.roleMutexPolicy = roleMutexPolicy;
    }

    @Override
    public SysRole getById(Long id) {
        log.info("根据ID查询角色, id: {}", id);
        return sysRoleMapper.selectById(id);
    }

    /** 查询所有未删除角色 */
    @Override
    public List<SysRole> listAll() {
        return sysRoleMapper.selectList(null);
    }

    @Override
    public SysRole getByRoleCode(String roleCode) {
        log.info("调用 getByRoleCode, roleCode: {}", roleCode);
        return sysRoleMapper.selectByRoleCode(roleCode);
    }

    @Override
    public List<Long> getRoleMenuIds(Long roleId) {
        log.info("调用 getRoleMenuIds, roleId: {}", roleId);
        
        // 菜单分配必须读取 sys_role_menu，不能从 sys_role_permission 反推。
        // 权限表包含按钮/API 权限，反推会导致菜单回显错误。
        List<Long> menuIds = sysRoleMenuMapper.selectByRoleId(roleId)
                .stream()
                .map(SysRoleMenu::getMenuId)
                .filter(Objects::nonNull)
                .distinct()
                .collect(Collectors.toList());
                
        log.info("getRoleMenuIds 完成，roleId: {}, 共 {} 个菜单", roleId, menuIds.size());
        return menuIds;
    }

    @Override
    public List<Long> getRolePermissionIds(Long roleId) {
        log.info("调用 getRolePermissionIds, roleId: {}", roleId);
        return sysRolePermissionMapper.selectByRoleId(roleId)
                .stream()
                .map(SysRolePermission::getPermissionId)
                .collect(Collectors.toList());
    }

    /** 权限回显（字符串化：雪花 ID 超 JS 安全整数，数字会被前端精度丢失导致勾选回显失效） // */
    @Override
    public java.util.List<String> getRolePermissionIdsAsStrings(Long roleId) {
        return getRolePermissionIds(roleId).stream().map(String::valueOf).collect(Collectors.toList());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    @CacheEvict(value = "menuTree", allEntries = true)
    public void assignMenus(Long roleId, List<Long> menuIds) {
        log.info("操作: 分配角色菜单, roleId: {}, menuIds数量: {}", roleId, menuIds != null ? menuIds.size() : 0);

        // 检查角色是否存在
        SysRole role = this.getById(roleId);
        if (role == null) {
            throw new BusinessException("角色不存在");
        }

        // 去重：sys_role_menu 有 (role_id, menu_id) 唯一键，重复 ID 会撞唯一键
        List<Long> distinctMenuIds = normalizeMenuIds(menuIds);

        // 1. 删除原有菜单关联 (sys_role_menu)
        sysRoleMenuMapper.deleteByRoleId(roleId);

        // 2. 插入新菜单关联到 sys_role_menu（SEC-024 批量化：单条语句 foreach，消除循环 N+1）
        batchInsertRoleMenus(roleId, distinctMenuIds);

        // 3. 同步更新权限链 (sys_role_permission)
        // 删除该角色的所有权限关联
        sysRolePermissionMapper.deleteByRoleId(roleId);
        syncRolePermissions(roleId, distinctMenuIds);

        // 菜单分配联动重写了权限链，按最新授权重建该角色全部用户的权限快照
        refreshUserPermissionCache(getRoleUserIds(roleId));

        log.info("分配角色菜单完成，roleId: {}, 菜单数量：{}", roleId, menuIds != null ? menuIds.size() : 0);
    }

    /** 菜单 ID 去重（null 视为空；sys_role_menu 有 (role_id, menu_id) 唯一键，重复 ID 会撞唯一键） */
    private static List<Long> normalizeMenuIds(List<Long> menuIds) {
        return menuIds == null ? List.of() : new ArrayList<>(new LinkedHashSet<>(menuIds));
    }

    /** 批量写入角色-菜单关联（去重后为空则跳过，避免空 foreach 语句） */
    private void batchInsertRoleMenus(Long roleId, List<Long> distinctMenuIds) {
        if (distinctMenuIds.isEmpty()) {
            return;
        }
        List<SysRoleMenu> roleMenus = new ArrayList<>(distinctMenuIds.size());
        for (Long menuId : distinctMenuIds) {
            SysRoleMenu roleMenu = new SysRoleMenu();
            roleMenu.setId(IdUtil.nextId());
            roleMenu.setRoleId(roleId);
            roleMenu.setMenuId(menuId);
            roleMenus.add(roleMenu);
        }
        sysRoleMenuMapper.batchInsert(roleMenus);
    }

    /** 按勾选菜单重建角色权限链：叶子权限 + 沿 parentId 上溯的祖先权限统一批量插入 */
    private void syncRolePermissions(Long roleId, List<Long> distinctMenuIds) {
        if (distinctMenuIds.isEmpty()) {
            return;
        }
        // SEC-024：叶子 + 祖先权限统一收集后一次性批量插入（消除循环 N+1）
        List<SysRolePermission> rolePermissions = new ArrayList<>();
        Set<Long> processedMenuIds = new HashSet<>();
        collectLeafPermissions(roleId, distinctMenuIds, processedMenuIds, rolePermissions);
        collectAncestorPermissions(roleId, processedMenuIds, rolePermissions);
        if (!rolePermissions.isEmpty()) {
            sysRolePermissionMapper.batchInsert(rolePermissions);
        }
    }

    /** 收集叶子菜单权限（父节点跳过，由祖先推导逻辑统一处理） */
    private void collectLeafPermissions(Long roleId, List<Long> distinctMenuIds,
                                        Set<Long> processedMenuIds, List<SysRolePermission> rolePermissions) {
        for (Long menuId : distinctMenuIds) {
            // 跳过父节点（有子节点的菜单），由下面的父节点推导逻辑统一处理
            if (sysMenuMapper.countByParentId(menuId) > 0) {
                log.debug("跳过父节点菜单（稍后统一处理）：menuId={}", menuId);
                continue;
            }
            // 查询该叶子菜单的所有权限（包括页面权限 perm_type=0 和按钮权限 perm_type=1）
            List<SysPermission> menuPerms = sysPermissionMapper.selectByMenuId(menuId);
            for (SysPermission perm : menuPerms) {
                rolePermissions.add(rolePermissionOf(roleId, perm.getId()));
            }
            processedMenuIds.add(menuId);
        }
    }

    /**
     * 沿 parentId 链向上推导祖先菜单并收集其权限。
     * 修复：旧逻辑只检查直接子节点，三层及以上层级（如 850→851→852）会丢失顶层节点。
     */
    private void collectAncestorPermissions(Long roleId, Set<Long> processedMenuIds,
                                            List<SysRolePermission> rolePermissions) {
        if (processedMenuIds.isEmpty()) {
            return;
        }
        java.util.Map<Long, Long> menuParentMap = buildMenuParentMap();
        // 收集所有需要插入权限的祖先菜单 ID
        Set<Long> ancestorMenuIds = new HashSet<>();
        for (Long leafId : processedMenuIds) {
            Long current = menuParentMap.get(leafId);
            while (current != null && current > 0) {
                ancestorMenuIds.add(current);
                current = menuParentMap.get(current);
            }
        }
        // 插入所有祖先节点的权限（perm_type=0 页面权限 + perm_type=1 按钮权限）
        for (Long ancestorId : ancestorMenuIds) {
            List<SysPermission> ancestorPerms = sysPermissionMapper.selectByMenuId(ancestorId);
            for (SysPermission perm : ancestorPerms) {
                rolePermissions.add(rolePermissionOf(roleId, perm.getId()));
            }
            log.debug("保留祖先节点权限：menuId={}, 权限数={}", ancestorId, ancestorPerms.size());
        }
    }

    /** 构建 menuId -> parentId 映射（一次全量加载，供祖先链上溯） */
    private java.util.Map<Long, Long> buildMenuParentMap() {
        List<SysMenu> allMenus = sysMenuMapper.selectList();
        java.util.Map<Long, Long> menuParentMap = new java.util.HashMap<>();
        for (SysMenu m : allMenus) {
            if (m.getId() != null) {
                menuParentMap.put(m.getId(), m.getParentId());
            }
        }
        return menuParentMap;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void assignPermissions(Long roleId, List<Long> permissionIds) {
        log.info("操作: 分配角色权限, roleId: {}, permissionIds数量: {}", roleId, permissionIds != null ? permissionIds.size() : 0);

        // 检查角色是否存在
        SysRole role = this.getById(roleId);
        if (role == null) {
            throw new BusinessException("角色不存在");
        }

        // 删除原有权限关联
        sysRolePermissionMapper.deleteByRoleId(roleId);

        // 去重：sys_role_permission 有 (role_id, permission_id) 唯一键，重复 ID 会撞唯一键
        Collection<Long> distinctPermissionIds =
                permissionIds == null ? List.of() : new LinkedHashSet<>(permissionIds);

        // 校验权限点存在且启用：sys_role_permission 无外键，历史孤儿 ID 会成为"勾着但不生效"的脏数据
        List<Long> validPermissionIds = new ArrayList<>(distinctPermissionIds.size());
        List<Long> invalidPermissionIds = new ArrayList<>();
        splitValidPermissions(roleId, distinctPermissionIds, validPermissionIds, invalidPermissionIds);
        if (!invalidPermissionIds.isEmpty()) {
            log.warn("分配角色权限: 忽略不存在或已停用的权限点, roleId={}, 非法数量={}, ids={}",
                    roleId, invalidPermissionIds.size(), invalidPermissionIds);
        }

        // 插入新权限关联（只写 sys_role_permission；菜单授权由分配菜单接口独立维护，避免两套授权互相污染）
        // SEC-024 批量化：单条语句 foreach，消除循环 N+1 //
        if (!validPermissionIds.isEmpty()) {
            List<SysRolePermission> rolePermissions = new ArrayList<>(validPermissionIds.size());
            for (Long permissionId : validPermissionIds) {
                rolePermissions.add(rolePermissionOf(roleId, permissionId));
            }
            sysRolePermissionMapper.batchInsert(rolePermissions);
        }

        // 按最新授权重建该角色全部用户的权限快照（权限码在登录时快照，不刷新按钮权限不生效）
        refreshUserPermissionCache(getRoleUserIds(roleId));

        log.info("分配角色权限完成, roleId: {}", roleId);
    }

    /**
     * 权限点有效性分流：存在且启用进 valid 集合，孤儿/停用进 invalid 集合并告警。
     * 抽取自 assignPermissions 以收口 Sonar S1541（圈复杂度 12→主方法 4）。
     */
    private void splitValidPermissions(Long roleId, Collection<Long> distinctPermissionIds,
                                       List<Long> validPermissionIds, List<Long> invalidPermissionIds) {
        for (Long permissionId : distinctPermissionIds) {
            SysPermission permission = permissionId == null ? null : sysPermissionMapper.selectById(permissionId);
            if (!isUsablePermission(permission)) {
                invalidPermissionIds.add(permissionId);
                continue;
            }
            validPermissionIds.add(permissionId);
        }
        if (!invalidPermissionIds.isEmpty()) {
            log.warn("分配角色权限: 忽略不存在或已停用的权限点, roleId={}, 非法数量={}, ids={}",
                    roleId, invalidPermissionIds.size(), invalidPermissionIds);
        }
    }

    /** 权限点可用判定：非空且状态启用（status=1） */
    private static boolean isUsablePermission(SysPermission permission) {
        return permission != null && permission.getStatus() != null && permission.getStatus() == 1;
    }

    @Override
    public List<Long> getRoleUserIds(Long roleId) {
        log.info("调用 getRoleUserIds, roleId: {}", roleId);
        return sysUserRoleMapper.selectByRoleId(roleId)
                .stream()
                .map(SysUserRole::getUserId)
                .collect(Collectors.toList());
    }

    /**
     * 【SEC-011】按角色 ID 集合批量解析 role_code（一次 IN 查询）。
     */
    @Override
    public java.util.Map<Long, String> getRoleCodesByIds(java.util.Collection<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return java.util.Map.of();
        }
        List<Long> distinctIds = new ArrayList<>(new LinkedHashSet<>(ids));
        return sysRoleMapper.selectByIds(distinctIds).stream()
                .filter(r -> r.getId() != null && r.getRoleCode() != null)
                .collect(Collectors.toMap(SysRole::getId, SysRole::getRoleCode, (a, b) -> a));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void assignUsers(Long roleId, List<Long> userIds) {
        log.info("操作: 分配角色用户, roleId: {}, userIds数量: {}", roleId, userIds != null ? userIds.size() : 0);

        // 检查角色是否存在
        SysRole role = this.getById(roleId);
        if (role == null) {
            throw new BusinessException("角色不存在");
        }

        // 记录旧的用户ID列表，用于失效受影响用户的权限缓存
        List<Long> oldUserIds = sysUserRoleMapper.selectByRoleId(roleId)
                .stream()
                .map(SysUserRole::getUserId)
                .collect(Collectors.toList());

        // 去重：sys_user_role 有 (user_id, role_id) 唯一键，重复 ID 会撞唯一键
        Collection<Long> distinctUserIds = userIds == null ? List.of() : new LinkedHashSet<>(userIds);

        // 【SEC-011】三权互斥校验：逐用户检查"已持有角色 + 本次分配角色"是否命中互斥组。
        // 必须在删除旧关联（deleteByRoleId）之前判定，拒绝时事务内不产生任何写入；
        // 超管角色（roleId=1/SUPER_ADMIN）不在默认互斥组内，既有红线不受影响
        checkRoleMutexForUserAssignment(role, distinctUserIds);

        // 删除原有用户关联
        sysUserRoleMapper.deleteByRoleId(roleId);

        // 插入新用户关联（SEC-024 批量化：单条语句 foreach，消除循环 N+1）
        if (!distinctUserIds.isEmpty()) {
            List<SysUserRole> userRoles = new ArrayList<>(distinctUserIds.size());
            for (Long userId : distinctUserIds) {
                SysUserRole userRole = new SysUserRole();
                userRole.setId(IdUtil.nextId());
                userRole.setRoleId(roleId);
                userRole.setUserId(userId);
                userRoles.add(userRole);
            }
            sysUserRoleMapper.batchInsert(userRoles);
        }

        // 用户角色关系唯一事实来源是 sys_user_role 关联表；
        // 原"逐用户同步 sys_user.role_ids 冗余列"的双写已随列删除取消
        Set<Long> affectedUserIds = new HashSet<>();
        if (oldUserIds != null) {
            affectedUserIds.addAll(oldUserIds);
        }
        affectedUserIds.addAll(distinctUserIds);

        // 用户角色关系变化影响权限，按最新授权重建受影响用户的权限快照
        refreshUserPermissionCache(affectedUserIds);

        log.info("分配角色用户完成, roleId: {}, 受影响 {} 个用户", roleId, affectedUserIds.size());
    }

    /** 构造角色-权限关联实体（SEC-024 批量化抽取，ID 统一雪花发号） // */
    private static SysRolePermission rolePermissionOf(Long roleId, Long permissionId) {
        SysRolePermission rolePermission = new SysRolePermission();
        rolePermission.setId(IdUtil.nextId());
        rolePermission.setRoleId(roleId);
        rolePermission.setPermissionId(permissionId);
        return rolePermission;
    }

    /**
     * 【SEC-011】角色分配互斥校验（COD-AUTH-07/PRJ-AZL-03/04 三权分立）。
     * <p>assignUsers 语义为"全量重设该角色的用户名单"，对名单内每个用户，
     * 其最终权限 = 已持有角色 ∪ 本次分配角色；若二者命中同一互斥组（默认 系统管理员 SYS_ADMIN
     * ↔ 数据审计员 DATA_AUDITOR），整单拒绝（403），文案不含角色明细防信息泄露。</p>
     * <p>实现注意：已持有角色一次 IN 批量查（selectByUserIds），角色码一次 IN 批量查（selectByIds），
     * 不在循环内打库。</p>
     */
    private void checkRoleMutexForUserAssignment(SysRole role, Collection<Long> userIds) {
        if (userIds == null || userIds.isEmpty() || roleMutexPolicy.getGroupSpecs().isEmpty()) {
            return;
        }
        String assigningCode = role.getRoleCode();
        if (assigningCode == null || assigningCode.isBlank()) {
            return;
        }
        List<Long> targetUserIds = new ArrayList<>(new LinkedHashSet<>(userIds));
        // 每个用户当前持有的角色 ID（一次批量查询）
        java.util.Map<Long, List<Long>> roleIdsByUser = mapRoleIdsByUser(targetUserIds);
        // 所有涉及的角色 ID（当前持有 ∪ 本次分配）一次批量解析角色码
        java.util.Set<Long> allRoleIds = new java.util.HashSet<>();
        roleIdsByUser.values().forEach(allRoleIds::addAll);
        allRoleIds.add(role.getId());
        java.util.Map<Long, String> codeById = getRoleCodesByIds(allRoleIds);

        for (Long userId : targetUserIds) {
            java.util.Set<String> codes = collectRoleCodes(assigningCode,
                    roleIdsByUser.getOrDefault(userId, List.of()), codeById);
            String conflictGroup = roleMutexPolicy.findConflictingGroup(codes);
            if (conflictGroup != null) {
                log.warn("【SEC-011】角色互斥拦截: userId={} 分配角色 {}(code={}) 与已持有角色命中互斥组 [{}]",
                        userId, role.getRoleName(), assigningCode, conflictGroup);
                throw new BusinessException(403, "所选用户已持有的角色与该角色存在互斥约束，无法完成分配");
            }
        }
    }

    /** 每个用户当前持有的角色 ID（一次 IN 批量查询，避免循环内打库） */
    private java.util.Map<Long, List<Long>> mapRoleIdsByUser(List<Long> targetUserIds) {
        java.util.Map<Long, List<Long>> roleIdsByUser = new java.util.HashMap<>();
        for (SysUserRole userRole : sysUserRoleMapper.selectByUserIds(targetUserIds)) {
            if (userRole.getUserId() != null && userRole.getRoleId() != null) {
                roleIdsByUser.computeIfAbsent(userRole.getUserId(), k -> new ArrayList<>()).add(userRole.getRoleId());
            }
        }
        return roleIdsByUser;
    }

    /** 单个用户参与互斥判定的角色码集合（本次分配角色 + 已持有角色） */
    private static java.util.Set<String> collectRoleCodes(String assigningCode, List<Long> currentRoleIds,
                                                   java.util.Map<Long, String> codeById) {
        java.util.Set<String> codes = new java.util.HashSet<>();
        codes.add(assigningCode);
        for (Long roleId : currentRoleIds) {
            String code = codeById.get(roleId);
            if (code != null) {
                codes.add(code);
            }
        }
        return codes;
    }

    @Override
    public boolean save(SysRole role) {
        log.info("操作: 新增角色, name: {}, roleCode: {}", role.getRoleName(), role.getRoleCode());
        role.setId(IdUtil.nextId());
        if (role.getDeleted() == null) {
            role.setDeleted(0);
        }
        LocalDateTime now = LocalDateTime.now(TimeZones.CN);
        role.setCreateTime(now);
        role.setUpdateTime(now);
        boolean result = sysRoleMapper.insert(role) > 0;
        log.info("新增角色结果: {}, id: {}", result ? "成功" : "失败", role.getId());
        return result;
    }

    @Override
    public boolean updateById(SysRole role) {
        log.info("操作: 更新角色, id: {}, name: {}", role.getId(), role.getRoleName());
        role.setUpdateTime(LocalDateTime.now(TimeZones.CN));
        boolean result = sysRoleMapper.updateById(role) > 0;
        log.info("更新角色结果: {}, id: {}", result ? "成功" : "失败", role.getId());
        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean removeById(Long id) {
        log.info("操作: 删除角色, id: {}", id);
        SysRole role = sysRoleMapper.selectById(id);
        if (role == null) {
            throw new BusinessException("角色不存在");
        }

        // FC-086：内置角色禁止删除（超管/系统预置角色被删会导致权限体系崩塌，
        // 本次测试曾实证 role1 可被 DELETE 级联清理用户关联），删除前强校验
        if (isBuiltInRole(role)) {
            log.warn("【等保2.0】内置角色保护: 尝试删除内置角色 {} ({})", role.getRoleName(), role.getRoleCode());
            throw new BusinessException(403, "内置角色不允许删除");
        }

        // 先反查受影响用户，保证缓存失效覆盖到被移除的用户（参照 SysRoleGroupServiceImpl.removeByIds）
        List<Long> userIds = getRoleUserIds(id);

        // FC-086：角色仍有关联用户时禁止删除（要求先解绑，避免用户权限悬空）
        if (!userIds.isEmpty()) {
            throw new BusinessException("角色已分配给 " + userIds.size() + " 个用户，请先解除关联后再删除");
        }

        // 1. 软删角色并改写 role_code（原code_del_id），释放唯一索引，避免软删角色占码
        boolean result = sysRoleMapper.markDeletedWithCodeRename(id) > 0;

        // 2. 级联清理关联：sys_role_menu / sys_role_permission / sys_user_role
        //    （sys_user_role 已清即完成回收，原逐用户同步 sys_user.role_ids 冗余列的逻辑已随列删除取消）
        sysRoleMenuMapper.deleteByRoleId(id);
        sysRolePermissionMapper.deleteByRoleId(id);
        sysUserRoleMapper.deleteByRoleId(id);

        // 3. 按最新角色关系重建受影响用户的 Redis 权限快照（不删快照，避免 401 强制下线）
        refreshUserPermissionCache(userIds);

        log.info("删除角色结果: {}, id: {}, 级联清理关联记录，受影响 {} 个用户", result ? "成功" : "失败", id, userIds.size());
        return result;
    }

    /**
     * 内置角色判定：id ≤ 1000 或 role_code 属于预置编码（SUPER_ADMIN/KB_ADMIN/CONF_ADMIN/USER/BUSINESS_USER/
     * SYS_ADMIN/DATA_AUDITOR），由 init.sql 种子创建，禁止删除。//
     */
    private static boolean isBuiltInRole(SysRole role) {
        if (role.getId() != null && role.getId() <= 1000L) {
            return true;
        }
        String code = role.getRoleCode();
        return code != null && java.util.Set.of("SUPER_ADMIN", "KB_ADMIN", "CONF_ADMIN", "USER",
                "BUSINESS_USER", "SYS_ADMIN", "DATA_AUDITOR").contains(code);
    }

    /**
     * 按 ID 判定内置角色（update 入口与 delete 共用同一规则，COD-AUTH-03）。
     * 角色不存在返回 false（"内置保护"只针对存在的内置角色，不存在角色由调用方按业务报错）。
     */
    @Override
    public boolean isBuiltInRole(Long id) {
        if (id == null) {
            return false;
        }
        SysRole role = sysRoleMapper.selectById(id);
        return role != null && isBuiltInRole(role);
    }

    /**
     * 按库内最新授权重建用户权限快照。
     * <p>权限快照在登录时写入，权限变更后必须刷新才生效；直接删快照会让 admin-auth 判定会话失效（401 强制下线），
     * 因此改为重建，重建失败才降级删除（下次请求 401 重新登录自愈）。</p>
     */
    private void refreshUserPermissionCache(Collection<Long> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return;
        }
        int refreshed = 0;
        for (Long userId : userIds) {
            try {
                tokenService.refreshPermissionCache(userId);
                refreshed++;
            } catch (Exception e) {
                log.warn("重建用户权限快照失败，降级为清除快照: userId={}, error={}", userId, e.getMessage());
                try {
                    stringRedisTemplate.delete(PERMISSION_CACHE_PREFIX + userId);
                } catch (Exception ignored) {
                    log.warn("清除用户权限快照也失败: userId={}", userId);
                }
            }
        }
        log.info("已按最新授权重建用户权限快照, 受影响用户数: {}, 成功: {}", userIds.size(), refreshed);
    }

    @Override
    // 增加单位筛选
    public PageResult<SysRole> pageRoles(Integer pageNum, Integer pageSize, String roleName, Long deptId) {
        log.info("分页查询角色, pageNum: {}, pageSize: {}, roleName: {}, deptId: {}",
                pageNum, pageSize, roleName, deptId);
        // 【等保2.0 B3-3】分页参数钳制：防一次拉全表与 offset int 溢出
        int pn = PageBounds.safePageNum(pageNum);
        int ps = PageBounds.safePageSize(pageSize);
        int offset = PageBounds.safeOffset(pn, ps);
        // COD-SQL-04：LIKE 模糊字段预转义（%/_/反斜杠 按字面匹配，XML 已配 ESCAPE）
        String escRoleName = SqlLikeEscape.escape(roleName);
        List<SysRole> records = sysRoleMapper.selectPage(escRoleName, deptId, offset, ps);
        long total = sysRoleMapper.countList(escRoleName, deptId);

        return PageResult.of(records, total, pn, ps);
    }

    @Override
    public SysRoleDetailVO getRoleDetail(Long roleId) {
        log.info("查询角色详情, roleId: {}", roleId);
        SysRole role = sysRoleMapper.selectById(roleId);
        if (role == null) {
            throw new BusinessException("角色不存在");
        }

        SysRoleDetailVO vo = new SysRoleDetailVO();
        vo.setId(role.getId());
        vo.setRoleName(role.getRoleName());
        vo.setRoleCode(role.getRoleCode());
        vo.setDescription(role.getDescription());
        vo.setDeptId(role.getDeptId());
        if (role.getDeptId() != null) {
            SysDepartment dept = sysDepartmentService.getById(role.getDeptId());
            vo.setDeptName(dept != null ? dept.getName() : null);
        }
        vo.setSortOrder(role.getSortOrder());
        vo.setStatus(role.getStatus());
        vo.setCreateTime(role.getCreateTime());
        vo.setUserCount((long) sysUserRoleMapper.selectByRoleId(roleId).size());
        vo.setMenuCount((long) sysRoleMenuMapper.selectByRoleId(roleId).size());
        vo.setPermissionCount((long) sysRolePermissionMapper.selectByRoleId(roleId).size());
        return vo;
    }
}
