package com.aidemo.api.agent.service;

import com.aidemo.api.agent.config.AiAgentProperties;
import com.aidemo.api.agent.entity.AiContentChangeLog;
import com.aidemo.api.agent.entity.AiContentSummary;
import com.aidemo.api.agent.entity.AiContentVersion;
import com.aidemo.api.agent.mapper.AiContentVersionMapper;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.id.SnowflakeIdGenerator;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * 内容型配置版本服务：提示词、技能 SOP、工具说明、话术模板、消息统一按「编码 + 版本」管理。
 *
 * <p>行为约定：
 * <ol>
 *   <li><b>生效版本唯一</b>：数据库用生成列 + 唯一索引兜底，服务层在发布/回滚时先归档旧生效版本，
 *       并发发布撞唯一键时按「已生效」幂等返回，不会出现两个 PUBLISHED。</li>
 *   <li><b>读取优先 DB、缺失回退</b>：{@link #resolve} 只在存在已发布版本且正文非空时覆盖，
 *       否则原样返回调用方给的兜底值，回退策略对调用点显式可见。</li>
 *   <li><b>写入即失效缓存</b>：发布、回滚、归档、导入都会清掉对应编码与类型快照，
 *       避免「改了库、进程里还是旧话术」。</li>
 *   <li><b>全量审计</b>：每次状态变化写 {@code ai_content_change_log}，记录操作人、前后版本与原因。</li>
 * </ol>
 *
 * <p>本类不包含任何业务正文：内容类型与编码都是调用方传入的字符串，正文只存在于数据库。
 */
@Slf4j
@Service
public class ContentVersionService {

    /** Agent 系统提示词 */
    public static final String TYPE_AGENT_PROMPT = "AGENT_PROMPT";
    /** 技能 SOP 正文 */
    public static final String TYPE_SKILL_INSTRUCTION = "SKILL_INSTRUCTION";
    /** 工具功能说明 */
    public static final String TYPE_TOOL_DESCRIPTION = "TOOL_DESCRIPTION";
    /** 话术模板（键为 AnswerTemplates 的属性名） */
    public static final String TYPE_ANSWER_TEMPLATE = "ANSWER_TEMPLATE";
    /** 用户可见消息文案 */
    public static final String TYPE_MESSAGE = "MESSAGE";

    private static final String STATUS_DRAFT = "DRAFT";
    private static final String STATUS_PUBLISHED = "PUBLISHED";
    private static final String STATUS_ARCHIVED = "ARCHIVED";

    private static final String ACTION_SAVE_DRAFT = "SAVE_DRAFT";
    private static final String ACTION_PUBLISH = "PUBLISH";
    private static final String ACTION_ROLLBACK = "ROLLBACK";
    private static final String ACTION_ARCHIVE = "ARCHIVE";

    private static final Pattern TYPE_PATTERN = Pattern.compile("^[A-Z][A-Z0-9_]{1,31}$");
    private static final Pattern CODE_PATTERN = Pattern.compile("^[A-Za-z0-9_.:-]{1,128}$");

    private static final int MAX_BODY_CHARS = 200_000;
    private static final int MAX_NOTE_CHARS = 500;

    private final AiContentVersionMapper mapper;
    private final SnowflakeIdGenerator idGenerator;
    private final AgentErrorMessages errors;
    private final AiAgentProperties properties;
    private final long cacheTtlMillis;

    private final ConcurrentHashMap<BodyKey, CachedBody> bodyCache = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<TypeKey, CachedSnapshot> typeCache = new ConcurrentHashMap<>();

    public ContentVersionService(AiContentVersionMapper mapper,
                                 SnowflakeIdGenerator idGenerator,
                                 AgentErrorMessages errors,
                                 AiAgentProperties properties) {
        this.mapper = mapper;
        this.idGenerator = idGenerator;
        this.errors = errors;
        this.properties = properties;
        AiAgentProperties.ContentVersioning cfg =
                properties == null ? null : properties.getContentVersioning();
        long ttlSeconds = cfg == null ? 30L : cfg.getCacheTtlSeconds();
        this.cacheTtlMillis = Duration.ofSeconds(Math.max(1L, ttlSeconds)).toMillis();
    }

    // ------------------------------------------------------------------
    // 读取
    // ------------------------------------------------------------------

    /**
     * 取已发布正文；没有生效版本时返回空。
     */
    public Optional<String> publishedBody(long tenantId, String contentType, String contentCode) {
        String type = normalizeType(contentType);
        String code = normalizeCode(contentCode);
        if (code.isEmpty()) {
            return Optional.empty();
        }
        BodyKey key = new BodyKey(tenantId, type, code);
        long now = System.currentTimeMillis();
        CachedBody cached = bodyCache.get(key);
        if (cached != null && cached.expiresAt() > now) {
            return Optional.ofNullable(cached.body());
        }
        AiContentVersion row = mapper.findPublished(tenantId, type, code);
        String body = row == null || row.getBody() == null || row.getBody().isBlank()
                ? null : row.getBody();
        bodyCache.put(key, new CachedBody(body, now + cacheTtlMillis));
        return Optional.ofNullable(body);
    }

    /**
     * 有已发布正文就用库里的，否则用调用方给的兜底值。
     *
     * <p>兜底值只在该编码从未发布过内容时使用，绝不把「空正文」当作有效版本静默生效。
     */
    public String resolve(long tenantId, String contentType, String contentCode, String fallback) {
        return publishedBody(tenantId, contentType, contentCode).orElse(fallback);
    }

    /**
     * 取某类型下全部已发布正文（编码 -> 正文），用于模板批量覆盖。
     */
    public Map<String, String> publishedMap(long tenantId, String contentType) {
        String type = normalizeType(contentType);
        TypeKey key = new TypeKey(tenantId, type);
        long now = System.currentTimeMillis();
        CachedSnapshot cached = typeCache.get(key);
        if (cached != null && cached.expiresAt() > now) {
            return cached.values();
        }
        Map<String, String> values = new LinkedHashMap<>();
        for (AiContentVersion row : mapper.listPublishedByType(tenantId, type)) {
            if (row.getBody() != null && !row.getBody().isBlank()) {
                values.put(row.getContentCode(), row.getBody());
            }
        }
        Map<String, String> snapshot = Map.copyOf(values);
        typeCache.put(key, new CachedSnapshot(snapshot, now + cacheTtlMillis));
        return snapshot;
    }

    public List<AiContentVersion> listVersions(long tenantId, String contentType, String contentCode) {
        return mapper.listVersions(tenantId, normalizeType(contentType), normalizeCode(contentCode));
    }

    public List<AiContentChangeLog> history(long tenantId, String contentType, String contentCode, int limit) {
        int safeLimit = Math.max(1, Math.min(limit, 200));
        return mapper.listLogs(tenantId, normalizeType(contentType), normalizeCode(contentCode), safeLimit);
    }

    /**
     * 按类型/编码聚合版本概览，供管理端列表使用。
     */
    public List<AiContentSummary> listSummaries(long tenantId, String contentType, String contentCode, int limit) {
        String type = contentType == null || contentType.isBlank() ? null : normalizeType(contentType);
        String code = contentCode == null || contentCode.isBlank() ? null : normalizeCode(contentCode);
        int safeLimit = Math.max(1, Math.min(limit, 500));
        return mapper.listSummaries(tenantId, type, code, safeLimit);
    }

    // ------------------------------------------------------------------
    // 写入
    // ------------------------------------------------------------------

    /**
     * 保存草稿：版本号在既有最大版本上 +1，正文做 SHA-256 校验和。
     *
     * @return 新草稿版本号
     */
    @Transactional(rollbackFor = Exception.class)
    public int saveDraft(long tenantId, String contentType, String contentCode,
                         String body, String changeNote, String operator) {
        String type = normalizeType(contentType);
        String code = normalizeCode(contentCode);
        requireCode(code);
        String normalizedBody = requireBody(body);
        String op = requireOperator(operator);
        Integer max = mapper.maxVersion(tenantId, type, code);
        int next = (max == null ? 0 : max) + 1;

        AiContentVersion entity = new AiContentVersion();
        entity.setId(idGenerator.nextId());
        entity.setTenantId(tenantId);
        entity.setContentType(type);
        entity.setContentCode(code);
        entity.setVersion(next);
        entity.setBody(normalizedBody);
        entity.setChecksum(sha256(normalizedBody));
        entity.setStatus(STATUS_DRAFT);
        entity.setChangeNote(truncateNote(changeNote));
        entity.setCreatedBy(op);
        mapper.insert(entity);
        audit(tenantId, type, code, ACTION_SAVE_DRAFT, currentPublishedVersion(tenantId, type, code),
                next, op, changeNote);
        invalidate(tenantId, type, code);
        log.info("[内容版本] 保存草稿 type={} code={} version={} operator={}", type, code, next, op);
        return next;
    }

    /**
     * 发布指定版本。目标版本已是生效版本时幂等返回，不重复归档、不重复记流水。
     */
    @Transactional(rollbackFor = Exception.class)
    public void publish(long tenantId, String contentType, String contentCode,
                        int version, String changeNote, String operator) {
        String type = normalizeType(contentType);
        String code = normalizeCode(contentCode);
        requireCode(code);
        String op = requireOperator(operator);

        AiContentVersion target = mapper.findVersion(tenantId, type, code, version);
        if (target == null) {
            throw errors.error(404, AiAgentProperties.ErrorMessages.CONTENT_VERSION_NOT_FOUND,
                    "version", String.valueOf(version));
        }
        if (STATUS_PUBLISHED.equals(target.getStatus())) {
            log.debug("[内容版本] 目标版本已生效，幂等跳过 type={} code={} version={}", type, code, version);
            return;
        }
        Integer previous = currentPublishedVersion(tenantId, type, code);
        mapper.archivePublished(tenantId, type, code);
        try {
            mapper.markPublished(tenantId, target.getId(), op, null);
        } catch (DuplicateKeyException duplicate) {
            // 并发发布：另一个事务已经让同编码生效，按幂等处理
            log.info("[内容版本] 并发发布命中唯一约束，按已生效处理 type={} code={} version={}",
                    type, code, version);
            invalidate(tenantId, type, code);
            return;
        }
        audit(tenantId, type, code, ACTION_PUBLISH, previous, version, op, changeNote);
        invalidate(tenantId, type, code);
        log.info("[内容版本] 发布生效 type={} code={} from={} to={} operator={}",
                type, code, previous, version, op);
    }

    /**
     * 回滚：把历史版本重新发布为生效版本，并记录回滚来源。
     */
    @Transactional(rollbackFor = Exception.class)
    public void rollback(long tenantId, String contentType, String contentCode,
                         int targetVersion, String changeNote, String operator) {
        String type = normalizeType(contentType);
        String code = normalizeCode(contentCode);
        requireCode(code);
        String op = requireOperator(operator);

        AiContentVersion target = mapper.findVersion(tenantId, type, code, targetVersion);
        if (target == null) {
            throw errors.error(404, AiAgentProperties.ErrorMessages.CONTENT_VERSION_NOT_FOUND,
                    "version", String.valueOf(targetVersion));
        }
        Integer previous = currentPublishedVersion(tenantId, type, code);
        if (previous != null && previous == targetVersion) {
            log.debug("[内容版本] 目标版本已是生效版本，幂等跳过回滚 type={} code={} version={}",
                    type, code, targetVersion);
            return;
        }
        mapper.archivePublished(tenantId, type, code);
        try {
            mapper.markPublished(tenantId, target.getId(), op, previous);
        } catch (DuplicateKeyException duplicate) {
            log.info("[内容版本] 并发回滚命中唯一约束，按已生效处理 type={} code={} version={}",
                    type, code, targetVersion);
            invalidate(tenantId, type, code);
            return;
        }
        audit(tenantId, type, code, ACTION_ROLLBACK, previous, targetVersion, op, changeNote);
        invalidate(tenantId, type, code);
        log.info("[内容版本] 回滚生效 type={} code={} from={} to={} operator={}",
                type, code, previous, targetVersion, op);
    }

    /**
     * 归档指定版本；归档生效版本后该编码回到「无生效版本」，读取侧回退兜底值。
     */
    @Transactional(rollbackFor = Exception.class)
    public void archive(long tenantId, String contentType, String contentCode,
                        int version, String changeNote, String operator) {
        String type = normalizeType(contentType);
        String code = normalizeCode(contentCode);
        requireCode(code);
        String op = requireOperator(operator);

        AiContentVersion target = mapper.findVersion(tenantId, type, code, version);
        if (target == null) {
            throw errors.error(404, AiAgentProperties.ErrorMessages.CONTENT_VERSION_NOT_FOUND,
                    "version", String.valueOf(version));
        }
        Integer previous = currentPublishedVersion(tenantId, type, code);
        mapper.archiveById(tenantId, target.getId());
        audit(tenantId, type, code, ACTION_ARCHIVE, previous, version, op, changeNote);
        invalidate(tenantId, type, code);
        log.info("[内容版本] 归档 type={} code={} version={} operator={}", type, code, version, op);
    }

    /**
     * 把「当前业务表里的正文」同步成生效版本。
     *
     * <p>用于兼容既有管理入口：智能体/技能/工具编辑保存后仍应立即生效。正文与当前生效版本
     * 完全一致时不新增版本，避免每次保存都产生无意义流水。
     *
     * @return 当前生效版本号；正文为空时返回 null
     */
    @Transactional(rollbackFor = Exception.class)
    public Integer syncPublishedBody(long tenantId, String contentType, String contentCode,
                                     String body, String operator) {
        return syncPublishedBody(tenantId, contentType, contentCode, body, operator, configuredSyncNote());
    }

    /**
     * 同 {@link #syncPublishedBody(long, String, String, String, String)}，可显式指定审计原因。
     */
    @Transactional(rollbackFor = Exception.class)
    public Integer syncPublishedBody(long tenantId, String contentType, String contentCode,
                                     String body, String operator, String changeNote) {
        if (body == null || body.isBlank()) {
            return null;
        }
        String type = normalizeType(contentType);
        String code = normalizeCode(contentCode);
        requireCode(code);
        String op = requireOperator(operator);
        AiContentVersion current = mapper.findPublished(tenantId, type, code);
        if (current != null && Objects.equals(current.getBody(), body)) {
            return current.getVersion();
        }
        int version = saveDraft(tenantId, type, code, body, changeNote, op);
        publish(tenantId, type, code, version, changeNote, op);
        return version;
    }

    /**
     * 清空缓存（运维/联调用）。
     */
    public void evictAll() {
        bodyCache.clear();
        typeCache.clear();
    }

    public void evict(long tenantId, String contentType, String contentCode) {
        String type = normalizeType(contentType);
        String code = normalizeCode(contentCode);
        invalidate(tenantId, type, code);
    }

    // ------------------------------------------------------------------
    // 内部
    // ------------------------------------------------------------------

    private Integer currentPublishedVersion(long tenantId, String type, String code) {
        AiContentVersion current = mapper.findPublished(tenantId, type, code);
        return current == null ? null : current.getVersion();
    }

    /**
     * 既有管理入口保存正文时的审计原因，来自配置；未配置时不记录原因。
     */
    public String configuredSyncNote() {
        AiAgentProperties.ContentVersioning cfg = properties == null
                ? null : properties.getContentVersioning();
        return cfg == null ? null : cfg.getSyncNote();
    }

    /**
     * 从当前配置导入草稿时的审计原因，来自配置；未配置时不记录原因。
     */
    public String configuredImportNote() {
        AiAgentProperties.ContentVersioning cfg = properties == null
                ? null : properties.getContentVersioning();
        return cfg == null ? null : cfg.getImportNote();
    }

    private void invalidate(long tenantId, String type, String code) {
        bodyCache.remove(new BodyKey(tenantId, type, code));
        typeCache.remove(new TypeKey(tenantId, type));
    }

    private void audit(long tenantId, String type, String code, String action,
                       Integer fromVersion, Integer toVersion, String operator, String reason) {
        AiContentChangeLog entry = new AiContentChangeLog();
        entry.setId(idGenerator.nextId());
        entry.setTenantId(tenantId);
        entry.setContentType(type);
        entry.setContentCode(code);
        entry.setAction(action);
        entry.setFromVersion(fromVersion);
        entry.setToVersion(toVersion);
        entry.setOperator(operator);
        entry.setReason(truncateNote(reason));
        mapper.insertLog(entry);
    }

    private String normalizeType(String contentType) {
        String type = contentType == null ? "" : contentType.trim().toUpperCase(Locale.ROOT);
        if (!TYPE_PATTERN.matcher(type).matches()) {
            throw errors.error(400, AiAgentProperties.ErrorMessages.CONTENT_TYPE_INVALID,
                    "type", String.valueOf(contentType));
        }
        return type;
    }

    private String normalizeCode(String contentCode) {
        return contentCode == null ? "" : contentCode.trim();
    }

    private void requireCode(String code) {
        if (code.isEmpty() || !CODE_PATTERN.matcher(code).matches()) {
            throw errors.error(400, AiAgentProperties.ErrorMessages.CONTENT_CODE_INVALID, "code", code);
        }
    }

    private String requireBody(String body) {
        if (body == null || body.isBlank()) {
            throw errors.error(400, AiAgentProperties.ErrorMessages.CONTENT_BODY_EMPTY);
        }
        if (body.length() > MAX_BODY_CHARS) {
            throw errors.error(400, AiAgentProperties.ErrorMessages.CONTENT_BODY_TOO_LONG,
                    "limit", String.valueOf(MAX_BODY_CHARS));
        }
        return body;
    }

    private String requireOperator(String operator) {
        String op = operator == null ? "" : operator.trim();
        return op.isEmpty() ? "unknown" : (op.length() > 64 ? op.substring(0, 64) : op);
    }

    private String truncateNote(String note) {
        if (note == null) {
            return null;
        }
        String trimmed = note.trim();
        if (trimmed.isEmpty()) {
            return null;
        }
        return trimmed.length() > MAX_NOTE_CHARS ? trimmed.substring(0, MAX_NOTE_CHARS) : trimmed;
    }

    static String sha256(String body) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(body.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }

    private record BodyKey(long tenantId, String type, String code) {
    }

    private record TypeKey(long tenantId, String type) {
    }

    private record CachedBody(String body, long expiresAt) {
    }

    private record CachedSnapshot(Map<String, String> values, long expiresAt) {
    }
}
