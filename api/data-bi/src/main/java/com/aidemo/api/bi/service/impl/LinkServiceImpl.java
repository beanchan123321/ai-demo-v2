// by [GLM] CHB - Sonar S8688：.now() 显式传入项目统一时区 TimeZones.CN
package com.aidemo.api.bi.service.impl;
import com.aidemo.api.bi.entity.BiPanelGroup;
import com.aidemo.api.bi.entity.BiPanelLink;
import com.aidemo.api.bi.mapper.BiChartViewMapper;
import com.aidemo.api.bi.mapper.BiPanelGroupMapper;
import com.aidemo.api.bi.mapper.BiPanelLinkMapper;
import com.aidemo.api.bi.service.LinkService;
import com.aidemo.api.bi.vo.ChartVO;
import com.aidemo.api.bi.vo.LinkRequest;
import com.aidemo.api.bi.vo.LinkVO;
import com.aidemo.api.bi.vo.PanelVO;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.util.IdUtil;
import com.aidemo.common.util.ServletRequestUtil;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.core.JsonProcessingException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import com.aidemo.api.bi.service.PanelService;
import com.aidemo.api.bi.entity.BiChartView;
import com.aidemo.common.util.TimeZones;
/**
 * 大屏公开链接服务实现：链接铸造/更新、上下文快照、公开查看密码校验与失效删除。
 * 【等保2.0】密码 BCrypt 哈希、时效校验、失败次数限流（Redis 计数）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LinkServiceImpl implements LinkService {
    /**
     * 【等保2.0 B3-11】公开链接密码失败计数：按 token + 客户端 IP 维度，5 次 / 15 分钟。
     * 公开接口免登录，若不限失败次数，链接密码可被在线暴力枚举（6 位数字 100 万次内必中）。
     */
    private static final String LINK_FAIL_PREFIX = "bi:link:fail:";
    private static final int MAX_LINK_FAIL = 5;
    private static final Duration LINK_FAIL_WINDOW = Duration.ofMinutes(15);
    /** INCR 与首次设 TTL 原子完成，避免 increment 成功、expire 失败导致 key 永不过期 */
    private static final DefaultRedisScript<Long> LINK_FAIL_SCRIPT = new DefaultRedisScript<>(
            "local c = redis.call('incr', KEYS[1]) "
                    + "if c == 1 then redis.call('expire', KEYS[1], ARGV[1]) end "
                    + "return c", Long.class);
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();
    /** 【等保2.0】链接密码 BCrypt 哈希（与用户口令同一算法）；无状态、线程安全 */
    private static final BCryptPasswordEncoder PASSWORD_ENCODER = new BCryptPasswordEncoder();
    /** 【等保2.0】链接默认有效期 30 天，上限 90 天（杜绝永久有效链接） */
    private static final int DEFAULT_EXPIRE_DAYS = 30;
    private static final int MAX_EXPIRE_DAYS = 90;
    // by [Codex] Sonar S1067：卫语句共用消息常量
    private static final String CONTEXT_INCOMPLETE_MSG = "无法取得完整分享者用户与部门上下文，链接未创建";
    private static final String LINK_INVALID_MSG = "链接无效或缺少分享者上下文";
    // by [Codex] Sonar S109：令牌/密码长度语义常量
    private static final int TOKEN_HASH_PREFIX_BYTES = 16;
    private static final int TOKEN_BYTE_LENGTH = 32;
    private static final int MIN_LINK_PWD_LENGTH = 8;
    private final BiPanelLinkMapper linkMapper;
    private final BiPanelGroupMapper panelGroupMapper;
    private final BiChartViewMapper chartViewMapper;
    private final PanelService panelService;
    private final ObjectMapper objectMapper;
    private final StringRedisTemplate redisTemplate;
    private static String currentClientIp() {
        var attrs = (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
        if (attrs == null) {
            return "unknown";
        }
        return ServletRequestUtil.getClientIp(attrs.getRequest());
    }
    private static String linkFailKey(String token, String ip) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest((token + "|" + ip).getBytes(StandardCharsets.UTF_8));
            return LINK_FAIL_PREFIX + HexFormat.of().formatHex(digest, 0, TOKEN_HASH_PREFIX_BYTES);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 algorithm not available", e);
        }
    }
    /** 【等保2.0 B3-11】链接密码强度：至少 8 位，禁止空密码开启保护 */
    private static void assertPasswordStrength(String rawPwd) {
        if (rawPwd == null || rawPwd.trim().length() < MIN_LINK_PWD_LENGTH) {
            throw new BusinessException("链接访问密码至少 8 位");
        }
    }
    /** 计算链接过期时间：非法入参回落默认值，并封顶 MAX_EXPIRE_DAYS */
    private static LocalDateTime resolveExpireTime(Integer expireDays) {
        int days;
        if (expireDays == null || expireDays <= 0) {
            days = DEFAULT_EXPIRE_DAYS;
        } else {
            days = Math.min(expireDays, MAX_EXPIRE_DAYS);
        }
        return LocalDateTime.now(TimeZones.CN).plusDays(days);
    }
    /** 密码落库前哈希；关闭密码保护时不保存任何密码值 */
    private String hashPasswordIfNeeded(Integer enablePwd, String rawPwd) {
        if (enablePwd == null || enablePwd != 1) {
            return null;
        }
        // 【等保2.0 B3-11】开启保护必须给足强度密码，原实现允许空密码返回 null，
        // 结果 enablePwd=1 但库中无密码，等于公开可见
        assertPasswordStrength(rawPwd);
        return PASSWORD_ENCODER.encode(rawPwd);
    }
    /**
     * 【等保2.0】校验链接访问密码。
     * 新密码为 BCrypt 哈希比对；历史明文记录在比对通过后透明升级为 BCrypt 哈希存储。
     */
    private boolean verifyAndUpgradePassword(BiPanelLink link, String rawPwd) {
        String stored = link.getPwd();
        if (rawPwd == null || stored == null || stored.isBlank()) {
            return false;
        }
        boolean matched;
        if (stored.startsWith("$2")) {
            matched = PASSWORD_ENCODER.matches(rawPwd, stored);
        } else if (rawPwd.equals(stored)) {
            link.setPwd(PASSWORD_ENCODER.encode(rawPwd));
            linkMapper.updateById(link);
            log.info("[verifyAndUpgradePassword] 历史明文链接密码已透明升级为 BCrypt, panelId={}", link.getPanelId());
            matched = true;
        } else {
            matched = false;
        }
        return matched;
    }
    /** 【等保2.0】链接时效校验：expireTime 缺失视为已过期（防旧数据永久有效） */
    private static void assertNotExpired(BiPanelLink link) {
        if (link.getExpireTime() == null || link.getExpireTime().isBefore(LocalDateTime.now(TimeZones.CN))) {
            throw new BusinessException("链接已过期，请联系分享者重新生成");
        }
    }
    private static byte[] randomTokenBytes() {
        byte[] bytes = new byte[TOKEN_BYTE_LENGTH];
        SECURE_RANDOM.nextBytes(bytes);
        return bytes;
    }
    private String buildContextSnapshot(String userId, String username, Long deptId, List<String> deptIds) {
        // by [Codex] Sonar S1067：卫语句拆分，同一业务语义不变
        if (userId == null || userId.isBlank()) {
            throw new BusinessException(CONTEXT_INCOMPLETE_MSG);
        }
        if (username == null || username.isBlank()) {
            throw new BusinessException(CONTEXT_INCOMPLETE_MSG);
        }
        if (deptId == null) {
            throw new BusinessException(CONTEXT_INCOMPLETE_MSG);
        }
        if (deptIds == null || deptIds.isEmpty()) {
            throw new BusinessException(CONTEXT_INCOMPLETE_MSG);
        }
        try {
            return objectMapper.writeValueAsString(Map.of(
                    "CURRENT_USER_ID", userId,
                    "CURRENT_USER_NAME", username,
                    "CURRENT_USER_DEPT", deptId.toString(),
                    "CURRENT_DEPT_AND_CHILDREN", deptIds));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("无法保存分享者上下文", e);
        }
    }
    /**
     * 获取或创建大屏公开链接.
     * 若链接已存在则更新属性，否则新建；返回包含链接地址的 VO。
     * // by [GLM] CHB P0-1 IDOR：铸造/改写公开链接（token 即免登录凭证，
     * 等同发布操作）前必须校验调用者对该大屏的写权限，复用 PanelServiceImpl#assureWriteAccess
     * 的统一判定（创建者本人 / admin / 历史无主大屏放行），防止任意有模块权限的用户给他人大屏开公开口。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public LinkVO getOrCreate(Long panelId, LinkRequest request, String userId, String username, Long deptId,
                              List<String> deptIds, String operatorName) {
        log.info("[getOrCreate] 获取或创建公开链接, panelId={}, operator={}", panelId, operatorName);
        panelService.assureWriteAccess(panelId, operatorName);
        BiPanelGroup panel = panelGroupMapper.selectById(panelId);
        if (panel == null) {
            throw new BusinessException("驾驶舱不存在");
        }
        BiPanelLink link = linkMapper.selectByPanelId(panelId);
        // by [GLM] CHB Sonar S3776：新建/更新分支提取为私有方法（事务边界仍在 getOrCreate，语义不变）
        if (link == null) {
            link = createNewLink(panelId, request, userId, username, deptId, deptIds);
        } else {
            updateExistingLink(link, request, userId, username, deptId, deptIds);
        }
        LinkVO vo = LinkVO.fromEntity(link);
        vo.setLinkUrl("/bi/view/" + link.getToken());
        log.debug("[getOrCreate] 公开链接处理完成, panelId={}", panelId);
        return vo;
    }
    /**
     * 新建公开链接：生成令牌 + 分享者上下文快照 + BCrypt 密码 + 默认有效期。
     * // by [GLM] CHB Sonar S3776：自 getOrCreate 提取，语义不变。
     */
    private BiPanelLink createNewLink(Long panelId, LinkRequest request, String userId, String username,
                                      Long deptId, List<String> deptIds) {
        BiPanelLink link = new BiPanelLink();
        link.setId(IdUtil.nextId());
        link.setPanelId(panelId);
        link.setToken(HexFormat.of().formatHex(randomTokenBytes()));
        link.setContextSnapshot(buildContextSnapshot(userId, username, deptId, deptIds));
        int valid;
        if (request.getValid() != null) {
            valid = request.getValid();
        } else {
            valid = 1;
        }
        link.setValid(valid);
        int enablePwd;
        if (request.getEnablePwd() != null) {
            enablePwd = request.getEnablePwd();
        } else {
            enablePwd = 0;
        }
        link.setEnablePwd(enablePwd);
        // 【等保2.0】密码 BCrypt 哈希落库，有效期默认 30 天、上限 90 天
        link.setPwd(hashPasswordIfNeeded(link.getEnablePwd(), request.getPwd()));
        link.setExpireTime(resolveExpireTime(request.getExpireDays()));
        linkMapper.insert(link);
        log.info("[getOrCreate] 创建公开链接, panelId={}, expireTime={}", panelId, link.getExpireTime());
        return link;
    }
    /**
     * 更新既有公开链接：无上下文旧链接补齐快照并轮换令牌；密码仅在启用保护且提交非空密码时覆盖；
     * 每次保存刷新有效期（分享者主动续期）。
     * // by [GLM] CHB Sonar S3776：自 getOrCreate 提取，语义不变。
     */
    private void updateExistingLink(BiPanelLink link, LinkRequest request, String userId, String username,
                                    Long deptId, List<String> deptIds) {
        // 旧链接迁移后没有创建者上下文：由当前认证用户补齐快照并轮换令牌，使旧 URL 失效。
        if (link.getContextSnapshot() == null || link.getContextSnapshot().isBlank()) {
            link.setToken(HexFormat.of().formatHex(randomTokenBytes()));
            link.setContextSnapshot(buildContextSnapshot(userId, username, deptId, deptIds));
        }
        if (request.getValid() != null) {
            link.setValid(request.getValid());
        }
        if (request.getEnablePwd() != null) {
            link.setEnablePwd(request.getEnablePwd());
        }
        // 【等保2.0】密码：仅在启用保护且提交了非空密码时覆盖（哈希）；关闭保护则清除
        if (link.getEnablePwd() != null && link.getEnablePwd() == 1) {
            if (request.getPwd() != null && !request.getPwd().isBlank()) {
                assertPasswordStrength(request.getPwd());
                link.setPwd(PASSWORD_ENCODER.encode(request.getPwd()));
            }
        } else {
            link.setPwd(null);
        }
        // 每次保存刷新有效期（分享者主动续期）；也可通过 expireDays 指定
        link.setExpireTime(resolveExpireTime(request.getExpireDays()));
        linkMapper.updateById(link);
        log.info("[getOrCreate] 更新公开链接, panelId={}, expireTime={}", link.getPanelId(), link.getExpireTime());
    }
    /**
     * 根据大屏 ID 查询其公开链接信息。
     */
    @Override
    public LinkVO getByPanelId(Long panelId) {
        log.info("[getByPanelId] 查询公开链接, panelId={}", panelId);
        BiPanelLink link = linkMapper.selectByPanelId(panelId);
        if (link == null) {
            log.debug("[getByPanelId] 公开链接不存在, panelId={}", panelId);
            return null;
        }
        LinkVO vo = LinkVO.fromEntity(link);
        vo.setLinkUrl("/bi/view/" + link.getToken());
        log.debug("[getByPanelId] 查询完成, panelId={}", panelId);
        return vo;
    }
    @Override
    public Map<String, Object> getContextSnapshot(String token) {
        BiPanelLink link = linkMapper.selectByToken(token);
        // by [Codex] Sonar S1067：条件卫语句拆分，单条表达式不超过 2 个条件运算符
        if (link == null || link.getValid() == null) {
            throw new BusinessException(LINK_INVALID_MSG);
        }
        if (link.getValid() != 1) {
            throw new BusinessException(LINK_INVALID_MSG);
        }
        if (link.getContextSnapshot() == null || link.getContextSnapshot().isBlank()) {
            throw new BusinessException(LINK_INVALID_MSG);
        }
        // 【等保2.0】数据取数通道同样受链接时效约束
        assertNotExpired(link);
        try {
            Map<String, Object> snapshot = objectMapper.readValue(link.getContextSnapshot(),
                    new com.fasterxml.jackson.core.type.TypeReference<Map<String, Object>>() {});
            return Map.of(
                    "userId", Long.valueOf(String.valueOf(snapshot.get("CURRENT_USER_ID"))),
                    "username", String.valueOf(snapshot.get("CURRENT_USER_NAME")),
                    "deptId", Long.valueOf(String.valueOf(snapshot.get("CURRENT_USER_DEPT"))),
                    "deptIds", snapshot.get("CURRENT_DEPT_AND_CHILDREN"));
        } catch (JsonProcessingException | RuntimeException e) {
            // by [Codex] Sonar S1166：记录异常上下文后再转为业务异常
            log.warn("[getContextSnapshot] 分享者上下文快照无效, token={}", token, e);
            throw new BusinessException("分享者上下文快照无效");
        }
    }
    /**
     * 根据大屏 ID 删除其公开链接。
     */
    @Override
    public void deleteByPanelId(Long panelId) {
        log.info("[deleteByPanelId] 删除公开链接, panelId={}", panelId);
        linkMapper.deleteByPanelId(panelId);
        log.info("[deleteByPanelId] 公开链接删除完成, panelId={}", panelId);
    }
    /** 【等保2.0 B3-11】密码失败限流 + BCrypt 校验（S1541：自 viewByLinkId 提取，口径不变） */
    private void assertLinkPassword(BiPanelLink link, String token, String pwd) {
        String failKey = linkFailKey(token, currentClientIp());
        String failCount = redisTemplate.opsForValue().get(failKey);
        if (failCount != null && Integer.parseInt(failCount) >= MAX_LINK_FAIL) {
            log.warn("[viewByLinkId] 链接密码尝试次数超限, key={}", failKey);
            throw new BusinessException("密码错误次数过多，请 15 分钟后重试");
        }
        if (!verifyAndUpgradePassword(link, pwd)) {
            Long times = redisTemplate.execute(LINK_FAIL_SCRIPT, List.of(failKey),
                    String.valueOf(LINK_FAIL_WINDOW.toSeconds()));
            log.warn("[viewByLinkId] 密码错误, 累计 {} 次", times);
            throw new BusinessException("密码错误");
        }
        // 校验通过即清零，正常用户偶发输错不影响后续访问
        redisTemplate.delete(failKey);
    }
    /**
     * 通过公开链接 ID 查看大屏内容（含密码校验）。
     * 校验链接有效性、密码正确性后加载大屏及图表数据。
     */
    @Override
    public PanelVO viewByLinkId(String token, String pwd) {
        log.info("[viewByLinkId] 公开查看大屏");
        BiPanelLink link = linkMapper.selectByToken(token);
        if (link == null) {
            log.error("[viewByLinkId] 链接不存在");
            throw new BusinessException("链接不存在");
        }
        if (link.getValid() == null || link.getValid() != 1) {
            log.error("[viewByLinkId] 链接已失效");
            throw new BusinessException("链接已失效");
        }
        // 【等保2.0】链接时效校验：到期自动拒绝公开访问
        assertNotExpired(link);
        if (link.getEnablePwd() != null && link.getEnablePwd() == 1) {
            // 【等保2.0 B3-11】失败次数超限直接拒绝，避免在线暴力枚举链接密码（S1541 提取）
            assertLinkPassword(link, token, pwd);
        }
        if (link.getContextSnapshot() == null || link.getContextSnapshot().isBlank()) {
            throw new BusinessException("该旧链接缺少可验证的分享者上下文，请由有权限的用户重新创建分享链接");
        }
        BiPanelGroup panel = panelGroupMapper.selectById(link.getPanelId());
        if (panel == null) {
            log.error("[viewByLinkId] 大屏不存在, panelId={}", link.getPanelId());
            throw new BusinessException("驾驶舱不存在");
        }
        // 草稿/发布分离：链接视图读发布冻结内容（保存草稿不影响公开链接） // by [GLM] ZR
        List<BiChartView> frozenCharts = panelService.applyPublishedContent(panel);
        PanelVO vo = PanelVO.fromEntity(panel);
        if (frozenCharts == null) {
            frozenCharts = chartViewMapper.selectByPanelId(panel.getId());
        }
        vo.setCharts(frozenCharts.stream()
                .map(ChartVO::fromEntity)
                .collect(Collectors.toList()));
        log.info("[viewByLinkId] 公开查看完成, panelId={}, 图表数={}", panel.getId(), vo.getCharts().size());
        return vo;
    }
}
