//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S8688：.now() 显式传入项目统一时区 TimeZones.CN
//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB - SEC-024 批量插入：syncGroupRoles/syncUserGroups 循环单条 insert 改单条语句 foreach 批量
//@AI-GEN:2026-11-15 [NEW] by [GLM] CHB - 角色组越权检查支撑：新增 getGroupGrantedRoleIds 批量解析组授予角色（COD-AUTH-03，用户改绑角色组前置校验）
package com.aidemo.api.admin.service.impl;

import com.aidemo.api.admin.entity.SysDepartment;
import com.aidemo.api.admin.entity.SysRole;
import com.aidemo.api.admin.entity.SysRoleGroup;
import com.aidemo.api.admin.mapper.SysRoleGroupMapper;
import com.aidemo.api.admin.mapper.SysRoleGroupRoleMapper;
import com.aidemo.api.admin.mapper.SysRoleMapper;
import com.aidemo.api.admin.mapper.SysUserRoleGroupMapper;
import com.aidemo.api.admin.service.SysDepartmentService;
import com.aidemo.api.admin.service.SysRoleGroupService;
import com.aidemo.api.admin.vo.SysRoleGroupDetailVO;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.result.PageResult;
import com.aidemo.common.util.IdUtil;
import com.aidemo.common.util.PageBounds;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import com.aidemo.common.util.TimeZones;
import com.aidemo.common.util.SqlLikeEscape;

/**
 * 角色组 Service 实现类
 * 角色组变更（编辑成员/删除/用户分配变更）后，反查受影响用户并删除
 * auth:permissions:{userId} 缓存，下一次请求即按最新组员关系重建权限
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SysRoleGroupServiceImpl implements SysRoleGroupService {

    private static final String PERMISSION_CACHE_PREFIX = "auth:permissions:";

    private final SysRoleGroupMapper sysRoleGroupMapper;
    private final SysRoleGroupRoleMapper sysRoleGroupRoleMapper;
    private final SysUserRoleGroupMapper sysUserRoleGroupMapper;
    private final SysRoleMapper sysRoleMapper;
    private final SysDepartmentService sysDepartmentService;
    private final StringRedisTemplate redisTemplate;

    @Override
    public SysRoleGroup getById(Long id) {
        return sysRoleGroupMapper.selectById(id);
    }

    @Override
    public PageResult<SysRoleGroup> page(Integer pageNum, Integer pageSize, String keyword, Long deptId) {
        log.info("分页查询角色组, pageNum: {}, pageSize: {}, keyword: {}, deptId: {}", pageNum, pageSize, keyword, deptId);
        // 【等保2.0 B3-3】分页参数钳制：防一次拉全表与 offset int 溢出
        int pn = PageBounds.safePageNum(pageNum);
        int ps = PageBounds.safePageSize(pageSize);
        int offset = PageBounds.safeOffset(pn, ps);
        //@AI-GEN:2026-11-19 [FIX] by [GLM] CHB COD-SQL-04：LIKE 模糊字段预转义（%/_/反斜杠 按字面匹配，XML 已配 ESCAPE）
        String escKeyword = SqlLikeEscape.escape(keyword);
        List<SysRoleGroup> records = sysRoleGroupMapper.selectPage(escKeyword, deptId, offset, ps);
        long total = sysRoleGroupMapper.countList(escKeyword, deptId);
        return PageResult.of(records, total, pn, ps);
    }

    @Override
    public List<SysRoleGroup> listAll() {
        return sysRoleGroupMapper.selectList();
    }

    @Override
    public SysRoleGroupDetailVO getDetail(Long groupId) {
        log.info("查询角色组详情, groupId: {}", groupId);
        SysRoleGroup group = sysRoleGroupMapper.selectById(groupId);
        if (group == null) {
            throw new BusinessException("角色组不存在");
        }

        SysRoleGroupDetailVO vo = new SysRoleGroupDetailVO();
        vo.setId(group.getId());
        vo.setGroupName(group.getGroupName());
        vo.setGroupCode(group.getGroupCode());
        vo.setDescription(group.getDescription());
        vo.setDeptId(group.getDeptId());
        vo.setSortOrder(group.getSortOrder());
        vo.setStatus(group.getStatus());
        vo.setCreateTime(group.getCreateTime());
        if (group.getDeptId() != null) {
            SysDepartment dept = sysDepartmentService.getById(group.getDeptId());
            vo.setDeptName(dept != null ? dept.getName() : null);
        }

        // 组内角色（含单位名称）
        List<Long> roleIds = sysRoleGroupRoleMapper.selectRoleIdsByGroupId(groupId);
        Map<Long, SysRole> roleMap = loadRoleMap(roleIds);
        Map<Long, String> deptNameCache = new HashMap<>();
        List<SysRoleGroupDetailVO.RoleItem> roleItems = new ArrayList<>();
        for (Long roleId : roleIds) {
            SysRole role = roleMap.get(roleId);
            if (role == null) {
                continue;
            }
            SysRoleGroupDetailVO.RoleItem item = new SysRoleGroupDetailVO.RoleItem();
            item.setRoleId(role.getId());
            item.setRoleName(role.getRoleName());
            item.setRoleCode(role.getRoleCode());
            item.setDeptId(role.getDeptId());
            item.setStatus(role.getStatus());
            item.setDeptName(resolveDeptName(role.getDeptId(), deptNameCache));
            roleItems.add(item);
        }
        vo.setRoles(roleItems);

        // 关联用户数
        List<Long> userIds = sysUserRoleGroupMapper.selectUserIdsByGroupIds(List.of(groupId));
        vo.setUserCount((long) userIds.size());
        return vo;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean save(SysRoleGroup group, List<Long> roleIds) {
        log.info("操作: 新增角色组, name: {}", group.getGroupName());
        checkGroupNameUnique(group.getGroupName(), null);

        group.setId(IdUtil.nextId());
        if (group.getDeleted() == null) {
            group.setDeleted(0);
        }
        if (group.getStatus() == null) {
            group.setStatus(1);
        }
        LocalDateTime now = LocalDateTime.now(TimeZones.CN);
        group.setCreateTime(now);
        group.setUpdateTime(now);
        boolean result = sysRoleGroupMapper.insert(group) > 0;
        if (result) {
            syncGroupRoles(group.getId(), roleIds);
        }
        log.info("新增角色组结果: {}, id: {}", result ? "成功" : "失败", group.getId());
        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean updateById(SysRoleGroup group, List<Long> roleIds) {
        log.info("操作: 更新角色组, id: {}, name: {}", group.getId(), group.getGroupName());
        SysRoleGroup exist = sysRoleGroupMapper.selectById(group.getId());
        if (exist == null) {
            throw new BusinessException("角色组不存在");
        }
        checkGroupNameUnique(group.getGroupName(), group.getId());

        group.setUpdateTime(LocalDateTime.now(TimeZones.CN));
        boolean result = sysRoleGroupMapper.updateById(group) > 0;
        if (result) {
            syncGroupRoles(group.getId(), roleIds);
            evictUserPermissions(List.of(group.getId()));
        }
        log.info("更新角色组结果: {}, id: {}", result ? "成功" : "失败", group.getId());
        return result;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean removeById(Long groupId) {
        return removeByIds(List.of(groupId));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean removeByIds(List<Long> groupIds) {
        if (groupIds == null || groupIds.isEmpty()) {
            throw new BusinessException("请选择要删除的角色组");
        }
        log.info("操作: 删除角色组, ids: {}", groupIds);
        // 先反查受影响用户再删关联，保证缓存失效覆盖到被移除的用户
        evictUserPermissions(groupIds);
        int result = sysRoleGroupMapper.deleteByIds(groupIds);
        sysRoleGroupRoleMapper.deleteByGroupIds(groupIds);
        sysUserRoleGroupMapper.deleteByGroupIds(groupIds);
        log.info("删除角色组结果: {}, 共 {} 个", result > 0 ? "成功" : "失败", groupIds.size());
        return result > 0;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void syncUserGroups(Long userId, List<Long> groupIds) {
        sysUserRoleGroupMapper.deleteByUserId(userId);
        if (groupIds != null && !groupIds.isEmpty()) {
            List<Long> distinct = new ArrayList<>(new LinkedHashSet<>(groupIds));
            // SEC-024 批量化：单条语句 foreach，消除循环 N+1
            sysUserRoleGroupMapper.batchInsert(userId, distinct);
            log.info("同步用户角色组, userId: {}, groupIds: {}", userId, distinct);
        }
        // 用户自己的权限缓存立即失效，下次请求按新组重建
        redisTemplate.delete(PERMISSION_CACHE_PREFIX + userId);
    }

    @Override
    public List<Long> getUserGroupIds(Long userId) {
        List<Long> groupIds = sysUserRoleGroupMapper.selectGroupIdsByUserId(userId);
        return groupIds != null ? groupIds : Collections.emptyList();
    }

    /**
     * 【2026-11-15 FIX COD-AUTH-03】批量解析角色组授予的角色 ID（去重并集）。
     * 供用户改绑角色组入口的越权检查（syncUserGroups 前校验目标组授予的角色不高于操作人）：
     * 单条 IN 查询替代逐组循环打库。
     */
    @Override
    public List<Long> getGroupGrantedRoleIds(java.util.Collection<Long> groupIds) {
        if (groupIds == null || groupIds.isEmpty()) {
            return Collections.emptyList();
        }
        List<Long> distinct = new ArrayList<>(new LinkedHashSet<>(groupIds));
        List<Long> roleIds = sysRoleGroupRoleMapper.selectRoleIdsByGroupIds(distinct);
        return roleIds != null ? roleIds : Collections.emptyList();
    }

    /**
     * 校验角色组名称唯一（排除自身）
     */
    private void checkGroupNameUnique(String groupName, Long excludeId) {
        SysRoleGroup exist = sysRoleGroupMapper.selectByGroupName(groupName);
        if (exist != null && !exist.getId().equals(excludeId)) {
            throw new BusinessException("角色组名称已存在");
        }
    }

    /**
     * 全量覆盖角色组成员角色
     */
    private void syncGroupRoles(Long groupId, List<Long> roleIds) {
        sysRoleGroupRoleMapper.deleteByGroupId(groupId);
        if (roleIds != null && !roleIds.isEmpty()) {
            List<Long> distinct = new ArrayList<>(new LinkedHashSet<>(roleIds));
            // SEC-024 批量化：单条语句 foreach，消除循环 N+1
            sysRoleGroupRoleMapper.batchInsert(groupId, distinct);
            log.info("同步角色组成员, groupId: {}, roleIds: {}", groupId, distinct);
        }
    }

    /**
     * 失效角色组关联用户的权限缓存
     */
    private void evictUserPermissions(List<Long> groupIds) {
        if (groupIds == null || groupIds.isEmpty()) {
            return;
        }
        List<Long> userIds = sysUserRoleGroupMapper.selectUserIdsByGroupIds(groupIds);
        for (Long userId : userIds) {
            redisTemplate.delete(PERMISSION_CACHE_PREFIX + userId);
        }
        if (!userIds.isEmpty()) {
            log.info("已失效角色组关联用户的权限缓存, groupIds: {}, 受影响用户数: {}", groupIds, userIds.size());
        }
    }

    private Map<Long, SysRole> loadRoleMap(List<Long> roleIds) {
        if (roleIds == null || roleIds.isEmpty()) {
            return Collections.emptyMap();
        }
        Set<Long> idSet = new LinkedHashSet<>(roleIds);
        return sysRoleMapper.selectList(null).stream()
                .filter(role -> idSet.contains(role.getId()))
                .collect(Collectors.toMap(SysRole::getId, Function.identity()));
    }

    private String resolveDeptName(Long deptId, Map<Long, String> cache) {
        if (deptId == null) {
            return null;
        }
        return cache.computeIfAbsent(deptId, id -> {
            SysDepartment dept = sysDepartmentService.getById(id);
            return dept != null ? dept.getName() : null;
        });
    }
}
