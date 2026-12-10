package com.aidemo.api.kb.ingestion.controller;

import com.aidemo.api.kb.base.entity.KbAsyncTask;
import com.aidemo.api.kb.base.entity.KbDocument;
import com.aidemo.api.kb.base.mapper.KbDocumentMapper;
import com.aidemo.api.kb.common.tenant.TenantContext;
import com.aidemo.api.kb.ingestion.pipeline.EmbeddingBlueGreenService;
import com.aidemo.api.kb.ingestion.pipeline.KbDualLaneDispatcher;
import com.aidemo.api.kb.ingestion.pipeline.KbGovernanceClosureService;
import com.aidemo.api.kb.ingestion.pipeline.KbIngestionOrchestrator;
import com.aidemo.api.kb.ingestion.store.EsStoreWriter;
import com.aidemo.api.kb.ingestion.store.GraphStoreWriter;
import com.aidemo.common.annotation.OperationLog;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.result.Result;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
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
    private EmbeddingBlueGreenService blueGreenService;
    private KbDualLaneDispatcher dualLaneDispatcher;

    private KbGovernanceClosureService closureService;

    @Autowired(required = false)
    public void setBlueGreenService(EmbeddingBlueGreenService blueGreenService) {
        this.blueGreenService = blueGreenService;
    }

    @Autowired(required = false)
    public void setDualLaneDispatcher(KbDualLaneDispatcher dualLaneDispatcher) {
        this.dualLaneDispatcher = dualLaneDispatcher;
    }

    @Autowired(required = false)
    public void setClosureService(KbGovernanceClosureService closureService) {
        this.closureService = closureService;
    }

    public record DeadTaskReplayReq(Long taskId, List<Long> taskIds) {}

    public record MetadataBackfillReq(Long tenantId, Long kbId, Boolean dryRun, Integer batchSize) {}

    public record FastLaneReindexReq(
            Long tenantId,
            Long kbId,
            Boolean dryRun,
            Boolean includeWikiEsReindex,
            String targetChunkIndex,
            String targetWikiIndex,
            Integer batchSize,
            Boolean useAsyncQueue
    ) {}

    public record EsAliasSwitchReq(
            @NotBlank(message = "aliasName 不能为空") String aliasName,
            @NotBlank(message = "newPhysicalIndex 不能为空") String newPhysicalIndex,
            Boolean wikiIndex
    ) {}

    public record BlueGreenReq(
            Long kbId,
            @NotBlank(message = "targetModelVersion 不能为空") String targetModelVersion,
            @NotBlank(message = "targetCollection 不能为空") String targetCollection
    ) {}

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

    @OperationLog(module = "知识库治理", operation = "Embedding蓝绿重建", description = "创建目标版本Milvus集合并全量重刷向量")
    @PostMapping("/embedding/blue-green/rebuild")
    public Result<EmbeddingBlueGreenService.BlueGreenStatus> rebuildBlueGreen(@Valid @RequestBody BlueGreenReq req) {
        if (blueGreenService == null) {
            throw new BusinessException(503, "蓝绿升级服务未就绪");
        }
        return Result.success(blueGreenService.rebuildTargetCollection(
                TenantContext.tenantId(), req.kbId(), req.targetModelVersion(), req.targetCollection()));
    }

    @OperationLog(module = "知识库治理", operation = "Embedding蓝绿切流", description = "校验新集合后切换在线向量集合")
    @PostMapping("/embedding/blue-green/switch")
    public Result<EmbeddingBlueGreenService.BlueGreenStatus> switchBlueGreen(@Valid @RequestBody BlueGreenReq req) {
        if (blueGreenService == null) {
            throw new BusinessException(503, "蓝绿升级服务未就绪");
        }
        return Result.success(blueGreenService.verifyAndSwitch(req.targetModelVersion(), req.targetCollection()));
    }

    @OperationLog(module = "知识库治理", operation = "查询Embedding蓝绿状态", description = "查询当前在线集合与蓝绿重建状态")
    @GetMapping("/embedding/blue-green/status")
    public Result<EmbeddingBlueGreenService.BlueGreenStatus> blueGreenStatus() {
        if (blueGreenService == null) {
            throw new BusinessException(503, "蓝绿升级服务未就绪");
        }
        return Result.success(blueGreenService.currentStatus());
    }

    @OperationLog(module = "知识库治理", operation = "分页查询死信任务", description = "分页查询当前租户 DEAD 状态的异步入库任务")
    @GetMapping("/tasks/dead")
    public Result<Map<String, Object>> listDeadTasks(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int size) {
        if (dualLaneDispatcher == null) {
            throw new BusinessException(503, "双通道调度器未就绪");
        }
        long tenantId = TenantContext.tenantId();
        List<KbAsyncTask> items = dualLaneDispatcher.listDeadTasks(tenantId, page, size);
        long total = dualLaneDispatcher.countDeadTasks(tenantId);
        return Result.success(Map.of(
                "items", items != null ? items : List.of(),
                "total", total,
                "page", Math.max(1, page),
                "size", Math.max(1, Math.min(size, 100))));
    }

    @OperationLog(module = "知识库治理", operation = "人工重放死信任务", description = "将 DEAD 任务重置为 PENDING 并重新投递 MQ 执行")
    @PostMapping("/tasks/dead/replay")
    public Result<Map<String, Object>> replayDeadTasks(@RequestBody DeadTaskReplayReq req) {
        if (dualLaneDispatcher == null) {
            throw new BusinessException(503, "双通道调度器未就绪");
        }
        long tenantId = TenantContext.tenantId();
        long operatorId = TenantContext.userId();
        int replayed = 0;
        if (req != null && req.taskId() != null) {
            if (dualLaneDispatcher.replayDeadTask(tenantId, req.taskId(), operatorId)) {
                replayed++;
            }
        } else if (req != null && req.taskIds() != null && !req.taskIds().isEmpty()) {
            replayed = dualLaneDispatcher.replayDeadTasksBatch(tenantId, req.taskIds(), operatorId);
        } else {
            throw new BusinessException(400, "taskId 或 taskIds 不能为空");
        }
        return Result.success(Map.of("replayed", replayed));
    }

    @OperationLog(module = "知识库治理", operation = "存量元数据回填", description = "游标分页回填文档 topic_key/scope_key 与 ACL 权限标量")
    @PostMapping("/backfill/metadata")
    public Result<KbGovernanceClosureService.BackfillResult> backfillMetadata(
            @RequestBody(required = false) MetadataBackfillReq req) {
        if (closureService == null) {
            throw new BusinessException(503, "治理闭环服务未就绪");
        }
        Long tenantId = req != null && req.tenantId() != null ? req.tenantId() : TenantContext.tenantId();
        Long kbId = req != null ? req.kbId() : null;
        boolean dryRun = req != null && Boolean.TRUE.equals(req.dryRun());
        Integer batchSize = req != null ? req.batchSize() : null;
        return Result.success(closureService.backfillMetadata(tenantId, kbId, dryRun, batchSize));
    }

    @OperationLog(module = "知识库治理", operation = "快通道安全重刷", description = "仅执行快通道与 ES 索引重刷，跳过慢通道 LLM 合成")
    @PostMapping("/reindex/fast-lane")
    public Result<KbGovernanceClosureService.FastLaneReindexResult> reindexFastLane(
            @RequestBody(required = false) FastLaneReindexReq req) {
        if (closureService == null) {
            throw new BusinessException(503, "治理闭环服务未就绪");
        }
        Long tenantId = req != null && req.tenantId() != null ? req.tenantId() : TenantContext.tenantId();
        Long kbId = req != null ? req.kbId() : null;
        boolean dryRun = req != null && Boolean.TRUE.equals(req.dryRun());
        boolean includeWikiEsReindex = req == null || req.includeWikiEsReindex() == null || req.includeWikiEsReindex();
        String targetChunkIndex = req != null ? req.targetChunkIndex() : null;
        String targetWikiIndex = req != null ? req.targetWikiIndex() : null;
        Integer batchSize = req != null ? req.batchSize() : null;
        boolean useAsyncQueue = req != null && Boolean.TRUE.equals(req.useAsyncQueue());
        return Result.success(closureService.reindexFastLane(
                tenantId, kbId, dryRun, includeWikiEsReindex,
                targetChunkIndex, targetWikiIndex, batchSize, useAsyncQueue, TenantContext.userId()));
    }

    @OperationLog(module = "知识库治理", operation = "ES别名蓝绿切流", description = "原子切换 ES 索引别名到目标物理索引")
    @PostMapping("/es/blue-green/switch")
    public Result<Map<String, Object>> switchEsAlias(@Valid @RequestBody EsAliasSwitchReq req) {
        if (closureService == null) {
            throw new BusinessException(503, "治理闭环服务未就绪");
        }
        boolean wiki = Boolean.TRUE.equals(req.wikiIndex());
        closureService.switchEsAlias(req.aliasName(), req.newPhysicalIndex(), wiki);
        return Result.success(Map.of(
                "aliasName", req.aliasName(),
                "newPhysicalIndex", req.newPhysicalIndex(),
                "wikiIndex", wiki));
    }
}
