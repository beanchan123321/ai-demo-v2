package com.aidemo.api.monitor.service;

import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Service;

import javax.sql.DataSource;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 监控规则执行用户上下文加载器
 *
 * <p>监控规则由定时任务执行，没有登录会话。数据集 SQL 的系统参数
 * （CURRENT_USER_ID / CURRENT_USER_NAME / CURRENT_USER_DEPT / CURRENT_DEPT_AND_CHILDREN）
 * 依赖用户身份，因此每次调用数据集前都要以规则的执行用户加载完整上下文并随请求携带。</p>
 */
//@AI-GEN:2026-10-22 [NEW] by [GLM] CHB
//@AI-GEN:2026-11-29 [FIX] by [GLM] CHB ADV-152 Sonar：S1213 静态成员前移 / S1176 构造器与方法 Javadoc /
// S1142 返回收敛 / S109 列索引常量化 / S1774 三元拆解 / S2211 显式 RowMapper/RowCallbackHandler
@Slf4j
@Service
public class MonitorUserContextService {

    /** 用户上下文缓存时长：用户/部门变更需在 1 分钟内生效 */
    private static final long CACHE_MS = 60_000L;

    /** 管理员角色编码：超级管理员 + 系统管理员（等保三权分立） */
    //@AI-GEN:2026-10-27 [NEW] by [GLM] CHB
    private static final List<String> ADMIN_ROLE_CODES = List.of("SUPER_ADMIN", "SYS_ADMIN");

    /** sys_user 查询结果列索引（S109 常量化） */
    private static final int COL_ID = 1;
    private static final int COL_USERNAME = 2;
    private static final int COL_REAL_NAME = 3;
    private static final int COL_DEPARTMENT_ID = 4;

    private final JdbcTemplate jdbcTemplate;
    private final Map<Long, CacheEntry> cache = new ConcurrentHashMap<>();
    //@AI-GEN:2026-10-27 [NEW] by [GLM] CHB（管理员判定缓存：SYSTEM 类告警仅管理员可见，unread 为高频轮询接口）
    private final Map<Long, AdminEntry> adminCache = new ConcurrentHashMap<>();

    //@AI-GEN:2026-10-27 [NEW] by [GLM] CHB
    private record AdminEntry(boolean admin, long at) {
    }

    /**
     * 执行用户的数据范围
     *
     * @param userId   用户 ID
     * @param username 用户账号
     * @param realName 用户姓名
     * @param deptId   所属部门 ID
     * @param deptIds  本部门及全部下级部门 ID（按部门树递归展开）
     */
    public record UserScope(Long userId, String username, String realName, Long deptId, List<String> deptIds) {
    }

    private record CacheEntry(UserScope scope, long at) {
    }

    /**
     * 构造服务（基于数据源创建 JdbcTemplate）
     *
     * @param dataSource 主库数据源
     */
    //@AI-GEN:2026-10-27 [NEW] by [GLM] CHB
    public MonitorUserContextService(DataSource dataSource) {
        this.jdbcTemplate = new JdbcTemplate(dataSource);
    }

    /**
     * 加载执行用户上下文（60 秒缓存）
     *
     * @param userId 执行用户 ID
     * @return 用户上下文；用户不存在时返回 null（调用方给出明确错误，不静默降级）
     */
    public UserScope load(Long userId) {
        if (userId == null) {
            return null;
        }
        UserScope cachedScope = getCachedScope(userId);
        if (cachedScope != null) {
            return cachedScope;
        }
        return queryAndCache(userId);
    }

    /**
     * 读取未过期的用户上下文缓存
     *
     * @param userId 用户 ID
     * @return 缓存中的上下文；未命中或已过期返回 null
     */
    private UserScope getCachedScope(Long userId) {
        CacheEntry cached = cache.get(userId);
        if (cached != null && System.currentTimeMillis() - cached.at() < CACHE_MS) {
            return cached.scope();
        }
        return null;
    }

    /**
     * 查询用户并加载部门展开后写入缓存
     *
     * @param userId 用户 ID
     * @return 完整上下文；用户不存在时返回 null 且不写缓存
     */
    private UserScope queryAndCache(Long userId) {
        UserScope scope = queryUser(userId);
        if (scope == null) {
            log.warn("[MonitorUserContext] 执行用户不存在或已删除：userId={}", userId);
            return null;
        }
        List<String> deptIds;
        if (scope.deptId() == null) {
            deptIds = List.of();
        } else {
            deptIds = loadDeptAndChildren(scope.deptId());
        }
        UserScope fullScope = new UserScope(
                scope.userId(), scope.username(), scope.realName(), scope.deptId(), deptIds);
        cache.put(userId, new CacheEntry(fullScope, System.currentTimeMillis()));
        return fullScope;
    }

    /**
     * 判断用户是否管理员（超级管理员/系统管理员），结果缓存 60 秒。
     * SYSTEM 类告警事件（如日志死信）只对管理员开放，userId 为空视为非管理员。
     *
     * @param userId 待判定用户 ID
     * @return true=管理员；查询失败或非管理员返回 false
     */
    //@AI-GEN:2026-10-27 [NEW] by [GLM] CHB
    public boolean isAdminUser(Long userId) {
        if (userId == null) {
            return false;
        }
        AdminEntry cached = adminCache.get(userId);
        if (cached != null && System.currentTimeMillis() - cached.at() < CACHE_MS) {
            return cached.admin();
        }
        boolean admin = false;
        try {
            // ADV-152：ADMIN_ROLE_CODES 为编译期常量（List.of 固定值，必然匹配白名单正则），
            // 删除运行时逐次校验死分支；白名单保证由常量定义处静态保证
            String inClause = String.join(",", java.util.Collections.nCopies(ADMIN_ROLE_CODES.size(), "?"));
            //@AI-GEN:2026-10-27 [FIX] by [GLM] CHB（占位符逐个传参：userId + 每个角色编码，此前漏传角色参数导致判定恒失败）
            Object[] params = new Object[1 + ADMIN_ROLE_CODES.size()];
            params[0] = userId;
            for (int i = 0; i < ADMIN_ROLE_CODES.size(); i++) {
                params[1 + i] = ADMIN_ROLE_CODES.get(i);
            }
            Integer count = jdbcTemplate.queryForObject(
                    "SELECT COUNT(DISTINCT u.id) FROM sys_user.sys_user u "
                            + "JOIN sys_user.sys_user_role ur ON ur.user_id = u.id "
                            + "JOIN sys_user.sys_role r ON r.id = ur.role_id "
                            + "WHERE u.id = ? AND u.deleted = 0 AND r.role_code IN (" + inClause + ")",
                    Integer.class, params);
            admin = count != null && count > 0;
        } catch (Exception e) {
            log.warn("[MonitorUserContext] 管理员判定查询失败，按非管理员处理：userId={}, error={}", userId, e.getMessage());
        }
        adminCache.put(userId, new AdminEntry(admin, System.currentTimeMillis()));
        return admin;
    }

    /**
     * 查询用户基础信息（不含部门展开）
     *
     * @param userId 用户 ID
     * @return 用户基础上下文；不存在时返回 null
     */
    private UserScope queryUser(Long userId) {
        RowMapper<UserScope> rowMapper = (rs, rowNum) -> {
            Long deptId;
            if (rs.getObject(COL_DEPARTMENT_ID) == null) {
                deptId = null;
            } else {
                deptId = rs.getLong(COL_DEPARTMENT_ID);
            }
            return new UserScope(rs.getLong(COL_ID), rs.getString(COL_USERNAME), rs.getString(COL_REAL_NAME),
                    deptId, List.of());
        };
        List<UserScope> rows = jdbcTemplate.query(
                "SELECT id, username, IFNULL(real_name, '') AS real_name, department_id "
                        + "FROM sys_user.sys_user WHERE id = ? AND deleted = 0",
                rowMapper,
                userId);
        if (rows.isEmpty()) {
            return null;
        }
        return rows.get(0);
    }

    /**
     * 递归展开本部门及全部下级部门（含停用部门：历史数据仍归属这些部门）
     *
     * @param deptId 部门 ID
     * @return 部门 ID 列表；查询失败返回已收集部分（通常为空）
     */
    private List<String> loadDeptAndChildren(Long deptId) {
        List<String> ids = new ArrayList<>();
        RowCallbackHandler handler = rs -> {
            ids.add(rs.getString(1));
        };
        try {
            jdbcTemplate.query(
                    "WITH RECURSIVE dept_tree AS ("
                            + "  SELECT id FROM sys_user.sys_dept WHERE id = ? AND deleted = 0"
                            + "  UNION ALL"
                            + "  SELECT d.id FROM sys_user.sys_dept d"
                            + "  INNER JOIN dept_tree t ON d.parent_id = t.id WHERE d.deleted = 0"
                            + ") SELECT id FROM dept_tree",
                    handler,
                    deptId);
        } catch (Exception e) {
            log.warn("[MonitorUserContext] 部门树加载失败：deptId={}, error={}", deptId, e.getMessage());
        }
        return ids;
    }
}
