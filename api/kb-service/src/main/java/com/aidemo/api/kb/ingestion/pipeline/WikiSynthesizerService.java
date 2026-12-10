package com.aidemo.api.kb.ingestion.pipeline;

import com.aidemo.api.kb.base.entity.KbApprovalRecord;
import com.aidemo.api.kb.base.entity.KbBase;
import com.aidemo.api.kb.base.entity.KbChunk;
import com.aidemo.api.kb.base.entity.KbDocument;
import com.aidemo.api.kb.base.entity.KbWikiPage;
import com.aidemo.api.kb.base.mapper.KbApprovalRecordMapper;
import com.aidemo.api.kb.base.mapper.KbBaseMapper;
import com.aidemo.api.kb.base.mapper.KbChunkMapper;
import com.aidemo.api.kb.base.mapper.KbDocWikiRelMapper;
import com.aidemo.api.kb.base.mapper.KbDocumentMapper;
import com.aidemo.api.kb.base.mapper.KbWikiPageMapper;
import com.aidemo.api.kb.common.approval.ApprovalAction;
import com.aidemo.api.kb.common.approval.ApprovalStatus;
import com.aidemo.api.kb.common.approval.BizType;
import com.aidemo.api.kb.common.event.KbIngestionCompletedEvent;
import com.aidemo.api.kb.common.org.PermissionBucketUtil;
import com.aidemo.api.kb.common.util.AiResultJsonCleaner;
import com.aidemo.api.kb.ingestion.clean.VariantScopeExtractor;
import com.aidemo.api.kb.ingestion.client.AiGatewayClient;
import com.aidemo.api.kb.ingestion.config.IngestionProperties;
import com.aidemo.api.kb.ingestion.store.WikiEsWriter;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.id.SnowflakeIdGenerator;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * LLM Wiki 自动合成与增量融合服务：
 * - ES 主题查重 -> 网关 wiki-synthesizer 合成/合并 -> 乐观锁最多重试 3 次 -> 按 auto_publish_wiki 分流。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class WikiSynthesizerService {

    private static final String BIZ_SCENE_WIKI = "kb-wiki-synthesize";
    private static final int MAX_OPTIMISTIC_RETRIES = 3;

    static final String WIKI_JSON_SCHEMA = """
            {
              "type": "object",
              "properties": {
                "title": { "type": "string" },
                "aliases": { "type": "array", "items": { "type": "string" } },
                "summary": { "type": "string" },
                "changeLog": { "type": "string" },
                "hasConflict": { "type": "boolean" },
                "conflicts": {
                  "type": "array",
                  "items": {
                    "type": "object",
                    "properties": {
                      "field": { "type": "string" },
                      "oldValue": { "type": "string" },
                      "newValue": { "type": "string" },
                      "reason": { "type": "string" }
                    },
                    "required": ["field", "oldValue", "newValue", "reason"],
                    "additionalProperties": false
                  }
                }
              },
              "required": ["title", "aliases", "summary", "changeLog", "hasConflict", "conflicts"],
              "additionalProperties": false
            }
            """;

    private static final String PROMPT_CREATE =
            "你是企业知识库百科编纂专家。请严格依据给定文档核心切片与实体信息，输出 800~1500 字的结构化 Markdown 百科词条"
                    + "（包含概述、核心机制/规则、关联实体与适用边界），不得编造文档未提及的事实。"
                    + "严格按 JSON Schema 返回 title、aliases、summary、changeLog（注明“首次创建词条”），hasConflict 置为 false，conflicts 置为空数组。";

    private static final String PROMPT_MERGE = """
            你是企业知识库百科维护专家。请将“已有词条摘要”与“新文档核心切片”做增量融合：
            1) 保留仍然有效的历史信息；
            2) 若“已有词条”与“新文档”属于同一限定范围（相同 scope_key 或未区分 scope_key）且存在数值、规则、周期或结论矛盾，必须将 hasConflict 设为 true，并在 conflicts 中逐条列出 field、oldValue、newValue、reason；
            3) 若两者属于同一主题（相同 topic_key）但适用范围不同（不同 scope_key，如不同设备型号/预案等级/版本），严禁判为冲突（hasConflict 必须为 false，conflicts 为空数组），必须合并生成结构化 Markdown 多维度对照表（按 scope_key 分行对比核心条款、时限或参数）；
            4) 保持 800~1500 字结构化 Markdown；
            5) 在 changeLog 中清晰说明本次新增内容、对照表合并或冲突点。""";

    private final KbBaseMapper kbBaseMapper;
    private final KbChunkMapper chunkMapper;
    private final KbWikiPageMapper wikiPageMapper;
    private final KbApprovalRecordMapper approvalRecordMapper;
    private final WikiEsWriter wikiEsWriter;
    private final AiGatewayClient aiGatewayClient;
    private final IngestionProperties properties;
    private final SnowflakeIdGenerator idGenerator;
    private final ObjectMapper objectMapper;
    @Autowired(required = false)
    private KbDocumentMapper documentMapper;
    @Autowired(required = false)
    private KbDocWikiRelMapper docWikiRelMapper;

    public KbWikiPage synthesizeAndSync(KbIngestionCompletedEvent event) {
        long tenantId = event.tenantId();
        long kbId = event.kbId();
        long docId = event.docId();
        long operatorId = event.operatorId() != null ? event.operatorId() : 0L;

        List<KbChunk> chunks = chunkMapper.selectByDoc(tenantId, docId);
        if (chunks.isEmpty()) {
            log.info("文档无有效切片，跳过 Wiki 合成: docId={}", docId);
            return null;
        }
        String chunkText = chunks.stream()
                .map(KbChunk::getContent)
                .filter(StringUtils::hasText)
                .collect(Collectors.joining("\n---\n"));

        KbDocument doc = documentMapper != null ? documentMapper.selectById(tenantId, docId) : null;
        int docVersion = doc != null && doc.getDocVersion() != null ? doc.getDocVersion() : 1;
        String orgScope = doc != null ? doc.getOrgScope() : null;
        String aclRoles = doc != null ? doc.getVisibleRoles() : null;
        VariantScopeExtractor.TopicScope topicScope = VariantScopeExtractor.extract(doc, chunkText);
        String topicKey = topicScope.topicKey();
        String scopeKey = topicScope.scopeKey();
        String bucketHash = doc != null && StringUtils.hasText(doc.getPermBucketHash())
                ? doc.getPermBucketHash()
                : PermissionBucketUtil.computeBucketHash(tenantId, orgScope, aclRoles);

        Optional<Long> existingWikiId = wikiEsWriter.findDuplicateWikiId(
                tenantId, kbId, event.docTitle(), event.entityIds());
        KbWikiPage existing = existingWikiId
                .map(id -> wikiPageMapper.selectById(tenantId, id))
                .filter(p -> bucketHash.equals(p.getPermBucketHash() != null ? p.getPermBucketHash() : ""))
                .orElseGet(() -> {
                    if (!StringUtils.hasText(event.docTitle())) {
                        return null;
                    }
                    KbWikiPage byBucket = wikiPageMapper.selectByBucketAndTitle(
                            tenantId, kbId, bucketHash, event.docTitle().trim());
                    if (byBucket != null) {
                        return byBucket;
                    }
                    KbWikiPage byTitle = wikiPageMapper.selectByTitle(tenantId, kbId, event.docTitle().trim());
                    return (byTitle != null && bucketHash.equals(byTitle.getPermBucketHash() != null ? byTitle.getPermBucketHash() : ""))
                            ? byTitle : null;
                });

        KbWikiPage saved;
        if (existing == null) {
            saved = createNewWiki(tenantId, kbId, docId, operatorId, event, chunkText,
                    bucketHash, orgScope, aclRoles, topicKey, scopeKey);
        } else {
            saved = updateWithOptimisticRetry(
                    existing.getId(), tenantId, docId, operatorId, event, chunkText,
                    bucketHash, orgScope, aclRoles, topicKey, scopeKey);
        }

        if (docWikiRelMapper != null && saved != null && saved.getId() != null) {
            docWikiRelMapper.upsertActive(idGenerator.nextId(), tenantId, docId, docVersion, saved.getId());
        }
        if (saved != null && "ACTIVE".equalsIgnoreCase(saved.getGovernanceStatus()) && !Boolean.TRUE.equals(saved.getNeedReview())) {
            wikiEsWriter.indexWikiPage(saved);
        }
        return saved;
    }

    /** 源文档变更/下架级联 STALE 后，基于剩余有效源文档重新生成 Wiki；若无有效文档则归档并清理 ES。 */
    public KbWikiPage rebuildWikiFromActiveDocs(long tenantId, long wikiPageId, long operatorId) {
        KbWikiPage page = wikiPageMapper.selectById(tenantId, wikiPageId);
        if (page == null) {
            return null;
        }
        List<Long> relDocIds = docWikiRelMapper != null
                ? docWikiRelMapper.selectActiveDocIdsByWiki(tenantId, wikiPageId)
                : List.of();
        List<KbDocument> activeDocs = (relDocIds != null && !relDocIds.isEmpty() && documentMapper != null)
                ? documentMapper.selectActiveDocsByIds(tenantId, relDocIds)
                : List.of();
        if (activeDocs == null || activeDocs.isEmpty()) {
            page.setGovernanceStatus("ARCHIVED");
            page.setApprovalStatus(ApprovalStatus.REJECTED.name());
            page.setNeedReview(false);
            page.setLastChangeLog("关联有效源文档已全部下线，Wiki 自动归档");
            page.setUpdatedBy(operatorId);
            wikiPageMapper.updateWithVersion(page);
            wikiEsWriter.deleteWikiPage(tenantId, wikiPageId);
            return page;
        }
        StringBuilder mergedChunks = new StringBuilder();
        List<Long> activeIds = new ArrayList<>();
        for (KbDocument d : activeDocs) {
            activeIds.add(d.getId());
            List<KbChunk> chunks = chunkMapper.selectByDoc(tenantId, d.getId());
            for (KbChunk c : chunks) {
                if (StringUtils.hasText(c.getContent())) {
                    mergedChunks.append(c.getContent()).append("\n---\n");
                }
            }
        }
        String userPrompt = "文档标题：" + page.getTitle()
                + "\n有效源文档数：" + activeDocs.size()
                + "\n核心切片：\n" + mergedChunks;
        WikiSynthesizeOutput output = invokeSynthesizer(tenantId, PROMPT_CREATE, userPrompt);
        boolean locked = "HUMAN_LOCKED".equalsIgnoreCase(page.getSourceMode());
        if (locked) {
            page.setDraftTitle(StringUtils.hasText(output.getTitle()) ? output.getTitle().trim() : page.getTitle());
            page.setDraftSummary(output.getSummary());
            page.setConflictDetail(toJson(List.of(new WikiConflict("source_mode", "HUMAN_LOCKED", "REBUILD", "人工锁定页源文档变更，生成待复核草稿"))));
            page.setNeedReview(true);
            page.setLastChangeLog("源文档变更触发人工锁定页重算草稿待复核");
        } else {
            page.setTitle(StringUtils.hasText(output.getTitle()) ? output.getTitle().trim() : page.getTitle());
            page.setAliases(mergeStringLists(page.getAliases(), output.getAliases()));
            page.setSummary(output.getSummary());
            page.setSourceDocIds(toJson(activeIds));
            page.setGovernanceStatus("ACTIVE");
            page.setApprovalStatus(ApprovalStatus.APPROVED.name());
            page.setDraftTitle(null);
            page.setDraftSummary(null);
            page.setConflictDetail(null);
            page.setNeedReview(false);
            page.setLastChangeLog("源文档变更后基于有效文档自动重算生效");
        }
        page.setUpdatedBy(operatorId);
        wikiPageMapper.updateWithVersion(page);
        if ("ACTIVE".equalsIgnoreCase(page.getGovernanceStatus()) && !locked) {
            wikiEsWriter.indexWikiPage(page);
        }
        return page;
    }

    private KbWikiPage createNewWiki(long tenantId,
                                     long kbId,
                                     long docId,
                                     long operatorId,
                                     KbIngestionCompletedEvent event,
                                     String chunkText,
                                     String bucketHash,
                                     String orgScope,
                                     String aclRoles,
                                     String topicKey,
                                     String scopeKey) {
        String userPrompt = "文档标题：" + event.docTitle()
                + "\n主题(topic_key)：" + (StringUtils.hasText(topicKey) ? topicKey : "")
                + "\n适用范围(scope_key)：" + (StringUtils.hasText(scopeKey) ? scopeKey : "")
                + "\n核心实体：" + (event.entityIds() != null ? event.entityIds() : List.of())
                + "\n核心切片：\n" + chunkText;
        WikiSynthesizeOutput output = invokeSynthesizer(tenantId, PROMPT_CREATE, userPrompt);

        KbWikiPage page = new KbWikiPage();
        page.setId(idGenerator.nextId());
        page.setTenantId(tenantId);
        page.setKbId(kbId);
        page.setPermBucketHash(bucketHash);
        page.setOrgScope(orgScope);
        page.setAclRoles(aclRoles);
        page.setTopicKey(topicKey);
        page.setScopeKey(scopeKey);
        page.setTitle(StringUtils.hasText(output.getTitle()) ? output.getTitle().trim() : event.docTitle());
        page.setAliases(toJson(output.getAliases() != null ? output.getAliases() : List.of()));
        page.setSummary(output.getSummary());
        page.setSourceDocIds(toJson(List.of(docId)));
        page.setEntityIds(toJson(event.entityIds() != null ? event.entityIds() : List.of()));
        page.setApprovalStatus(ApprovalStatus.APPROVED.name());
        page.setGovernanceStatus("ACTIVE");
        page.setSourceMode("AI_AUTO");
        page.setVersion(1);
        page.setLastChangeLog(output.getChangeLog());
        page.setNeedReview(false);
        page.setCreatedBy(operatorId);
        page.setUpdatedBy(operatorId);
        wikiPageMapper.insert(page);
        return page;
    }

    private KbWikiPage updateWithOptimisticRetry(long wikiId,
                                                 long tenantId,
                                                 long docId,
                                                 long operatorId,
                                                 KbIngestionCompletedEvent event,
                                                 String chunkText,
                                                 String bucketHash,
                                                 String orgScope,
                                                 String aclRoles,
                                                 String newTopicKey,
                                                 String newScopeKey) {
        for (int attempt = 1; attempt <= MAX_OPTIMISTIC_RETRIES; attempt++) {
            KbWikiPage latest = wikiPageMapper.selectById(tenantId, wikiId);
            if (latest == null) {
                throw new BusinessException(404, "待合并 Wiki 词条不存在: " + wikiId);
            }
            String existingTopic = StringUtils.hasText(latest.getTopicKey()) ? latest.getTopicKey() : "";
            String existingScope = StringUtils.hasText(latest.getScopeKey()) ? latest.getScopeKey() : "";
            boolean isDifferentVariant = StringUtils.hasText(newScopeKey)
                    && StringUtils.hasText(existingScope)
                    && !containsScope(existingScope, newScopeKey);

            String userPrompt = "已有词条标题：" + latest.getTitle()
                    + "\n已有词条 topic_key：" + existingTopic
                    + "\n已有词条 scope_key：" + existingScope
                    + "\n已有词条摘要：\n" + latest.getSummary()
                    + "\n\n新文档标题：" + event.docTitle()
                    + "\n新文档 topic_key：" + (StringUtils.hasText(newTopicKey) ? newTopicKey : "")
                    + "\n新文档 scope_key：" + (StringUtils.hasText(newScopeKey) ? newScopeKey : "")
                    + "\n新文档核心实体：" + (event.entityIds() != null ? event.entityIds() : List.of())
                    + "\n新文档核心切片：\n" + chunkText;
            WikiSynthesizeOutput output = invokeSynthesizer(tenantId, PROMPT_MERGE, userPrompt);

            boolean locked = "HUMAN_LOCKED".equalsIgnoreCase(latest.getSourceMode());
            boolean hasConflict = !isDifferentVariant
                    && (output.isHasConflict() || (output.getConflicts() != null && !output.getConflicts().isEmpty()));

            latest.setPermBucketHash(bucketHash);
            latest.setOrgScope(orgScope);
            latest.setAclRoles(aclRoles);
            if (StringUtils.hasText(newTopicKey)) {
                latest.setTopicKey(newTopicKey.trim());
            }
            if (StringUtils.hasText(newScopeKey)) {
                latest.setScopeKey(mergeScopeKeys(existingScope, newScopeKey));
            }
            latest.setSourceDocIds(appendDocId(latest.getSourceDocIds(), docId));
            latest.setEntityIds(mergeStringLists(latest.getEntityIds(), event.entityIds()));
            latest.setLastChangeLog(output.getChangeLog());
            latest.setUpdatedBy(operatorId);

            if (locked || hasConflict) {
                latest.setDraftTitle(StringUtils.hasText(output.getTitle()) ? output.getTitle().trim() : latest.getTitle());
                latest.setDraftSummary(output.getSummary());
                List<WikiConflict> conflictList = output.getConflicts() != null && !output.getConflicts().isEmpty()
                        ? output.getConflicts()
                        : List.of(new WikiConflict("source_mode", "HUMAN_LOCKED", "AI_MERGE", "命中人工锁定页，待人工复核采纳"));
                latest.setConflictDetail(toJson(conflictList));
                latest.setNeedReview(true);
                if (!"ACTIVE".equalsIgnoreCase(latest.getGovernanceStatus())) {
                    latest.setGovernanceStatus("DRAFT");
                    latest.setApprovalStatus(ApprovalStatus.PENDING.name());
                }
            } else {
                latest.setTitle(StringUtils.hasText(output.getTitle()) ? output.getTitle().trim() : latest.getTitle());
                latest.setAliases(mergeStringLists(latest.getAliases(), output.getAliases()));
                latest.setSummary(output.getSummary());
                latest.setDraftTitle(null);
                latest.setDraftSummary(null);
                latest.setConflictDetail(null);
                latest.setGovernanceStatus("ACTIVE");
                latest.setApprovalStatus(ApprovalStatus.APPROVED.name());
                latest.setNeedReview(false);
            }

            int updated = wikiPageMapper.updateWithVersion(latest);
            if (updated == 1) {
                latest.setVersion(latest.getVersion() + 1);
                return latest;
            }
            log.warn("Wiki 乐观锁更新冲突，准备重试: wikiId={}, attempt={}/{}", wikiId, attempt, MAX_OPTIMISTIC_RETRIES);
        }
        throw new BusinessException(409, "Wiki 词条并发更新冲突，重试 " + MAX_OPTIMISTIC_RETRIES + " 次后仍失败: " + wikiId);
    }

    private WikiSynthesizeOutput invokeSynthesizer(long tenantId, String systemPrompt, String userPrompt) {
        AiGatewayClient.ChatResult res = aiGatewayClient.chatCompletion(
                tenantId,
                BIZ_SCENE_WIKI,
                properties.getAiGateway().getWikiLogicCode(),
                systemPrompt,
                userPrompt,
                0.2,
                WIKI_JSON_SCHEMA
        );
        if (!StringUtils.hasText(res.getContent())) {
            throw new BusinessException(502, "wiki-synthesizer 返回内容为空");
        }
        return objectMapper.readValue(AiResultJsonCleaner.clean(res.getContent()), WikiSynthesizeOutput.class);
    }

    private void writePendingApprovalRecord(long tenantId, long wikiId, long operatorId) {
        KbApprovalRecord approval = new KbApprovalRecord();
        approval.setId(idGenerator.nextId());
        approval.setTenantId(tenantId);
        approval.setBizType(BizType.WIKI.name());
        approval.setBizId(wikiId);
        approval.setAction(ApprovalAction.SUBMIT.name());
        approval.setFromStatus(ApprovalStatus.DRAFT.name());
        approval.setToStatus(ApprovalStatus.PENDING.name());
        approval.setOperatorId(operatorId);
        approval.setOperatorName("wiki-auto-sync");
        approval.setComment("LLM Wiki 自动合成，等待管理员审批");
        approval.setCreatedBy(operatorId);
        approvalRecordMapper.insert(approval);
    }

    private String appendDocId(String existingJson, long docId) {
        Set<Long> ids = new LinkedHashSet<>();
        if (StringUtils.hasText(existingJson)) {
            List<Long> parsed = objectMapper.readValue(existingJson, new TypeReference<>() {});
            if (parsed != null) {
                ids.addAll(parsed);
            }
        }
        ids.add(docId);
        return toJson(new ArrayList<>(ids));
    }

    private String mergeStringLists(String existingJson, List<String> incoming) {
        Set<String> merged = new LinkedHashSet<>();
        if (StringUtils.hasText(existingJson)) {
            List<String> parsed = objectMapper.readValue(existingJson, new TypeReference<>() {});
            if (parsed != null) {
                parsed.stream().filter(StringUtils::hasText).forEach(merged::add);
            }
        }
        if (incoming != null) {
            incoming.stream().filter(StringUtils::hasText).forEach(merged::add);
        }
        return toJson(new ArrayList<>(merged));
    }

    private String toJson(Object value) {
        return objectMapper.writeValueAsString(value);
    }

    private static boolean containsScope(String existingScopeCsv, String targetScope) {
        if (!StringUtils.hasText(existingScopeCsv) || !StringUtils.hasText(targetScope)) {
            return false;
        }
        String target = targetScope.trim();
        for (String part : existingScopeCsv.split(",")) {
            if (part.trim().equalsIgnoreCase(target)) {
                return true;
            }
        }
        return false;
    }

    private static String mergeScopeKeys(String existingScopeCsv, String newScope) {
        Set<String> set = new LinkedHashSet<>();
        if (StringUtils.hasText(existingScopeCsv)) {
            for (String part : existingScopeCsv.split(",")) {
                if (StringUtils.hasText(part)) {
                    set.add(part.trim());
                }
            }
        }
        if (StringUtils.hasText(newScope)) {
            set.add(newScope.trim());
        }
        return String.join(",", set);
    }

    @Data
    public static class WikiSynthesizeOutput {
        private String title;
        private List<String> aliases;
        private String summary;
        private String changeLog;
        private boolean hasConflict;
        private List<WikiConflict> conflicts;
    }

    @Data
    public static class WikiConflict {
        private String field;
        private String oldValue;
        private String newValue;
        private String reason;

        public WikiConflict() {
        }

        public WikiConflict(String field, String oldValue, String newValue, String reason) {
            this.field = field;
            this.oldValue = oldValue;
            this.newValue = newValue;
            this.reason = reason;
        }
    }
}
