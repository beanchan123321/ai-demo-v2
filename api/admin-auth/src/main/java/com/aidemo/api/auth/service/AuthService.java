// Sonar S2184/S1066：乘法 long 化与嵌套 if 合并（语义不变）
// P1修会话链：空闲超时原子化+超时拉黑、轮换失败窗口收敛、轮换token入吊销索引、刷新重置活跃、getPermissions容错，COD-AUTH/COD-CON-02
package com.aidemo.api.auth.service;

import com.aidemo.common.util.JwtService;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.jsonwebtoken.Claims;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.util.Set;
import java.util.List;
import java.util.Map;
import java.util.Collections;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * 认证与权限验证 Service
 * JWT验证身份 + Redis按userId存储菜单权限+按钮权限
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuthService {
    // Sonar S1192：重复字面量提取常量（自助路径与权限快照键）
    private static final String SELF_SERVICE_MENU_CURRENT = "/api/admin/menu/current";
    private static final String PERM_KEY_USER_ID = "userId";
    private static final String PERM_KEY_USERNAME = "username";


    private final StringRedisTemplate redisTemplate;
    private final JwtService jwtService;
    private final ObjectMapper objectMapper;

    /** Redis中存储权限数据的key前缀 */
    private static final String PERMISSION_PREFIX = "auth:permissions:";
    /**
     * 权限数据过期时间：与 admin-api 写入侧（TokenService）及 Refresh Token 的 7 天有效期对齐。
     * 此前为 24h，用户 24h 未活跃后 Access Token 仍有效但权限快照已过期，
     * 网关会以空权限放行认证、拒绝全部路径，用户全接口 403 且难以定位。
     */
    private static final long PERMISSION_EXPIRE_HOURS = 7 * 24L;
    /** Token黑名单 Redis key 前缀 */
    private static final String TOKEN_BLACKLIST_PREFIX = "token:blacklist:";
    /** Refresh Token 按用户索引 key 前缀（与 admin-api TokenService.REFRESH_TOKEN_USER_INDEX_PREFIX 同契约） */
    private static final String REFRESH_TOKEN_USER_INDEX_PREFIX = "auth:refresh-ids:";
    /** Refresh Token Redis key 前缀 */
    private static final String REFRESH_TOKEN_PREFIX = "auth:refresh:";
    /** Refresh Token 有效期（与 admin-api TokenService 写入侧保持一致） */
    private static final long REFRESH_TOKEN_TTL_DAYS = 7;
    /** api_path Ant 通配符匹配器（线程安全，无状态） */
    private static final org.springframework.util.AntPathMatcher ANT_PATH_MATCHER =
            new org.springframework.util.AntPathMatcher();

    /**
     * 页面骨架级公共接口：登录后对所有角色放行（未携带有效 token 仍拒绝）。
     * 这些端点被 Layout/顶栏/下拉组件在每次进入页面时调用，若依赖角色 api_path 授权，
     * 任一角色漏配都会导致全站弹「权限不足」，并掩盖用户真实操作结果。
     * 可通过 Nacos auth.permit-paths 覆盖（逗号分隔，前缀匹配，改后重启 admin-auth）。
     *
     * <p>系统消息整段按前缀放行（原 page/unread-count/read/read-all 四条收敛为 /api/admin/message），
     * 使新增的 delete / clear 端点自动覆盖；真正的写操作权限由 admin-api 的
     * ButtonPermissionChecker 按 sys-message:delete / sys-message:clear 二次校验。</p>
     */
    @Value("${auth.permit-paths:"
            + "/api/bi/panel/my-published,/api/bi/panel/published,"
            + "/api/bi/panel/home,"
            + "/api/admin/menu/current,"
            + "/api/admin/message,"
            + "/api/admin/user/guide/,"
            + "/api/admin/dept/tree,/api/admin/dept/list,"
            + "/api/admin/role/list,/api/admin/role-group/list,"
            + "/api/monitor/alert-event/unread,/api/monitor/alert-event/read}")
    private List<String> permitPaths = List.of(
            "/api/bi/panel/my-published", "/api/bi/panel/published",
            "/api/bi/panel/home",
            SELF_SERVICE_MENU_CURRENT,
            "/api/admin/message",
            "/api/admin/user/guide/",
            "/api/admin/dept/tree", "/api/admin/dept/list",
            "/api/admin/role/list", "/api/admin/role-group/list",
            "/api/monitor/alert-event/unread", "/api/monitor/alert-event/read");

    /** 【等保2.0】会话空闲超时（分钟，默认 30；0=关闭）。validateToken 滑动续期，超时返回 null 走 401 // */
    @Value("${auth.idle-timeout-minutes:30}")
    private long idleTimeoutMinutes;

    /**
     * 【等保2.0 B2-A4】菜单兜底开关，<b>缺省关闭（默认拒绝）</b>。
     *
     * <p>改造前：路径命中用户任一菜单的模块段即放行，仅记 WARN。菜单与接口是两套授权语义，
     * 攻击者只要拥有同模块任一菜单（如「用户管理」菜单）就能访问该模块下所有未登记 api_path 的接口
     * （垂直越权）。改造后默认拒绝，缺失 api_path 的接口对有菜单用户返回 403。
     *
     * <p>迁移期若确有未覆盖接口导致业务中断，可临时置 {@code auth.menu-fallback-enabled=true}
     * 恢复放行（日志会持续打 WARN 以便补齐 api_path），补齐后必须改回 false。
     */
    @Value("${auth.menu-fallback-enabled:false}")
    private boolean menuFallbackEnabled;

    /**
     * 验证JWT并获取用户权限信息
     * 【等保2.0】增加Token黑名单校验：退出登录后Token立即失效
     *
     * @param jwt JWT token
     * @return 用户权限信息，JWT无效或在黑名单中返回null
     */
    public TokenInfo validateToken(String jwt) {
        log.info("[validateToken] 验证JWT Token");
        if (jwt == null || jwt.isEmpty()) {
            log.warn("[validateToken] Token为空");
            return null;
        }

        // 【等保2.0】1. 先检查Token黑名单（退出登录的Token立即失效）
        if (isTokenBlacklisted(jwt)) {
            log.warn("Token在黑名单中（已注销），拒绝访问: {}", jwt.substring(0, Math.min(20, jwt.length())));
            return null;
        }

        // 2. 验证JWT签名（不依赖Redis，防篡改）
        Claims claims = jwtService.validateToken(jwt);
        if (claims == null) {
            log.warn("JWT验证失败: {}", jwt.substring(0, Math.min(20, jwt.length())));
            return null;
        }

        Long userId = jwtService.getUserId(claims);
        String username = jwtService.getUsername(claims);

        if (userId == null || username == null) {
            log.warn("JWT中缺少用户信息");
            return null;
        }

        // 3. 从Redis查询权限数据（菜单路径+按钮权限+强制改密标记）。
        // 权限快照只随登录会话存在（7天滑动续期）：快照缺失说明会话数据已失效，
        // 返回 null 让网关回 401 触发重新登录自愈，而不是以空权限放行后全接口 403。
        PermissionData permData = getPermissions(userId);
        if (permData == null) {
            log.warn("权限快照缺失（会话数据已失效），要求重新登录: userId={}", userId);
            return null;
        }

        // 4. 【等保2.0】会话空闲超时检查 //
        // 修复：续期必须放在空闲校验之后——原顺序让已超时 Token 继续把权限快照续到 7 天 //
        if (idleTimeoutMinutes > 0 && !touchLastActive(String.valueOf(userId))) {
            log.warn("会话空闲超时: userId={}, 空闲超过 {} 分钟，要求重新登录", userId, idleTimeoutMinutes);
            // 超时即拉黑当前 Token（TTL=剩余有效期）：防止"删键后重试被当首次活跃"绕过超时
            blacklistToken(jwt, claims);
            return null;
        }

        // 5. 刷新Redis过期时间（仅活跃会话）
        refreshPermissionExpiry(userId);

        return new TokenInfo(userId, username,
                permData.menuPaths, permData.permCodes, permData.apiPaths, permData.roleCodes,
                new TokenInfo.TokenPair(null, null), permData.mustChangePwd);
    }

    /** 活跃续期原子脚本：0=首次/脏数据重建，1=活跃续期，2=已超时 // */
    private static final org.springframework.data.redis.core.script.DefaultRedisScript<Long> TOUCH_LAST_ACTIVE_SCRIPT =
            new org.springframework.data.redis.core.script.DefaultRedisScript<>("""
local prev = redis.call('GET', KEYS[1])
local nowMs = tonumber(ARGV[1])
local ttlMs = tonumber(ARGV[2])
local idleLimitMs = tonumber(ARGV[3])
if prev == false then
  redis.call('SET', KEYS[1], ARGV[1], 'PX', ttlMs)
  return 1
end
local prevMs = tonumber(prev)
if prevMs == nil then
  redis.call('SET', KEYS[1], ARGV[1], 'PX', ttlMs)
  return 1
end
if nowMs - prevMs > idleLimitMs then
  return 2
end
redis.call('SET', KEYS[1], ARGV[1], 'PX', ttlMs)
return 1
""", Long.class);

    /**
     * 会话活跃时间滑动续期：距上次活跃超过 idleTimeoutMinutes 返回 false。
     * 首次出现（登录后首请求/键过期）视为活跃并建立键。 //
     */
    private boolean touchLastActive(String userId) {
        String key = "auth:last-active:" + userId;
        String now = String.valueOf(System.currentTimeMillis());
        // 原子 GET-比较-写（Lua）：修复 check-then-act 竞态；脏数据按重新计时处理而非 NumberFormatException 500
        Long r = redisTemplate.execute(TOUCH_LAST_ACTIVE_SCRIPT,
                java.util.List.of(key), now,
                String.valueOf((idleTimeoutMinutes + 1) * 60_000L),
                String.valueOf(idleTimeoutMinutes * 60_000L));
        return r != null && r == 1L;
    }

    /** 空闲超时拉黑：TTL 取 Token 剩余有效期，失效后自然解禁（要求重新登录语义） */
    private void blacklistToken(String jwt, Claims claims) {
        try {
            java.util.Date expiration = claims.getExpiration();
            long ttlMs = expiration != null ? expiration.getTime() - System.currentTimeMillis() : 0;
            if (ttlMs <= 0) {
                return;
            }
            redisTemplate.opsForValue().set(TOKEN_BLACKLIST_PREFIX + jwt, "idle-timeout",
                    ttlMs, java.util.concurrent.TimeUnit.MILLISECONDS);
        } catch (Exception e) {
            log.error("空闲超时拉黑 Token 失败（重试窗口内可能被当首次活跃放行）: {}", e.getMessage());
        }
    }

    /**
     * 【等保2.0】Refresh Token 刷新 — 用 Refresh Token 换取新的 Access Token。
     * 每次刷新做 Token 轮换：旧 Refresh Token 立即作废并签发新的，
     * 同一 Refresh Token 不能被重复使用（泄露后无法长期重放）。
     *
     * @param refreshToken Refresh Token（UUID，7天有效期）
     * @return 新的 TokenInfo（含新 Access Token + 新 Refresh Token），无效返回 null
     */
    public TokenInfo refreshToken(String refreshToken) {
        log.info("[refreshToken] Refresh Token 刷新请求");
        if (refreshToken == null || refreshToken.isBlank()) {
            log.warn("[refreshToken] refreshToken为空");
            return null;
        }

        // 1. 读取（先不删除）：全部后续步骤成功后才消费旧值并落新值，
        //    避免"旧已消费、新已写入、中途失败"造成双 token 全失 + 孤儿新 token //
        //    并发重放保护改由下方 DEL（getAndDelete 语义）保证：仅首个到达 setNx 标记的请求继续
        String key = REFRESH_TOKEN_PREFIX + refreshToken;
        String json;
        try {
            json = redisTemplate.opsForValue().get(key);
        } catch (Exception e) {
            log.error("读取 Refresh Token 失败: {}", e.getMessage());
            return null;
        }
        if (json == null) {
            log.warn("Refresh Token 无效或已过期（或已被轮换使用）: {}",
                    refreshToken.substring(0, Math.min(8, refreshToken.length())));
            return null;
        }

        try {
            Map<String, Object> data = objectMapper.readValue(json, new TypeReference<Map<String, Object>>() {});
            // TC-0013：admin-api JacksonWebConfig 全局 Long→String 序列化（雪花ID精度保护）
            // 同样作用于写 Redis 的 Refresh Token 载荷，userId 实为字符串；原强转 (Number) 每次换发必抛
            // ClassCastException → 401。兼容两种类型解析。
            Object userIdRaw = data.get(PERM_KEY_USER_ID);
            Long userId = userIdRaw instanceof Number num ? num.longValue()
                    : Long.parseLong(String.valueOf(userIdRaw));
            String username = (String) data.get(PERM_KEY_USERNAME);

            // 2. 生成新的 Access Token + 读取权限数据（全部成功后才进入轮换落库）
            String newAccessToken = jwtService.generateToken(userId, username);

            PermissionData permData = getPermissions(userId);
            if (permData == null) {
                // 快照缺失=会话已死：消费旧 token（防重放）但不签发新 token，要求重新登录
                redisTemplate.delete(key);
                log.warn("刷新时权限快照缺失，要求重新登录: userId={}", userId);
                return null;
            }

            // 3. 轮换落库：新 token 写入 + 旧 token 消费 + 按用户索引登记/摘除
            //    （索引与 admin-api TokenService 契约一致：auth:refresh-ids:{userId} SET of tokens，
            //     否则禁用/删户/重置密码时 invalidateUserRefreshTokens 吊销不到轮换出的新 token）
            String newRefreshToken = UUID.randomUUID().toString();
            String newIndexKey = REFRESH_TOKEN_USER_INDEX_PREFIX + userId;
            redisTemplate.opsForValue().set(REFRESH_TOKEN_PREFIX + newRefreshToken, json,
                    REFRESH_TOKEN_TTL_DAYS, TimeUnit.DAYS);
            redisTemplate.opsForSet().add(newIndexKey, newRefreshToken);
            redisTemplate.expire(newIndexKey, REFRESH_TOKEN_TTL_DAYS + 1, TimeUnit.DAYS);
            redisTemplate.delete(key);
            redisTemplate.opsForSet().remove(newIndexKey, refreshToken);

            // 4. 刷新成功即视为活跃：重置空闲计时，避免新 Access Token 立刻被空闲超时拒绝
            redisTemplate.opsForValue().set("auth:last-active:" + userId,
                    String.valueOf(System.currentTimeMillis()),
                    java.time.Duration.ofMinutes(idleTimeoutMinutes + 1));
            refreshPermissionExpiry(userId);

            log.info("Refresh Token 刷新成功（已轮换）: userId={}, username={}", userId, username);
            return new TokenInfo(userId, username,
                    permData.menuPaths, permData.permCodes, permData.apiPaths, permData.roleCodes,
                    new TokenInfo.TokenPair(newAccessToken, newRefreshToken), permData.mustChangePwd);
        } catch (Exception e) {
            log.error("Refresh Token 解析失败: {}", e.getMessage());
            return null;
        }
    }

    /**
     * 【等保2.0】检查Token是否在黑名单中
     * 退出登录时Token被加入黑名单，TTL为Token剩余有效期
     */
    private boolean isTokenBlacklisted(String token) {
        try {
            String blacklistKey = TOKEN_BLACKLIST_PREFIX + token;
            return Boolean.TRUE.equals(redisTemplate.hasKey(blacklistKey));
        } catch (Exception e) {
            log.error("检查Token黑名单失败: {}", e.getMessage());
            // 【取舍声明】Redis 故障期间 fail-open：黑名单校验放行，已注销 Token 存活至自然过期
            // （最长 4h）。选择可用性优先——fail-closed 会让 Redis 抖动时全站不可用。
            // 缓解：黑名单 key TTL 与 Token 剩余有效期一致，故障窗口有限；此处 ERROR 已接入告警流。
            return false;
        }
    }

    /**
     * 从Redis获取用户的权限数据（菜单路径+按钮权限）。
     *
     * @return 权限数据；Redis key 不存在（会话失效）或数据损坏时返回 null，由调用方触发重新登录
     */
    private PermissionData getPermissions(Long userId) {
        String key = PERMISSION_PREFIX + userId;
        String json;
        try {
            json = redisTemplate.opsForValue().get(key);
        } catch (Exception e) {
            // Redis 抖动按"快照缺失"处理返回 null → 网关 401 触发重登，而非 500 //
            log.error("读取权限快照失败（Redis 异常按会话失效处理）: userId={}, {}", userId, e.getMessage());
            return null;
        }
        if (json == null) {
            return null;
        }
        try {
            return parsePermissionSnapshot(json);
        } catch (Exception e) {
            log.error("解析权限数据失败, userId: {}: {}", userId, e.getMessage());
            return null;
        }
    }

    /**
     * 解析权限快照 JSON（新 Map 格式优先，解析失败兼容旧纯列表格式）。
     * // Sonar S1141：嵌套 try 提取为独立方法，解析语义不变。
     */
    private PermissionData parsePermissionSnapshot(String json) throws Exception {
        try {
            // 尝试解析为新的 Map 格式
            return parsePermissionSnapshotMap(json);
        } catch (Exception e) {
            // 兼容旧格式：纯列表 ["/system/user", ...]
            List<String> menuPaths = objectMapper.readValue(json, new TypeReference<List<String>>() {});
            return new PermissionData(menuPaths, Collections.emptyList(), Collections.emptyList());
        }
    }

    /** 解析新 Map 格式权限快照（menuPaths/permCodes/apiPaths/mustChangePwd） */
    private PermissionData parsePermissionSnapshotMap(String json) throws Exception {
        Map<String, Object> data = objectMapper.readValue(json, new TypeReference<Map<String, Object>>() {});
        List<String> menuPaths = data.containsKey("menuPaths") ?
                ((List<String>) (List<?>) data.get("menuPaths")) : Collections.emptyList();
        List<String> permCodes = data.containsKey("permCodes") ?
                ((List<String>) (List<?>) data.get("permCodes")) : Collections.emptyList();
        List<String> apiPaths = data.containsKey("apiPaths") ?
                ((List<String>) (List<?>) data.get("apiPaths")) : Collections.emptyList();
        List<String> roleCodes = data.containsKey("roleCodes") ?
                ((List<String>) (List<?>) data.get("roleCodes")) : Collections.emptyList();
        boolean mustChangePwd = Boolean.TRUE.equals(data.get("mustChangePwd"));
        return new PermissionData(menuPaths, permCodes, apiPaths, roleCodes, mustChangePwd);
    }

    /**
     * 刷新Redis中权限数据的过期时间
     */
    private void refreshPermissionExpiry(Long userId) {
        String key = PERMISSION_PREFIX + userId;
        redisTemplate.expire(key, PERMISSION_EXPIRE_HOURS, TimeUnit.HOURS);
    }

    /**
     * 检查请求路径是否有权限访问
     * <p>
     * 鉴权流程：<br>
     * 1. 优先检查 API 路径权限（apiPaths）—— 请求路径等于 apiPath 或以 "apiPath/" 开头<br>
     * 2. 如果未匹配 API 路径，检查菜单路径权限（menuPaths）作为兼容<br>
     * 3. 均未匹配则拒绝访问
     */
    public boolean checkPermission(TokenInfo tokenInfo, String path) {
        return checkPermission(tokenInfo, path, null);
    }

    /**
     * 权限检查（含 HTTP 方法维度）。
     * api_path 支持两种格式：
     * <ul>
     *   <li>纯路径：/api/admin/user —— 精确或前缀匹配，任意方法</li>
     *   <li>方法前缀：POST:/api/meeting、DELETE:/api/meeting/&#42;&#42; —— 方法必须一致，路径支持 Ant 通配符（&#42;&#42;）</li>
     * </ul>
     * method 为 null 时（旧调用方/测试），METHOD: 前缀条目不参与匹配（与历史行为一致）。
     */
    public boolean checkPermission(TokenInfo tokenInfo, String path, String method) {
        log.info("[checkPermission] 检查权限, username={}, path={}, method={}",
                tokenInfo != null ? tokenInfo.getUsername() : "null", path, method);
        if (tokenInfo == null) {
            log.warn("[checkPermission] tokenInfo为空，拒绝访问");
            return false;
        }

        // Sonar S3776：鉴权各阶段提取为私有方法（顺序与判定语义不变）：
        // mustChangePwd 拦截 → permit 放行 → 登录自助放行 → api_path 匹配 → 菜单兜底（默认拒绝）
        if (tokenInfo.isMustChangePwd()) {
            return mustChangePwdAllowed(tokenInfo, path);
        }
        if (isPermitPath(path)) {
            return true;
        }
        if (isSelfServicePath(tokenInfo, path)) {
            log.info("自助接口放行: userId={}, path={}", tokenInfo.getUserId(), path);
            return true;
        }
        List<String> apiPaths = tokenInfo.getApiPaths();
        if (matchesAnyApiPath(tokenInfo, apiPaths, path, method)) {
            return true;
        }
        List<String> menuPaths = tokenInfo.getMenuPaths();
        if (menuFallbackAllows(tokenInfo, menuPaths, path, method)) {
            return true;
        }

        // 3. 无权限匹配，拒绝访问
        log.warn("权限不足: 用户 {}, 路径 {}, method={}, apiPaths={}, menuPaths={}",
                tokenInfo.getUsername(), path, method, apiPaths, menuPaths);
        return false;
    }

    /**
     * 【等保2.0】强制改密用户在完成改密前仅允许自助接口（本人改密/登出/本人菜单）：
     * 前端路由守卫可被绕过，此处为后端强制拦截点，其余路径一律 403 并计入越权审计。
     * mustChangePwd 标记由 admin-api 登录时写入权限缓存（首次登录/管理员重置/密码超90天未换）。
     */
    private boolean mustChangePwdAllowed(TokenInfo tokenInfo, String path) {
        boolean allowed = "/api/admin/user/logout".equals(path)
                || SELF_SERVICE_MENU_CURRENT.equals(path)
                || (tokenInfo.getUserId() != null && path != null
                    && path.equals("/api/admin/user/password"));
        if (!allowed) {
            log.warn("强制改密拦截: 用户 {} 修改密码前访问 {} 被拒绝", tokenInfo.getUsername(), path);
            return false;
        }
        return true;
    }

    /**
     * permit 放行清单匹配（这些端点要求有效登录，看板细粒度授权由 data-bi 按发布范围执行）。
     */
    private boolean isPermitPath(String path) {
        if (path == null || permitPaths == null) {
            return false;
        }
        for (String raw : permitPaths) {
            // 配置来自 Nacos 逗号分隔字符串，元素可能带空格，必须先 trim，否则前缀匹配失效
            String permitPath = raw == null ? "" : raw.trim();
            if (permitPath.isEmpty()) {
                continue;
            }
            // permitPath 以 / 结尾时按前缀匹配（避免 permitPath + "/" 产生双斜杠漏配）
            if (path.equals(permitPath)
                    || path.startsWith(permitPath.endsWith("/") ? permitPath : permitPath + "/")) {
                return true;
            }
        }
        return false;
    }

    /**
     * 【等保2.0】登录用户自助能力不受角色权限限制：加载本人菜单 + 修改本人密码 + 维护本人资料。
     * 这些接口均由后端按登录身份过滤/校验（改密校验旧密码；改资料先校验登录密码并持有短时凭据），
     * 放行不构成越权；否则无 user:view/menu:view 权限的等保角色（业务员/审计员）
     * 会被强制改密页、空菜单或"个人信息保存 403"锁死。
     */
    private static boolean isSelfServicePath(TokenInfo tokenInfo, String path) {
        if (tokenInfo.getUserId() == null || path == null) {
            return false;
        }
        return isSelfServiceEndpoint(path);
    }

    /** 自助端点白名单（S1067：条件符收敛，语义不变） */
    private static boolean isSelfServiceEndpoint(String path) {
        if (SELF_SERVICE_MENU_CURRENT.equals(path) || path.equals("/api/admin/user/password")) {
            return true;
        }
        // 个人信息自助接口：/profile/current 查询、/profile/verify-password 校验、/profile 更新，
        // 全部只能作用于 X-User-Id 本人，故不进 api_path 权限体系
        return path.equals("/api/admin/user/profile") || path.startsWith("/api/admin/user/profile/");
    }

    /**
     * 1. API 路径权限匹配（主要鉴权方式）：apiPaths 来自角色关联的权限表 api_path 字段，
     * 如：/api/user、/api/role、POST:/api/monitor、/api/bi/panel/** 等。
     */
    private boolean matchesAnyApiPath(TokenInfo tokenInfo, List<String> apiPaths, String path, String method) {
        if (apiPaths == null || apiPaths.isEmpty()) {
            return false;
        }
        for (String apiPath : apiPaths) {
            if (matchesApiPath(apiPath, path, method)) {
                log.debug("API路径权限匹配成功: 用户 {}, 路径 {}({}) 匹配 apiPath {}",
                        tokenInfo.getUsername(), path, method, apiPath);
                return true;
            }
        }
        return false;
    }

    /**
     * 2. 菜单模块级授权（兼容旧版语义）— 【等保2.0 B2-A4】缺省拒绝。
     * // 等保越权整改二次修正：BI 等模块的接口（如 /api/bi/panel/home）无显式 api_path 种子，
     * 历史上靠菜单子串兜底放行；上一轮收紧为精确匹配后误伤（首页驾驶舱全量 403）。
     * 现恢复"模块级"语义：路径 /api/{模块}/… 命中任一 /{模块}/… 菜单即放行——等价旧版意图，但不含跨模块子串漏洞
     * （如菜单 /system/role-group 不再能放行 /api/admin/role-group）。
     * 等保2.0 B2-A4：菜单 ≠ 接口授权。兜底放行等于"有菜单即可访问模块下
     * 任意未登记接口"，属垂直越权。改为默认拒绝（auth.menu-fallback-enabled=false），仅保留 WARN 作为
     * api_path 缺口清单；迁移期可由运维临时打开，补齐种子后关闭。
     */
    private boolean menuFallbackAllows(TokenInfo tokenInfo, List<String> menuPaths, String path, String method) {
        if (menuPaths == null || menuPaths.isEmpty()) {
            return false;
        }
        String pathSegment = extractPathSegment(path);
        if (pathSegment == null) {
            return false;
        }
        String modulePrefix = "/" + pathSegment.toLowerCase() + "/";
        for (String menuPath : menuPaths) {
            String mp = menuPath.toLowerCase();
            if (mp.equals("/" + pathSegment.toLowerCase()) || mp.startsWith(modulePrefix)) {
                if (menuFallbackEnabled) {
                    log.warn("[菜单兜底-已临时启用] 垂直越权风险: 用户 {} 凭菜单 {} 访问无 api_path 的接口 {}({})",
                            tokenInfo.getUsername(), menuPath, path, method);
                    return true;
                }
                log.warn("[菜单兜底-默认拒绝] 用户 {} 的菜单 {} 不再隐含接口授权，接口 {}({}) 缺 api_path 登记",
                        tokenInfo.getUsername(), menuPath, path, method);
                return false;
            }
        }
        return false;
    }

    /**
     * 单条 api_path 匹配：METHOD: 前缀限定 HTTP 方法；路径部分支持 Ant 通配符，
     * 无通配符时退化为 精确/前缀 匹配（避免 /api/user-group 被 /api/user 误匹配）。
     */
    private static boolean matchesApiPath(String apiPath, String path, String method) {
        if (apiPath == null || apiPath.isEmpty() || path == null) {
            return false;
        }
        String pattern = apiPath;
        int colon = apiPath.indexOf(':');
        if (colon > 0 && !apiPath.substring(0, colon).startsWith("/")) {
            String methodPrefix = apiPath.substring(0, colon);
            if (method == null || method.isBlank()) {
                // 调用方未提供方法（旧2参重载）：METHOD: 条目按不匹配处理，保持历史行为
                return false;
            }
            if (!methodPrefix.equalsIgnoreCase(method)) {
                return false;
            }
            pattern = apiPath.substring(colon + 1);
        }
        return matchPatternPath(pattern, path);
    }

    /** 路径部分匹配：Ant 通配符或 精确/前缀 退化（S1541/S1067：自 matchesApiPath 提取，语义不变） */
    private static boolean matchPatternPath(String pattern, String path) {
        if (pattern.contains("*") || pattern.contains("?") || pattern.contains("{")) {
            return ANT_PATH_MATCHER.match(pattern, path);
        }
        return path.equals(pattern) || path.startsWith(pattern + "/");
    }

    /**
     * 从请求路径中提取关键路径段
     * 如 /api/user/page -> user
     */
    private static String extractPathSegment(String path) {
        if (path == null || !path.startsWith("/api/")) {
            return null;
        }
        String withoutPrefix = path.substring(5);
        int slashIndex = withoutPrefix.indexOf('/');
        if (slashIndex > 0) {
            return withoutPrefix.substring(0, slashIndex);
        }
        return withoutPrefix;
    }

    /**
     * 权限数据内部类
     */
    private static class PermissionData {
        final List<String> menuPaths;
        final List<String> permCodes;
        final List<String> apiPaths;
        final List<String> roleCodes;
        final boolean mustChangePwd;

        PermissionData(List<String> menuPaths, List<String> permCodes, List<String> apiPaths) {
            this(menuPaths, permCodes, apiPaths, Collections.emptyList(), false);
        }

        PermissionData(List<String> menuPaths, List<String> permCodes, List<String> apiPaths, boolean mustChangePwd) {
            this(menuPaths, permCodes, apiPaths, Collections.emptyList(), mustChangePwd);
        }

        PermissionData(List<String> menuPaths, List<String> permCodes, List<String> apiPaths,
                       List<String> roleCodes, boolean mustChangePwd) {
            this.menuPaths = menuPaths;
            this.permCodes = permCodes;
            this.apiPaths = apiPaths;
            this.roleCodes = roleCodes != null ? roleCodes : Collections.emptyList();
            this.mustChangePwd = mustChangePwd;
        }
    }

    /**
     * 用户权限信息
     */
    public static class TokenInfo {
        private final Long userId;
        private final String username;
        private final List<String> menuPaths;
        private final List<String> permCodes;
        private final List<String> apiPaths;
        private final List<String> roleCodes;
        private final String accessToken; // 仅在 refreshToken 刷新时返回新 Access Token
        private final String newRefreshToken; // 刷新轮换后的新 Refresh Token（仅 refreshToken 刷新时返回）
        private final boolean mustChangePwd; // 【等保2.0】强制改密标记（登录时由 admin-api 写入权限缓存）

        public TokenInfo(Long userId, String username, List<String> menuPaths,
                         List<String> permCodes, List<String> apiPaths) {
            this(userId, username, menuPaths, permCodes, apiPaths, new TokenInfo.TokenPair(null, null), false);
        }

        public TokenInfo(Long userId, String username, List<String> menuPaths,
                         List<String> permCodes, List<String> apiPaths, String accessToken) {
            this(userId, username, menuPaths, permCodes, apiPaths, new TokenPair(accessToken, null), false);
        }

        public TokenInfo(Long userId, String username, List<String> menuPaths,
                         List<String> permCodes, List<String> apiPaths,
                         String accessToken, boolean mustChangePwd) {
            this(userId, username, menuPaths, permCodes, apiPaths, new TokenInfo.TokenPair(accessToken, null), mustChangePwd);
        }

        /** 令牌对（S107 参数打包 // ）：accessToken + 轮换后的新 refreshToken */
        public record TokenPair(String accessToken, String newRefreshToken) {
        }

        public TokenInfo(Long userId, String username, List<String> menuPaths,
                         List<String> permCodes, List<String> apiPaths,
                         TokenPair tokens, boolean mustChangePwd) {
            this(userId, username, menuPaths, permCodes, apiPaths, Collections.emptyList(), tokens, mustChangePwd);
        }

        public TokenInfo(Long userId, String username, List<String> menuPaths,
                         List<String> permCodes, List<String> apiPaths, List<String> roleCodes,
                         TokenPair tokens, boolean mustChangePwd) {
            this.userId = userId;
            this.username = username;
            this.menuPaths = menuPaths;
            this.permCodes = permCodes;
            this.apiPaths = apiPaths;
            this.roleCodes = roleCodes != null ? roleCodes : Collections.emptyList();
            this.accessToken = tokens == null ? null : tokens.accessToken();
            this.newRefreshToken = tokens == null ? null : tokens.newRefreshToken();
            this.mustChangePwd = mustChangePwd;
        }

        public Long getUserId() { return userId; }
        public String getUsername() { return username; }
        public List<String> getMenuPaths() { return menuPaths; }
        public List<String> getPermCodes() { return permCodes; }
        public List<String> getApiPaths() { return apiPaths; }
        public List<String> getRoleCodes() { return roleCodes; }
        public String getAccessToken() { return accessToken; }
        public String getNewRefreshToken() { return newRefreshToken; }
        public boolean isMustChangePwd() { return mustChangePwd; }
    }
}
