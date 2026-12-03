package com.aidemo.api.kb.common.org;

import com.aidemo.api.kb.base.entity.KbBase;
import com.aidemo.api.kb.base.entity.KbDocument;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;

/**
 * 基于 admin-api 微服务接口的组织数据权限与空间可见性判定服务。
 */
@Service
public class OrgScopeService {

    public record UserOrgScope(
            long userId,
            Long deptId,
            String deptName,
            Set<Long> ancestorDeptIds,
            Set<Long> subtreeDeptIds,
            Set<String> aclRoles,
            Map<Long, String> deptNameMap
    ) {}

    /** 部门索引：parentId 反查表 + 子部门邻接表 + 名称表（S3776 拆分用） */
    private record DeptIndex(
            Map<Long, Long> parentMap,
            Map<Long, List<Long>> childrenMap,
            Map<Long, String> nameMap
    ) {}

    /** 部门可见性集合：上级祖先链 + 本级及下级子树（S3776 拆分用） */
    private record DeptVisibility(Set<Long> ancestors, Set<Long> subtree) {}

    private final AdminApiClient adminApiClient;

    public OrgScopeService(AdminApiClient adminApiClient) {
        this.adminApiClient = adminApiClient;
    }

    public UserOrgScope resolveScope(long userId, Set<String> aclRoles) {
        AdminApiClient.UserProfileDto profile = adminApiClient.getUserProfile(userId);
        List<AdminApiClient.DeptDto> depts = adminApiClient.listEnabledDepts();
        Long deptId = profile != null ? profile.getDepartmentId() : null;
        String deptName = profile != null ? profile.getDepartmentName() : null;
        return buildScope(userId, deptId, deptName, depts, aclRoles);
    }

    /** 纯内存计算组织祖先与子孙集合（便于单元测试）。 */
    public static UserOrgScope buildScope(long userId,
                                          Long deptId,
                                          String deptName,
                                          List<AdminApiClient.DeptDto> depts,
                                          Set<String> aclRoles) {
        DeptIndex index = indexDepartments(depts);
        DeptVisibility visibility = (deptId != null && deptId > 0)
                ? computeVisibility(deptId, index) : new DeptVisibility(Set.of(), Set.of());
        String resolvedDeptName = deptName;
        if (!StringUtils.hasText(resolvedDeptName) && deptId != null) {
            resolvedDeptName = index.nameMap().get(deptId);
        }
        return new UserOrgScope(
                userId,
                deptId,
                resolvedDeptName,
                Collections.unmodifiableSet(visibility.ancestors()),
                Collections.unmodifiableSet(visibility.subtree()),
                aclRoles != null ? aclRoles : Set.of(),
                Collections.unmodifiableMap(index.nameMap())
        );
    }

    /** 部门列表索引化（S3776：自 buildScope 提取，语义不变） */
    private static DeptIndex indexDepartments(List<AdminApiClient.DeptDto> depts) {
        Map<Long, Long> parentMap = new HashMap<>();
        Map<Long, List<Long>> childrenMap = new HashMap<>();
        Map<Long, String> nameMap = new LinkedHashMap<>();
        if (depts != null) {
            for (AdminApiClient.DeptDto d : depts) {
                if (d.getId() == null) {
                    continue;
                }
                nameMap.put(d.getId(), d.getName());
                if (d.getParentId() != null && d.getParentId() > 0) {
                    parentMap.put(d.getId(), d.getParentId());
                    childrenMap.computeIfAbsent(d.getParentId(), k -> new ArrayList<>()).add(d.getId());
                }
            }
        }
        return new DeptIndex(parentMap, childrenMap, nameMap);
    }

    /** 沿父链收集祖先 + 自根 BFS 收集子树（S3776：自 buildScope 提取，语义不变） */
    private static DeptVisibility computeVisibility(Long deptId, DeptIndex index) {
        Set<Long> ancestors = new LinkedHashSet<>();
        Long cur = deptId;
        Set<Long> visitedUp = new HashSet<>();
        while (cur != null && cur > 0 && visitedUp.add(cur)) {
            ancestors.add(cur);
            cur = index.parentMap().get(cur);
        }
        Set<Long> subtree = collectSubtree(deptId, index.childrenMap());
        return new DeptVisibility(ancestors, subtree);
    }

    /** 自指定部门向下 BFS 收集子树部门集合（S134：自嵌套循环提取为单层方法） */
    private static Set<Long> collectSubtree(Long deptId, Map<Long, List<Long>> childrenMap) {
        Set<Long> subtree = new LinkedHashSet<>();
        Queue<Long> q = new ArrayDeque<>();
        q.add(deptId);
        while (!q.isEmpty()) {
            Long id = q.poll();
            if (subtree.add(id)) {
                q.addAll(childrenMap.getOrDefault(id, List.of()));
            }
        }
        return subtree;
    }

    /**
     * 知识库空间可见性判定：
     * 1. 创建人始终可见；
     * 2. acl_dept_ids、acl_user_ids、acl_roles 均为空时租户内公开；
     * 3. 否则命中指定人员、指定组织（含下级组织成员继承）或指定角色之一即可见。
     */
    public boolean isBaseVisible(KbBase base, UserOrgScope scope) {
        if (base == null || scope == null) {
            return false;
        }
        if (isCreatorVisible(base, scope)) {
            return true;
        }
        Set<Long> allowedDepts = resolveDeptSet(base.getAclDeptIdList(), base.getAclDeptIds());
        Set<Long> allowedUsers = parseIdSet(base.getAclUserIds());
        Set<String> allowedRoles = parseRoleSet(base.getAclRoles());
        if (isTenantPublic(allowedDepts, allowedUsers, allowedRoles)) {
            return true;
        }
        if (allowedUsers.contains(scope.userId())) {
            return true;
        }
        return matchesAnyAncestorDept(scope, allowedDepts) || matchesAnyAclRole(scope, allowedRoles);
    }

    /** 创建人始终可见 */
    private static boolean isCreatorVisible(KbBase base, UserOrgScope scope) {
        return base.getCreatedBy() != null && base.getCreatedBy() == scope.userId();
    }

    /** 三类 ACL 全空 = 租户内公开 */
    private static boolean isTenantPublic(Set<Long> allowedDepts, Set<Long> allowedUsers, Set<String> allowedRoles) {
        return allowedDepts.isEmpty() && allowedUsers.isEmpty() && allowedRoles.isEmpty();
    }

    /** 祖先部门命中 ACL 组织（含上级组织成员继承） */
    private static boolean matchesAnyAncestorDept(UserOrgScope scope, Set<Long> allowedDepts) {
        for (Long ancestor : scope.ancestorDeptIds()) {
            if (allowedDepts.contains(ancestor)) {
                return true;
            }
        }
        return false;
    }

    /** ACL 角色命中 */
    private static boolean matchesAnyAclRole(UserOrgScope scope, Set<String> allowedRoles) {
        for (String role : scope.aclRoles()) {
            if (allowedRoles.contains(role)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 文章可见性判定：
     * 1. 创建人始终可见；
     * 2. 本单位（直属部门相同）始终可见；
     * 3. 分享类型为 SELECTED_DEPTS 时，被分享单位成员可见（只读）。
     */
    public boolean isDocReadable(KbDocument doc, UserOrgScope scope) {
        if (doc == null || scope == null) {
            return false;
        }
        if (doc.getCreatedBy() != null && doc.getCreatedBy() == scope.userId()) {
            return true;
        }
        if (doc.getDeptId() != null && scope.deptId() != null && doc.getDeptId().equals(scope.deptId())) {
            return true;
        }
        if ("SELECTED_DEPTS".equalsIgnoreCase(doc.getShareType()) && scope.deptId() != null) {
            Set<Long> sharedDepts = resolveDeptSet(doc.getAclDeptIdList(), doc.getAclDeptIds());
            return sharedDepts.contains(scope.deptId());
        }
        return false;
    }

    private static Set<Long> resolveDeptSet(List<Long> idList, String csv) {
        if (idList != null && !idList.isEmpty()) {
            return new LinkedHashSet<>(idList);
        }
        return parseIdSet(csv);
    }

    /**
     * 文章修改/删除权限判定：仅限本人创建，或同单位（直属部门相同）的文章可修改或删除。
     */
    public boolean isDocWritable(KbDocument doc, UserOrgScope scope) {
        if (doc == null || scope == null) {
            return false;
        }
        if (doc.getCreatedBy() != null && doc.getCreatedBy() == scope.userId()) {
            return true;
        }
        return doc.getDeptId() != null && scope.deptId() != null && doc.getDeptId().equals(scope.deptId());
    }

    public static Set<Long> parseIdSet(String csv) {
        if (!StringUtils.hasText(csv)) {
            return Set.of();
        }
        Set<Long> set = new LinkedHashSet<>();
        for (String part : csv.split(",")) {
            String trimmed = part.trim();
            if (!trimmed.isEmpty()) {
                try {
                    set.add(Long.parseLong(trimmed));
                } catch (NumberFormatException ignored) {
                    // ignore malformed token
                }
            }
        }
        return set;
    }

    public static List<Long> parseIdList(String csv) {
        return new ArrayList<>(parseIdSet(csv));
    }

    public static String joinIds(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return null;
        }
        Set<Long> unique = new LinkedHashSet<>();
        for (Long id : ids) {
            if (id != null && id > 0) {
                unique.add(id);
            }
        }
        if (unique.isEmpty()) {
            return null;
        }
        return String.join(",", unique.stream().map(String::valueOf).toList());
    }

    private static Set<String> parseRoleSet(String csv) {
        if (!StringUtils.hasText(csv)) {
            return Set.of();
        }
        Set<String> set = new LinkedHashSet<>();
        for (String part : csv.split(",")) {
            String trimmed = part.trim();
            if (!trimmed.isEmpty()) {
                set.add(trimmed);
            }
        }
        return set;
    }
}
