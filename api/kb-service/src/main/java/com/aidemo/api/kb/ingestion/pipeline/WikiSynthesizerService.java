package com.aidemo.api.kb.ingestion.pipeline;

import com.aidemo.api.kb.base.entity.KbApprovalRecord;
import com.aidemo.api.kb.base.entity.KbBase;
import com.aidemo.api.kb.base.entity.KbChunk;
import com.aidemo.api.kb.base.entity.KbWikiPage;
import com.aidemo.api.kb.base.mapper.KbApprovalRecordMapper;
import com.aidemo.api.kb.base.mapper.KbBaseMapper;
import com.aidemo.api.kb.base.mapper.KbChunkMapper;
import com.aidemo.api.kb.base.mapper.KbWikiPageMapper;
import com.aidemo.api.kb.common.approval.ApprovalAction;
import com.aidemo.api.kb.common.approval.ApprovalStatus;
import com.aidemo.api.kb.common.approval.BizType;
import com.aidemo.api.kb.common.event.KbIngestionCompletedEvent;
import com.aidemo.api.kb.ingestion.client.AiGatewayClient;
import com.aidemo.api.kb.ingestion.config.IngestionProperties;
import com.aidemo.api.kb.ingestion.store.WikiEsWriter;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.id.SnowflakeIdGenerator;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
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
                "changeLog": { "type": "string" }
              },
              "required": ["title", "aliases", "summary", "changeLog"],
              "additionalProperties": false
            }
            """;

    private static final String PROMPT_CREATE =
            "你是企业知识库百科编纂专家。请严格依据给定文档核心切片与实体信息，输出 800~1500 字的结构化 Markdown 百科词条"
                    + "（包含概述、核心机制/规则、关联实体与适用边界），不得编造文档未提及的事实。"
                    + "严格按 JSON Schema 返回 title、aliases、summary、changeLog（注明“首次创建词条”）。";

    private static final String PROMPT_MERGE = """
            你是企业知识库百科维护专家。请将“已有词条摘要”与“新文档核心切片”做增量融合：
            1) 保留仍然有效的历史信息；
            2) 若新文档与旧内容存在事实、口径或版本冲突，以新文档为准进行修正；
            3) 保持 800~1500 字结构化 Markdown；
            4) 在 changeLog 中清晰说明本次新增内容及解决的冲突点。""";

    private final KbBaseMapper kbBaseMapper;
    private final KbChunkMapper chunkMapper;
    private final KbWikiPageMapper wikiPageMapper;
    private final KbApprovalRecordMapper approvalRecordMapper;
    private final WikiEsWriter wikiEsWriter;
    private final AiGatewayClient aiGatewayClient;
    private final IngestionProperties properties;
    private final SnowflakeIdGenerator idGenerator;
    private final ObjectMapper objectMapper;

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

        KbBase kbBase = kbBaseMapper.selectById(tenantId, kbId);
        boolean autoPublish = kbBase != null && Boolean.TRUE.equals(kbBase.getAutoPublishWiki());
        String targetStatus = autoPublish ? ApprovalStatus.APPROVED.name() : ApprovalStatus.PENDING.name();

        Optional<Long> existingWikiId = wikiEsWriter.findDuplicateWikiId(
                tenantId, kbId, event.docTitle(), event.entityIds());
        KbWikiPage existing = existingWikiId
                .map(id -> wikiPageMapper.selectById(tenantId, id))
                .orElseGet(() -> StringUtils.hasText(event.docTitle())
                        ? wikiPageMapper.selectByTitle(tenantId, kbId, event.docTitle().trim())
                        : null);

        KbWikiPage saved;
        if (existing == null) {
            saved = createNewWiki(tenantId, kbId, docId, operatorId, event, chunkText, targetStatus);
        } else {
            saved = updateWithOptimisticRetry(
                    existing.getId(), tenantId, docId, operatorId, event, chunkText, targetStatus);
        }

        if (autoPublish) {
            wikiEsWriter.indexWikiPage(saved);
        } else {
            writePendingApprovalRecord(tenantId, saved.getId(), operatorId);
        }
        return saved;
    }

    private KbWikiPage createNewWiki(long tenantId,
                                     long kbId,
                                     long docId,
                                     long operatorId,
                                     KbIngestionCompletedEvent event,
                                     String chunkText,
                                     String targetStatus) {
        String userPrompt = "文档标题：" + event.docTitle()
                + "\n核心实体：" + (event.entityIds() != null ? event.entityIds() : List.of())
                + "\n核心切片：\n" + chunkText;
        WikiSynthesizeOutput output = invokeSynthesizer(tenantId, PROMPT_CREATE, userPrompt);

        KbWikiPage page = new KbWikiPage();
        page.setId(idGenerator.nextId());
        page.setTenantId(tenantId);
        page.setKbId(kbId);
        page.setTitle(StringUtils.hasText(output.getTitle()) ? output.getTitle().trim() : event.docTitle());
        page.setAliases(toJson(output.getAliases() != null ? output.getAliases() : List.of()));
        page.setSummary(output.getSummary());
        page.setSourceDocIds(toJson(List.of(docId)));
        page.setEntityIds(toJson(event.entityIds() != null ? event.entityIds() : List.of()));
        page.setApprovalStatus(targetStatus);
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
                                                 String targetStatus) {
        for (int attempt = 1; attempt <= MAX_OPTIMISTIC_RETRIES; attempt++) {
            KbWikiPage latest = wikiPageMapper.selectById(tenantId, wikiId);
            if (latest == null) {
                throw new BusinessException(404, "待合并 Wiki 词条不存在: " + wikiId);
            }
            String userPrompt = "已有词条标题：" + latest.getTitle()
                    + "\n已有词条摘要：\n" + latest.getSummary()
                    + "\n\n新文档标题：" + event.docTitle()
                    + "\n新文档核心实体：" + (event.entityIds() != null ? event.entityIds() : List.of())
                    + "\n新文档核心切片：\n" + chunkText;
            WikiSynthesizeOutput output = invokeSynthesizer(tenantId, PROMPT_MERGE, userPrompt);

            latest.setTitle(StringUtils.hasText(output.getTitle()) ? output.getTitle().trim() : latest.getTitle());
            latest.setAliases(mergeStringLists(latest.getAliases(), output.getAliases()));
            latest.setSummary(output.getSummary());
            latest.setSourceDocIds(appendDocId(latest.getSourceDocIds(), docId));
            latest.setEntityIds(mergeStringLists(latest.getEntityIds(), event.entityIds()));
            latest.setApprovalStatus(targetStatus);
            latest.setLastChangeLog(output.getChangeLog());
            latest.setNeedReview(false);
            latest.setUpdatedBy(operatorId);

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
        return objectMapper.readValue(stripJsonFence(res.getContent()), WikiSynthesizeOutput.class);
    }

    private String stripJsonFence(String raw) {
        String s = raw.trim();
        if (s.startsWith("```")) {
            int firstNl = s.indexOf('\n');
            if (firstNl > 0) {
                s = s.substring(firstNl + 1);
            }
            if (s.endsWith("```")) {
                s = s.substring(0, s.length() - 3);
            }
        }
        return s.trim();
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

    @Data
    public static class WikiSynthesizeOutput {
        private String title;
        private List<String> aliases;
        private String summary;
        private String changeLog;
    }
}
