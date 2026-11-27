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
        Set<Long> ancestors = new LinkedHashSet<>();
        Set<Long> subtree = new LinkedHashSet<>();
        if (deptId != null && deptId > 0) {
            Long cur = deptId;
            Set<Long> visitedUp = new HashSet<>();
            while (cur != null && cur > 0 && visitedUp.add(cur)) {
                ancestors.add(cur);
                cur = parentMap.get(cur);
            }
            Queue<Long> q = new ArrayDeque<>();
            q.add(deptId);
            while (!q.isEmpty()) {
                Long id = q.poll();
                if (subtree.add(id)) {
                    for (Long child : childrenMap.getOrDefault(id, List.of())) {
                        q.add(child);
                    }
                }
            }
        }
        String resolvedDeptName = deptName;
        if (!StringUtils.hasText(resolvedDeptName) && deptId != null) {
            resolvedDeptName = nameMap.get(deptId);
        }
        return new UserOrgScope(
                userId,
                deptId,
                resolvedDeptName,
                Collections.unmodifiableSet(ancestors),
                Collections.unmodifiableSet(subtree),
                aclRoles != null ? aclRoles : Set.of(),
                Collections.unmodifiableMap(nameMap)
        );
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
        if (base.getCreatedBy() != null && base.getCreatedBy() == scope.userId()) {
            return true;
        }
        Set<Long> allowedDepts = parseIdSet(base.getAclDeptIds());
        Set<Long> allowedUsers = parseIdSet(base.getAclUserIds());
        Set<String> allowedRoles = parseRoleSet(base.getAclRoles());
        if (allowedDepts.isEmpty() && allowedUsers.isEmpty() && allowedRoles.isEmpty()) {
            return true;
        }
        if (allowedUsers.contains(scope.userId())) {
            return true;
        }
        for (Long ancestor : scope.ancestorDeptIds()) {
            if (allowedDepts.contains(ancestor)) {
                return true;
            }
        }
        for (String role : scope.aclRoles()) {
            if (allowedRoles.contains(role)) {
                return true;
            }
        }
        return false;
    }

    /**
     * 文章可见性判定：仅本人创建的文章，或所属组织在本人本级及下级组织内的文章可见。
     */
    public boolean isDocReadable(KbDocument doc, UserOrgScope scope) {
        if (doc == null || scope == null) {
            return false;
        }
        if (doc.getCreatedBy() != null && doc.getCreatedBy() == scope.userId()) {
            return true;
        }
        return doc.getDeptId() != null && scope.subtreeDeptIds().contains(doc.getDeptId());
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
