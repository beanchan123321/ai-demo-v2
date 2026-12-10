// Sonar S8688：.now() 显式传入项目统一时区 TimeZones.CN
// SEC-014 并发会话上限：登录成功注册会话（Redis ZSet session:reg:{userId}，member=refreshToken，score=时间戳），max-sessions-per-user>0 时裁剪最旧会话并吊销其 Refresh Token；默认 0=不限制保持现状
package com.aidemo.api.admin.service;

import com.aidemo.api.admin.config.AdminSecurityProperties;
import com.aidemo.api.admin.entity.SysPermission;
import com.aidemo.api.admin.entity.SysRole;
import com.aidemo.api.admin.entity.SysUser;
import com.aidemo.api.admin.mapper.SysMenuMapper;
import com.aidemo.api.admin.mapper.SysPermissionMapper;
import com.aidemo.api.admin.mapper.SysRoleMapper;
import com.aidemo.api.admin.mapper.SysUserRoleMapper;
import com.aidemo.common.config.SecurityProperties;
import com.aidemo.common.util.JwtService;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Set;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import java.util.Collections;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import com.aidemo.common.util.TimeZones;

/**
 * Token管理Service - 登录成功后生成JWT并存储菜单权限+按钮权限到Redis
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TokenService {

    private final StringRedisTemplate redisTemplate;
    private final JwtService jwtService;
    /** 构造器注入 Spring 容器中 JacksonWebConfig 提供的 ObjectMapper，避免私有 new 破坏统一序列化配置 */
    private final ObjectMapper objectMapper;
    private final SysMenuMapper sysMenuMapper;
    private final SysPermissionMapper sysPermissionMapper;
    private final SecurityProperties securityProperties;
    /** 【SEC-014】模块级安全属性（max-sessions-per-user，默认 0=不限制） */
    private final AdminSecurityProperties adminSecurityProperties;
    private SysUserRoleMapper sysUserRoleMapper;
    private SysRoleMapper sysRoleMapper;

    @Autowired(required = false)
    public void setSysUserRoleMapper(SysUserRoleMapper sysUserRoleMapper) {
        this.sysUserRoleMapper = sysUserRoleMapper;
    }

    @Autowired(required = false)
    public void setSysRoleMapper(SysRoleMapper sysRoleMapper) {
        this.sysRoleMapper = sysRoleMapper;
    }

    /** Redis中存储权限数据的key前缀 */
    private static final String PERMISSION_PREFIX = "auth:permissions:";
    /**
     * 权限数据过期时间（7 天）。
     * 与 Refresh Token 有效期（REFRESH_TOKEN_EXPIRE_DAYS=7d）对齐：权限快照属于会话状态，
     * 若 TTL（旧值 24h）短于"Access 4h + Refresh 7d"的会话生命周期，长会话后段会因快照过期
     * 出现权限抖动；对齐后由登出/权限变更时主动失效（evict/invalidate）兜底。
     */
    private static final long PERMISSION_EXPIRE_DAYS = 7;
    /** Refresh Token Redis key 前缀 */
    private static final String REFRESH_TOKEN_PREFIX = "auth:refresh:";
    /** Refresh Token 按用户索引的 Redis key 前缀（用于按用户整体吊销） */
    private static final String REFRESH_TOKEN_USER_INDEX_PREFIX = "auth:refresh-ids:";
    /** Refresh Token 有效期：7天 */
    private static final long REFRESH_TOKEN_EXPIRE_DAYS = 7;
    /** 【SEC-014】按用户会话注册表 ZSet key 前缀（member=refreshToken, score=登录时间戳） */
    private static final String SESSION_REGISTRY_PREFIX = "session:reg:";

    /**
     * 生成JWT，存储权限到Redis，并返回完整权限数据
     *
     * @param user 用户对象
     * @return 包含token和完整权限数据的对象
     */
    public PermissionResult createTokenWithPermissions(SysUser user) {
        return createTokenWithPermissions(user.getId(), user.getUsername(),
                mustChangePassword(user));
    }

    /**
     * 生成JWT，存储权限到Redis，并返回完整权限数据
     * 直接使用userId查询菜单和权限，各一次查询
     */
    public PermissionResult createTokenWithPermissions(Long userId, String username) {
        return createTokenWithPermissions(userId, username, false);
    }

    private PermissionResult createTokenWithPermissions(Long userId, String username, boolean mustChangePwd) {
        // 1. 生成JWT (身份凭证，不存权限)
        String jwt = jwtService.generateToken(userId, username);

        // 2. 直接通过userId查询菜单路径和权限（各一次查询）
        List<String> menuPaths = getUserMenuPaths(userId);
        List<SysPermission> permissions = getUserPermissions(userId);
        List<String> permCodes = permissions.stream()
                .map(SysPermission::getPermCode)
                .filter(Objects::nonNull)
                .distinct()
                .collect(Collectors.toList());
        List<String> apiPaths = permissions.stream()
                .map(SysPermission::getApiPath)
                .filter(Objects::nonNull)
                .filter(p -> !p.isEmpty())
                .distinct()
                .collect(Collectors.toList());

        // 3. 将菜单路径+权限编码+API路径+强制改密标记按userId存入Redis
        storePermissions(userId, menuPaths, permCodes, apiPaths, getUserRoleCodes(userId), mustChangePwd);

        // 4. 生成 Refresh Token（UUID），存储到 Redis，有效期 7 天
        String refreshToken = createRefreshToken(userId, username);

        // 5. 【SEC-014】并发会话上限：>0 时注册本次会话并裁剪最旧会话（默认 0=不限制）
        enforceSessionLimit(userId, refreshToken);

        log.info("JWT+Redis: userId={}, username={}, 菜单权限数={}, 权限编码数={}, API路径数={}, mustChangePwd={}",
                userId, username, menuPaths.size(), permCodes.size(), apiPaths.size(), mustChangePwd);
        return new PermissionResult(jwt, refreshToken, permCodes, apiPaths, menuPaths, mustChangePwd);
    }

    // ========== 权限结果封装 ==========

    /**
     * 权限结果 - 包含token和完整的权限数据
     */
    public static class PermissionResult {
        private final String token;
        private final String refreshToken;
        private final List<String> permCodes;
        private final List<String> apiPaths;
        private final List<String> menuPaths;
        private final boolean mustChangePwd;

        public PermissionResult(String token, String refreshToken, List<String> permCodes,
                                List<String> apiPaths, List<String> menuPaths) {
            this(token, refreshToken, permCodes, apiPaths, menuPaths, false);
        }

        public PermissionResult(String token, String refreshToken, List<String> permCodes,
                                List<String> apiPaths, List<String> menuPaths, boolean mustChangePwd) {
            this.token = token;
            this.refreshToken = refreshToken;
            this.permCodes = permCodes;
            this.apiPaths = apiPaths;
            this.menuPaths = menuPaths;
            this.mustChangePwd = mustChangePwd;
        }

        public String getToken() { return token; }
        public String getRefreshToken() { return refreshToken; }
        public List<String> getPermCodes() { return permCodes; }
        public List<String> getApiPaths() { return apiPaths; }
        public List<String> getMenuPaths() { return menuPaths; }
        public boolean isMustChangePwd() { return mustChangePwd; }
    }

    /**
     * 将菜单路径+按钮权限数据+强制改密标记按userId存入Redis。
     * mustChangePwd 由 admin-auth 的 checkPermission 读取并强制拦截（仅放行改密/登出）。
     */
    private void storePermissions(Long userId, List<String> menuPaths,
                                   List<String> permCodes, List<String> apiPaths,
                                   List<String> roleCodes, boolean mustChangePwd) {
        try {
            String key = PERMISSION_PREFIX + userId;
            Map<String, Object> data = new HashMap<>();
            data.put("menuPaths", menuPaths);
            data.put("permCodes", permCodes);
            data.put("apiPaths", apiPaths);
            data.put("roleCodes", roleCodes != null ? roleCodes : Collections.emptyList());
            data.put("mustChangePwd", mustChangePwd);
            String json = objectMapper.writeValueAsString(data);
            redisTemplate.opsForValue().set(key, json, PERMISSION_EXPIRE_DAYS, TimeUnit.DAYS);
            log.debug("权限数据已存入Redis, userId={}, menuPaths={}, permCodes={}, apiPaths={}, roleCodes={}, mustChangePwd={}",
                    userId, menuPaths.size(), permCodes.size(), apiPaths.size(),
                    roleCodes == null ? 0 : roleCodes.size(), mustChangePwd);
        } catch (Exception e) {
            log.error("存储权限数据到Redis失败: {}", e.getMessage(), e);
        }
    }

    private List<String> getUserRoleCodes(Long userId) {
        if (userId == null || sysUserRoleMapper == null || sysRoleMapper == null) {
            return Collections.emptyList();
        }
        List<Long> roleIds = sysUserRoleMapper.selectRoleIdsByUserId(userId);
        if (roleIds == null || roleIds.isEmpty()) {
            return Collections.emptyList();
        }
        List<SysRole> roles = sysRoleMapper.selectByIds(roleIds);
        if (roles == null || roles.isEmpty()) {
            return Collections.emptyList();
        }
        return roles.stream()
                .filter(r -> r != null && (r.getStatus() == null || r.getStatus() == 1))
                .map(SysRole::getRoleCode)
                .filter(c -> c != null && !c.isBlank())
                .distinct()
                .collect(Collectors.toList());
    }

    /**
     * 根据用户ID查询其所有角色的按钮权限（一次查询）
     */
    private List<SysPermission> getUserPermissions(Long userId) {
        List<SysPermission> permissions = sysPermissionMapper.selectByUserId(userId);
        return permissions != null ? permissions : Collections.emptyList();
    }

    /**
     * 对外提供用户有效权限列表（按角色与角色组聚合去重后的最终权限）
     */
    public List<SysPermission> listUserPermissions(Long userId) {
        return userId == null ? Collections.emptyList() : getUserPermissions(userId);
    }

    /**
     * 查询菜单ID到菜单名称映射（供权限按功能模块分组展示）
     */
    public Map<Long, String> getMenuNameMap() {
        List<com.aidemo.api.admin.entity.SysMenu> menus = sysMenuMapper.selectList();
        if (menus == null || menus.isEmpty()) {
            return Collections.emptyMap();
        }
        Map<Long, String> map = new HashMap<>();
        for (var m : menus) {
            if (m != null && m.getId() != null && m.getMenuName() != null) {
                map.put(m.getId(), m.getMenuName());
            }
        }
        return map;
    }

    /**
     * 根据用户ID查询其所有角色的菜单路径（一次查询）
     */
    private List<String> getUserMenuPaths(Long userId) {
        List<String> paths = sysMenuMapper.selectPathsByUserId(userId);
        return paths != null ? paths : Collections.emptyList();
    }

    // ========== 按钮级权限校验 ==========

    /**
     * 【等保2.0】按钮级权限后端二次校验：网关仅按 api_path 前缀授权，
     * 同一 api_path 下的高危按钮操作（重置密码/删除/禁用）必须核对具体权限编码。
     *
     * @param userId   操作人ID（网关注入的 X-User-Id）
     * @param permCode 权限编码（如 user:reset-password）
     * @return true=操作人拥有该按钮权限
     */
    public boolean hasPermissionCode(Long userId, String permCode) {
        if (userId == null || permCode == null) {
            return false;
        }
        List<SysPermission> permissions = getUserPermissions(userId);
        return permissions.stream().anyMatch(p -> permCode.equals(p.getPermCode()));
    }

    // ========== 会话吊销 ==========

    /**
     * 【SEC-014】并发会话上限（配置门控，默认 0=不限制保持现状）。
     * <p>登录成功后把本次会话注册到 Redis ZSet {@code session:reg:{userId}}
     * （member=refreshToken——每次登录新生成、天然唯一；score=登录时间戳），
     * 超过 {@code aidemo.security.max-sessions-per-user} 时按 score 升序裁剪最旧会话，
     * 复用现有吊销能力删除被裁剪会话的 {@code auth:refresh:{token}} 键
     * （旧 Access Token 在剩余有效期内自然过期，无需新增黑名单写放大）。
     * ZSet TTL 设为 Refresh 有效期 +1 天，兜底清理离线用户的注册表。</p>
     * <p>任何 Redis 异常只记 ERROR 不阻断本次登录（能力为增强项，不能拖垮主流程）。</p>
     */
    private void enforceSessionLimit(Long userId, String refreshToken) {
        int maxSessions = adminSecurityProperties.getMaxSessionsPerUser();
        if (maxSessions <= 0 || refreshToken == null || refreshToken.isBlank()) {
            return;
        }
        try {
            String registryKey = SESSION_REGISTRY_PREFIX + userId;
            redisTemplate.opsForZSet().add(registryKey, refreshToken, System.currentTimeMillis());
            redisTemplate.expire(registryKey, REFRESH_TOKEN_EXPIRE_DAYS + 1, TimeUnit.DAYS);

            Long size = redisTemplate.opsForZSet().zCard(registryKey);
            if (size == null || size <= maxSessions) {
                return;
            }
            long evictCount = size - maxSessions;
            Set<String> oldest = redisTemplate.opsForZSet().range(registryKey, 0, evictCount - 1);
            if (oldest == null || oldest.isEmpty()) {
                return;
            }
            List<String> evictedRefreshKeys = oldest.stream()
                    .map(t -> REFRESH_TOKEN_PREFIX + t)
                    .collect(Collectors.toList());
            redisTemplate.delete(evictedRefreshKeys);
            redisTemplate.opsForZSet().remove(registryKey, oldest.toArray());
            log.info("并发会话超限已裁剪最旧会话: userId={}, max={}, 裁剪数={}", userId, maxSessions, oldest.size());
        } catch (Exception e) {
            log.error("并发会话上限处理失败（不影响本次登录）: userId={}, {}", userId, e.getMessage(), e);
        }
    }

    /**
     * 【等保2.0】判断是否需要强制修改密码：
     * 从未设置过改密时间（新账号/管理员重置后）或已超过密码有效期（aidemo.security.password-max-age-days）。
     */
    private boolean mustChangePassword(SysUser user) {
        if (user == null || user.getPwdResetTime() == null) {
            return true;
        }
        long maxAgeDays = securityProperties.getPasswordMaxAgeDays();
        if (maxAgeDays <= 0) {
            return false;
        }
        return user.getPwdResetTime().isBefore(LocalDateTime.now(TimeZones.CN).minusDays(maxAgeDays));
    }

    /**
     * 【等保2.0】按用户吊销全部 Refresh Token（登出/禁用/删除/重置密码时调用），
     * 防止已被回收的账号凭既有 Refresh Token 在有效期内换取新 Access Token。
     */
    public void invalidateUserRefreshTokens(Long userId) {
        if (userId == null) {
            return;
        }
        try {
            String indexKey = REFRESH_TOKEN_USER_INDEX_PREFIX + userId;
            Set<String> tokens = redisTemplate.opsForSet().members(indexKey);
            if (tokens != null && !tokens.isEmpty()) {
                List<String> keys = tokens.stream()
                        .map(t -> REFRESH_TOKEN_PREFIX + t)
                        .collect(Collectors.toList());
                redisTemplate.delete(keys);
            }
            redisTemplate.delete(indexKey);
            log.info("已吊销用户全部 Refresh Token: userId={}, 数量={}", userId, tokens == null ? 0 : tokens.size());
        } catch (Exception e) {
            log.error("吊销用户 Refresh Token 失败: userId={}, {}", userId, e.getMessage(), e);
        }
    }

    /**
     * 【等保2.0】清除用户权限缓存：禁用/删除/改密后立即阻断其在网关的后续请求
     * （admin-auth 读不到权限数据时按最小权限拒绝，403 并记录越权审计）。
     */
    public void evictPermissionCache(Long userId) {
        if (userId != null) {
            redisTemplate.delete(PERMISSION_PREFIX + userId);
            log.info("已清除用户权限缓存: userId={}", userId);
        }
    }

    /**
     * 权限变更后按库内最新授权重建用户权限快照。
     * <p>不能直接删快照：admin-auth 在快照缺失时判定会话失效并返回 401，
     * 会导致被改角色的用户（含操作者本人）保存后立即被强制下线。</p>
     * <p>mustChangePwd 沿用旧快照取值，避免刷新权限时丢失强制改密标记。</p>
     */
    public void refreshPermissionCache(Long userId) {
        if (userId == null) {
            return;
        }
        boolean mustChangePwd = readMustChangePwd(userId);
        List<String> menuPaths = getUserMenuPaths(userId);
        List<SysPermission> permissions = getUserPermissions(userId);
        List<String> permCodes = permissions.stream()
                .map(SysPermission::getPermCode)
                .filter(Objects::nonNull)
                .distinct()
                .collect(Collectors.toList());
        List<String> apiPaths = permissions.stream()
                .map(SysPermission::getApiPath)
                .filter(Objects::nonNull)
                .filter(path -> !path.isEmpty())
                .distinct()
                .collect(Collectors.toList());
        storePermissions(userId, menuPaths, permCodes, apiPaths, getUserRoleCodes(userId), mustChangePwd);
        log.info("已重建用户权限快照: userId={}, 权限编码数={}, API路径数={}", userId, permCodes.size(), apiPaths.size());
    }

    /** 读取旧快照中的强制改密标记；快照不存在或解析失败按 false 处理 */
    private boolean readMustChangePwd(Long userId) {
        try {
            String json = redisTemplate.opsForValue().get(PERMISSION_PREFIX + userId);
            if (json == null) {
                return false;
            }
            Map<String, Object> data = objectMapper.readValue(json, new TypeReference<Map<String, Object>>() {});
            return Boolean.TRUE.equals(data.get("mustChangePwd"));
        } catch (Exception e) {
            log.warn("读取旧权限快照 mustChangePwd 失败，按 false 处理: userId={}, error={}", userId, e.getMessage());
            return false;
        }
    }

    // ========== Refresh Token 管理 ==========

    /**
     * 生成 Refresh Token（UUID），存储到 Redis，有效期 7 天
     * 【等保2.0】Access Token 4h + Refresh Token 7d 双 Token 机制
     */
    private String createRefreshToken(Long userId, String username) {
        String refreshToken = UUID.randomUUID().toString().replace("-", "");
        String key = REFRESH_TOKEN_PREFIX + refreshToken;
        Map<String, Object> data = new HashMap<>();
        data.put("userId", userId);
        data.put("username", username);
        try {
            String json = objectMapper.writeValueAsString(data);
            redisTemplate.opsForValue().set(key, json, REFRESH_TOKEN_EXPIRE_DAYS, TimeUnit.DAYS);
            // 按用户建立索引，支持登出/禁用/删除用户时整体吊销（索引 TTL 略长于 Token 本体）
            String indexKey = REFRESH_TOKEN_USER_INDEX_PREFIX + userId;
            redisTemplate.opsForSet().add(indexKey, refreshToken);
            redisTemplate.expire(indexKey, REFRESH_TOKEN_EXPIRE_DAYS + 1, TimeUnit.DAYS);
            log.debug("Refresh Token 已创建: userId={}, ttl={}d", userId, REFRESH_TOKEN_EXPIRE_DAYS);
        } catch (Exception e) {
            log.error("创建 Refresh Token 失败: {}", e.getMessage());
        }
        return refreshToken;
    }

    /**
     * 注销 Refresh Token（退出登录时调用）
     */
    public void invalidateRefreshToken(String refreshToken) {
        if (refreshToken != null && !refreshToken.isBlank()) {
            redisTemplate.delete(REFRESH_TOKEN_PREFIX + refreshToken);
            log.debug("Refresh Token 已注销");
        }
    }
}
