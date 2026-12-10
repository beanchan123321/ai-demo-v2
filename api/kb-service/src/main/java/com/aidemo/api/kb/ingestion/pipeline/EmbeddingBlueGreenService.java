package com.aidemo.api.kb.ingestion.pipeline;

import com.aidemo.api.kb.base.entity.KbBase;
import com.aidemo.api.kb.base.entity.KbChunk;
import com.aidemo.api.kb.base.entity.KbDocument;
import com.aidemo.api.kb.base.mapper.KbBaseMapper;
import com.aidemo.api.kb.base.mapper.KbChunkMapper;
import com.aidemo.api.kb.base.mapper.KbDocumentMapper;
import com.aidemo.api.kb.ingestion.client.AiGatewayClient;
import com.aidemo.api.kb.ingestion.config.IngestionProperties;
import com.aidemo.api.kb.ingestion.store.VectorStoreWriter;
import com.aidemo.common.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Embedding 模型蓝绿平滑升级服务（#15 防止向量漂移与混写）：
 * 1. 基于 embedding_model_version 新建目标集合并全量重刷向量；
 * 2. 校验目标集合向量数量达标后才执行原子切流，禁止不同模型向量混写同一集合。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class EmbeddingBlueGreenService {

    public static final String REDIS_KEY_ACTIVE_COLLECTION = "kb:embedding:active:collection";
    public static final String REDIS_KEY_ACTIVE_MODEL_VERSION = "kb:embedding:active:model_version";
    private static final String BIZ_SCENE_EMBED = "kb-chunk-embed";

    private final KbDocumentMapper documentMapper;
    private final KbBaseMapper baseMapper;
    private final KbChunkMapper chunkMapper;
    private final AiGatewayClient aiGatewayClient;
    private final VectorStoreWriter vectorStoreWriter;
    private final IngestionProperties properties;

    @Autowired(required = false)
    private StringRedisTemplate stringRedisTemplate;

    private final AtomicReference<BlueGreenStatus> lastStatus = new AtomicReference<>();

    public record ActiveEmbeddingConfig(String collection, String modelVersion) {}

    public void setStringRedisTemplate(StringRedisTemplate stringRedisTemplate) {
        this.stringRedisTemplate = stringRedisTemplate;
    }

    public record BlueGreenStatus(
            String activeModelVersion,
            String activeCollection,
            String targetModelVersion,
            String targetCollection,
            long expectedChunks,
            long migratedChunks,
            boolean verified,
            String state
    ) {}

    public BlueGreenStatus currentStatus() {
        BlueGreenStatus s = lastStatus.get();
        if (s != null) {
            return s;
        }
        return new BlueGreenStatus(
                properties.getMilvus().getActiveModelVersion(),
                properties.getMilvus().getCollection(),
                "", "", 0L, 0L, false, "IDLE");
    }

    public BlueGreenStatus rebuildTargetCollection(long tenantId, Long kbId,
                                                   String targetModelVersion, String targetCollection) {
        if (!StringUtils.hasText(targetModelVersion) || !StringUtils.hasText(targetCollection)) {
            throw new BusinessException(400, "targetModelVersion 与 targetCollection 不能为空");
        }
        if (targetCollection.trim().equals(properties.getMilvus().getCollection())) {
            throw new BusinessException(400, "蓝绿重建目标集合不能与当前在线集合相同，禁止混写");
        }
        List<Long> docIds = kbId != null
                ? documentMapper.selectByKb(tenantId, kbId).stream().map(KbDocument::getId).toList()
                : documentMapper.selectAllActiveDocIdsByTenant(tenantId);

        long expected = 0L;
        long migrated = 0L;
        for (Long docId : docIds) {
            KbDocument doc = documentMapper.selectById(tenantId, docId);
            if (doc == null || !"APPROVED".equals(doc.getApprovalStatus())) {
                continue;
            }
            List<KbChunk> chunks = chunkMapper.selectByDoc(tenantId, docId);
            if (chunks == null || chunks.isEmpty()) {
                continue;
            }
            expected += chunks.size();
            List<String> contents = chunks.stream()
                    .map(c -> (StringUtils.hasText(doc.getTitle()) ? doc.getTitle().trim() + "\n" : "") + c.getContent())
                    .toList();
            AiGatewayClient.EmbeddingResult embRes = aiGatewayClient.embed(tenantId, BIZ_SCENE_EMBED, contents);
            if (embRes == null || embRes.getVectors() == null || embRes.getVectors().size() != chunks.size()) {
                throw new IllegalStateException("蓝绿重建向量化返回数量不一致: docId=" + docId);
            }
            KbBase base = baseMapper.selectById(tenantId, doc.getKbId());
            String aclRoles = base != null && base.getAclRoles() != null ? base.getAclRoles() : "";
            long categoryId = doc.getCategoryId() != null ? doc.getCategoryId() : 0L;

            List<VectorStoreWriter.VectorChunkRecord> records = new ArrayList<>(chunks.size());
            for (int i = 0; i < chunks.size(); i++) {
                KbChunk chunk = chunks.get(i);
                records.add(new VectorStoreWriter.VectorChunkRecord(
                        chunk.getId(), doc.getId(), doc.getKbId(), categoryId, tenantId, aclRoles,
                        chunk.getWindowContent(),
                        chunk.getWindowStart() != null ? chunk.getWindowStart() : 0,
                        chunk.getWindowEnd() != null ? chunk.getWindowEnd() : 0,
                        embRes.getVectors().get(i),
                        doc.getTitle() != null ? doc.getTitle() : "",
                        doc.getTags() != null ? doc.getTags() : "",
                        doc.getBizEntity() != null ? doc.getBizEntity() : "",
                        doc.getDocVersion() != null ? doc.getDocVersion() : 1,
                        doc.getEffectiveDate() != null ? doc.getEffectiveDate().toString() : "",
                        StringUtils.hasText(doc.getDocStatus()) ? doc.getDocStatus() : "ACTIVE",
                        doc.getOrgScope() != null ? doc.getOrgScope() : "",
                        aclRoles,
                        doc.getAuthorityScore() != null ? doc.getAuthorityScore() : 1.0,
                        targetModelVersion.trim()));
            }
            vectorStoreWriter.upsertChunksToCollection(targetCollection.trim(), records);
            migrated += records.size();
        }

        long actualCount = vectorStoreWriter.countCollectionEntities(targetCollection.trim());
        boolean verified = expected == 0 ? migrated == 0 : actualCount >= migrated;
        BlueGreenStatus status = new BlueGreenStatus(
                properties.getMilvus().getActiveModelVersion(),
                properties.getMilvus().getCollection(),
                targetModelVersion.trim(),
                targetCollection.trim(),
                expected,
                migrated,
                verified,
                verified ? "READY_TO_SWITCH" : "REBUILD_VERIFY_FAILED");
        lastStatus.set(status);
        log.info("Embedding 蓝绿重建完成: targetVersion={}, targetCollection={}, migrated={}/{}, verified={}",
                targetModelVersion, targetCollection, migrated, expected, verified);
        return status;
    }

    public synchronized BlueGreenStatus verifyAndSwitch(String targetModelVersion, String targetCollection) {
        if (!StringUtils.hasText(targetModelVersion) || !StringUtils.hasText(targetCollection)) {
            throw new BusinessException(400, "targetModelVersion 与 targetCollection 不能为空");
        }
        BlueGreenStatus prev = lastStatus.get();
        if (prev == null || !targetCollection.trim().equals(prev.targetCollection())
                || !targetModelVersion.trim().equals(prev.targetModelVersion()) || !prev.verified()) {
            throw new BusinessException(409, "目标蓝绿集合尚未完成重建校验，禁止切流");
        }
        properties.getMilvus().setCollection(targetCollection.trim());
        properties.getMilvus().setActiveModelVersion(targetModelVersion.trim());
        if (stringRedisTemplate != null) {
            try {
                stringRedisTemplate.opsForValue().set(REDIS_KEY_ACTIVE_COLLECTION, targetCollection.trim());
                stringRedisTemplate.opsForValue().set(REDIS_KEY_ACTIVE_MODEL_VERSION, targetModelVersion.trim());
            } catch (Exception ex) {
                log.warn("写入 Redis 蓝绿激活配置失败，已保留本地配置降级: err={}", ex.getMessage());
            }
        }
        BlueGreenStatus switched = new BlueGreenStatus(
                targetModelVersion.trim(),
                targetCollection.trim(),
                targetModelVersion.trim(),
                targetCollection.trim(),
                prev.expectedChunks(),
                prev.migratedChunks(),
                true,
                "SWITCHED");
        lastStatus.set(switched);
        log.info("Embedding 蓝绿切流完成: activeVersion={}, activeCollection={}",
                targetModelVersion, targetCollection);
        return switched;
    }

    /** 多 Pod 协同读取当前激活的向量集合与模型版本（优先 Redis，异常或未配置时降级本地配置）。 */
    public ActiveEmbeddingConfig resolveActiveConfig() {
        String collection = properties.getMilvus().getCollection();
        String modelVersion = properties.getMilvus().getActiveModelVersion();
        if (stringRedisTemplate != null) {
            try {
                String remoteCollection = stringRedisTemplate.opsForValue().get(REDIS_KEY_ACTIVE_COLLECTION);
                String remoteVersion = stringRedisTemplate.opsForValue().get(REDIS_KEY_ACTIVE_MODEL_VERSION);
                if (StringUtils.hasText(remoteCollection)) {
                    collection = remoteCollection.trim();
                }
                if (StringUtils.hasText(remoteVersion)) {
                    modelVersion = remoteVersion.trim();
                }
            } catch (Exception ex) {
                log.debug("读取 Redis 蓝绿激活配置失败，降级本地配置: err={}", ex.getMessage());
            }
        }
        return new ActiveEmbeddingConfig(collection, modelVersion);
    }
}
