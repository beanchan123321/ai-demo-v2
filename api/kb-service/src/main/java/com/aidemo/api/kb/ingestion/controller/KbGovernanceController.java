package com.aidemo.api.kb.ingestion.controller;

import com.aidemo.api.kb.base.entity.KbDocument;
import com.aidemo.api.kb.base.mapper.KbDocumentMapper;
import com.aidemo.api.kb.common.tenant.TenantContext;
import com.aidemo.api.kb.ingestion.pipeline.KbIngestionOrchestrator;
import com.aidemo.api.kb.ingestion.store.EsStoreWriter;
import com.aidemo.api.kb.ingestion.store.GraphStoreWriter;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.result.Result;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 知识库治理管理接口：一键重建索引（单篇/整库）与图谱人工纠偏（实体合并、关系删除）。
 */
@RestController
@RequestMapping("/api/kb/admin")
@RequiredArgsConstructor
public class KbGovernanceController {

    private final KbDocumentMapper documentMapper;
    private final KbIngestionOrchestrator orchestrator;
    private final GraphStoreWriter graphStoreWriter;
    private final EsStoreWriter esStoreWriter;

    public record EntityMergeReq(
            @NotBlank(message = "源实体标准名不能为空") String sourceCanonicalName,
            @NotBlank(message = "目标实体标准名不能为空") String targetCanonicalName,
            String classCode
    ) {}

    public record RelationDeleteReq(
            @NotBlank(message = "源实体标准名不能为空") String sourceCanonicalName,
            @NotBlank(message = "关系编码不能为空") String relationCode,
            @NotBlank(message = "目标实体标准名不能为空") String targetCanonicalName
    ) {}

    @PostMapping("/reindex/doc/{docId}")
    public Result<Map<String, Object>> reindexDoc(@PathVariable long docId) {
        long tenantId = TenantContext.tenantId();
        long userId = TenantContext.userId();
        KbDocument doc = documentMapper.selectById(tenantId, docId);
        if (doc == null) {
            throw new BusinessException(404, "文档不存在");
        }
        orchestrator.ingestApprovedDocument(tenantId, docId, userId);
        return Result.success(Map.of("docId", docId, "status", "SYNCED"));
    }

    @PostMapping("/reindex/kb/{kbId}")
    public Result<Map<String, Object>> reindexKb(@PathVariable long kbId) {
        long tenantId = TenantContext.tenantId();
        long userId = TenantContext.userId();
        List<KbDocument> docs = documentMapper.selectByKb(tenantId, kbId);
        int success = 0;
        int failed = 0;
        for (KbDocument doc : docs) {
            try {
                orchestrator.ingestApprovedDocument(tenantId, doc.getId(), userId);
                success++;
            } catch (Exception ex) {
                failed++;
            }
        }
        return Result.success(Map.of("kbId", kbId, "total", docs.size(), "success", success, "failed", failed));
    }

    @PostMapping("/graph/entities/merge")
    public Result<Void> mergeEntities(@Valid @RequestBody EntityMergeReq req) {
        long tenantId = TenantContext.tenantId();
        graphStoreWriter.mergeEntities(tenantId, req.sourceCanonicalName(), req.targetCanonicalName());
        String classCode = req.classCode() != null ? req.classCode() : "";
        esStoreWriter.resolveCanonicalEntityName(
                tenantId, classCode, req.targetCanonicalName(), List.of(req.sourceCanonicalName()));
        return Result.success();
    }

    @PostMapping("/graph/relations/delete")
    public Result<Void> deleteRelation(@Valid @RequestBody RelationDeleteReq req) {
        long tenantId = TenantContext.tenantId();
        graphStoreWriter.deleteRelation(
                tenantId, req.sourceCanonicalName(), req.relationCode(), req.targetCanonicalName());
        return Result.success();
    }
}
