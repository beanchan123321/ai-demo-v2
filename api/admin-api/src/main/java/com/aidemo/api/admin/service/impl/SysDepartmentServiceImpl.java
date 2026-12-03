// Sonar S8688：.now() 显式传入项目统一时区 TimeZones.CN
package com.aidemo.api.admin.service.impl;

import com.aidemo.api.admin.entity.SysDepartment;
import com.aidemo.api.admin.entity.SysRole;
import com.aidemo.api.admin.entity.SysUser;
import com.aidemo.api.admin.mapper.SysDepartmentMapper;
import com.aidemo.api.admin.mapper.SysRoleMapper;
import com.aidemo.api.admin.mapper.SysUserMapper;
import com.aidemo.api.admin.mapper.SysUserRoleMapper;
import com.aidemo.api.admin.service.SysDepartmentService;
import com.aidemo.api.admin.vo.SysDepartmentRequest;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.util.IdUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import com.aidemo.common.util.TimeZones;
import com.aidemo.common.util.SqlLikeEscape;

/**
 * 部门管理 Service 实现
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SysDepartmentServiceImpl implements SysDepartmentService {

    private final SysDepartmentMapper departmentMapper;
    private final SysUserMapper userMapper;
    private final SysUserRoleMapper userRoleMapper;
    private final SysRoleMapper roleMapper;

    @Override
    public List<Map<String, Object>> getDepartmentTree() {
        log.info("[getDepartmentTree] 获取部门树形结构");
        List<SysDepartment> allDepts = departmentMapper.selectAll();
        List<Map<String, Object>> tree = buildTree(allDepts, 0L);
        log.info("[getDepartmentTree] 获取部门树完成, 共 {} 个根节点", tree.size());
        return tree;
    }

    @Override
    public SysDepartment getById(Long id) {
        log.info("根据ID查询部门: {}", id);
        return departmentMapper.selectById(id);
    }

    @Override
    public List<SysDepartment> list(String name, Integer status) {
        log.info("查询部门列表: name={}, status={}", name, status);
        // COD-SQL-04：LIKE 模糊字段预转义（%/_/反斜杠 按字面匹配，XML 已配 ESCAPE）
        return departmentMapper.selectList(SqlLikeEscape.escape(name), status);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean save(SysDepartmentRequest request) {
        log.info("新增部门: {}", request.getName());

        // VO → 实体拷贝在 Service 层完成：VO 不含 deleted/createTime 等内部字段，杜绝外部注入
        SysDepartment department = new SysDepartment();
        BeanUtils.copyProperties(request, department);

        // 校验上级部门是否存在
        if (department.getParentId() != null && department.getParentId() > 0) {
            SysDepartment parent = departmentMapper.selectById(department.getParentId());
            if (parent == null) {
                throw new BusinessException("上级部门不存在");
            }
        }

        department.setId(IdUtil.nextId());
        department.setDeleted(0);
        department.setCreateTime(LocalDateTime.now(TimeZones.CN));
        department.setUpdateTime(LocalDateTime.now(TimeZones.CN));
        if (department.getStatus() == null) {
            department.setStatus(1);
        }
        if (department.getSortOrder() == null) {
            department.setSortOrder(0);
        }

        boolean success = departmentMapper.insert(department) > 0;
        log.info("新增部门结果: {}, id={}", success, department.getId());
        return success;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean updateById(Long id, SysDepartmentRequest request) {
        log.info("更新部门: id={}", id);

        SysDepartment exist = departmentMapper.selectById(id);
        if (exist == null) {
            throw new BusinessException("部门不存在");
        }

        SysDepartment department = new SysDepartment();
        BeanUtils.copyProperties(request, department);
        department.setId(id);

        department.setUpdateTime(LocalDateTime.now(TimeZones.CN));
        boolean success = departmentMapper.updateById(department) > 0;
        log.info("更新部门结果: {}", success);
        return success;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean removeById(Long id) {
        log.info("删除部门: id={}", id);

        // 检查是否有子部门
        int childCount = departmentMapper.countByParentId(id);
        if (childCount > 0) {
            throw new BusinessException("该部门下还有子部门，无法删除");
        }

        boolean success = departmentMapper.deleteById(id) > 0;
        log.info("删除部门结果: {}", success);
        return success;
    }

    @Override
    public List<Long> getVisibleDepartmentIds(Long userId) {
        if (userId == null || userId <= 0) {
            return List.of();
        }
        SysUser user = userMapper.selectById(userId);
        if (user == null) {
            return List.of();
        }
        List<SysDepartment> allDepts = departmentMapper.selectAll();
        if (allDepts == null || allDepts.isEmpty()) {
            return List.of();
        }
        if (isSuperAdmin(userId)) {
            return allDepts.stream()
                    .map(SysDepartment::getId)
                    .filter(Objects::nonNull)
                    .toList();
        }
        Long rootDeptId = user.getDepartmentId();
        if (rootDeptId == null || rootDeptId <= 0) {
            return List.of();
        }
        return collectDescendantDepartments(allDepts, rootDeptId);
    }

    private List<Long> collectDescendantDepartments(List<SysDepartment> allDepts, Long rootDeptId) {
        Map<Long, List<Long>> childrenByParent = new LinkedHashMap<>();
        for (SysDepartment dept : allDepts) {
            if (dept.getId() != null && dept.getParentId() != null) {
                childrenByParent.computeIfAbsent(dept.getParentId(), k -> new ArrayList<>()).add(dept.getId());
            }
        }
        Set<Long> visible = new LinkedHashSet<>();
        Deque<Long> queue = new ArrayDeque<>();
        queue.add(rootDeptId);
        while (!queue.isEmpty()) {
            Long current = queue.poll();
            if (visible.add(current)) {
                List<Long> children = childrenByParent.get(current);
                if (children != null) {
                    queue.addAll(children);
                }
            }
        }
        return new ArrayList<>(visible);
    }

    private boolean isSuperAdmin(Long userId) {
        if (userId == 1L) {
            return true;
        }
        List<Long> roleIds = userRoleMapper.selectRoleIdsByUserId(userId);
        if (roleIds == null || roleIds.isEmpty()) {
            return false;
        }
        List<SysRole> roles = roleMapper.selectByIds(roleIds);
        return roles != null && roles.stream()
                .anyMatch(r -> "SUPER_ADMIN".equalsIgnoreCase(r.getRoleCode()));
    }

    /**
     * 递归构建部门树
     */
    private static List<Map<String, Object>> buildTree(List<SysDepartment> allDepts, Long parentId) {
        return allDepts.stream()
                .filter(d -> parentId.equals(d.getParentId()))
                .map(d -> {
                    Map<String, Object> node = new LinkedHashMap<>();
                    node.put("id", d.getId());
                    node.put("deptCode", d.getDeptCode());
                    node.put("parentId", d.getParentId());
                    node.put("name", d.getName());
                    node.put("sortOrder", d.getSortOrder());
                    node.put("leader", d.getLeader());
                    node.put("phone", d.getPhone());
                    node.put("email", d.getEmail());
                    node.put("deptType", d.getDeptType());
                    node.put("status", d.getStatus());
                    node.put("createTime", d.getCreateTime());
                    List<Map<String, Object>> children = buildTree(allDepts, d.getId());
                    if (!children.isEmpty()) {
                        node.put("children", children);
                    }
                    return node;
                })
                .collect(Collectors.toList());
    }
}
