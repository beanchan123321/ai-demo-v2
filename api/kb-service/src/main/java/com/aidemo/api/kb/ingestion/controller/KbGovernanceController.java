package com.aidemo.api.kb.ingestion.controller;

import com.aidemo.api.kb.base.entity.KbDocument;
import com.aidemo.api.kb.base.mapper.KbDocumentMapper;
import com.aidemo.api.kb.common.tenant.TenantContext;
import com.aidemo.api.kb.ingestion.pipeline.KbIngestionOrchestrator;
import com.aidemo.api.kb.ingestion.store.EsStoreWriter;
import com.aidemo.api.kb.ingestion.store.GraphStoreWriter;
import com.aidemo.common.annotation.OperationLog;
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
@OperationLog(module = "知识库治理", operation = "索引与图谱治理")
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

    @OperationLog(module = "知识库治理", operation = "单文档重索引", description = "重新切块并同步向量/全文/图谱索引")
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

    @OperationLog(module = "知识库治理", operation = "全库重索引", description = "对知识库内所有已通过文档执行全量重索引")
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

    @OperationLog(module = "知识库治理", operation = "合并图谱实体", description = "合并知识图谱中的重复实体节点")
    @PostMapping("/graph/entities/merge")
    public Result<Void> mergeEntities(@Valid @RequestBody EntityMergeReq req) {
        long tenantId = TenantContext.tenantId();
        graphStoreWriter.mergeEntities(tenantId, req.sourceCanonicalName(), req.targetCanonicalName());
        String classCode = req.classCode() != null ? req.classCode() : "";
        esStoreWriter.resolveCanonicalEntityName(
                tenantId, classCode, req.targetCanonicalName(), List.of(req.sourceCanonicalName()));
        return Result.success();
    }

    @OperationLog(module = "知识库治理", operation = "删除图谱关系", description = "删除知识图谱中指定的错误关系边")
    @PostMapping("/graph/relations/delete")
    public Result<Void> deleteRelation(@Valid @RequestBody RelationDeleteReq req) {
        long tenantId = TenantContext.tenantId();
        graphStoreWriter.deleteRelation(
                tenantId, req.sourceCanonicalName(), req.relationCode(), req.targetCanonicalName());
        return Result.success();
    }
}
