package com.aidemo.api.warehouse.semantic.metadata.controller;

import com.aidemo.api.warehouse.semantic.metadata.dto.SemanticMetadataDtos.ApprovalReq;
import com.aidemo.api.warehouse.semantic.metadata.dto.SemanticMetadataDtos.DimensionQueryReq;
import com.aidemo.api.warehouse.semantic.metadata.dto.SemanticMetadataDtos.GoldenQaQueryReq;
import com.aidemo.api.warehouse.semantic.metadata.dto.SemanticMetadataDtos.IdReq;
import com.aidemo.api.warehouse.semantic.metadata.dto.SemanticMetadataDtos.InitFromDatasetReq;
import com.aidemo.api.warehouse.semantic.metadata.dto.SemanticMetadataDtos.InitFromDatasetResp;
import com.aidemo.api.warehouse.semantic.metadata.dto.SemanticMetadataDtos.MetricQueryReq;
import com.aidemo.api.warehouse.semantic.metadata.dto.SemanticMetadataDtos.ModelQueryReq;
import com.aidemo.api.warehouse.semantic.metadata.dto.SemanticMetadataDtos.RelationQueryReq;
import com.aidemo.api.warehouse.semantic.metadata.dto.SemanticMetadataDtos.RelationStatusReq;
import com.aidemo.api.warehouse.semantic.metadata.entity.SemDimension;
import com.aidemo.api.warehouse.semantic.metadata.entity.SemGoldenQa;
import com.aidemo.api.warehouse.semantic.metadata.entity.SemMetric;
import com.aidemo.api.warehouse.semantic.metadata.entity.SemModel;
import com.aidemo.api.warehouse.semantic.metadata.entity.SemRelation;
import com.aidemo.api.warehouse.semantic.metadata.service.SemanticAccessGuard;
import com.aidemo.api.warehouse.semantic.metadata.service.SemanticMetadataService;
import com.aidemo.api.warehouse.semantic.sync.OntologyRelationSyncService;
import com.aidemo.common.annotation.OperationLog;
import com.aidemo.common.result.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 语义层元数据管理接口（全 POST + JSON Body，遵循防 GET 传参红线）。
 */
@Slf4j
@Tag(name = "语义层元数据管理", description = "语义模型、维度、指标、关联拓扑与标准问答对管理")
@RestController
@RequestMapping("/api/warehouse/semantic")
@RequiredArgsConstructor
@OperationLog(module = "语义层", operation = "元数据管理", description = "语义层元数据管理")
public class SemanticMetaController {

    private final SemanticMetadataService metadataService;
    private final OntologyRelationSyncService ontologyRelationSyncService;
    private final SemanticAccessGuard semanticAccessGuard;

    // -------------------------------------------------------------------------
    // Model
    // -------------------------------------------------------------------------

    @Operation(summary = "查询语义模型列表")
    @PostMapping("/models/list")
    @OperationLog(module = "语义层", operation = "查询模型", description = "查询语义模型列表")
    public Result<List<SemModel>> listModels(@RequestBody(required = false) ModelQueryReq req) {
        return Result.success(metadataService.listModels(req));
    }

    @Operation(summary = "查询语义模型详情")
    @PostMapping("/models/detail")
    @OperationLog(module = "语义层", operation = "查询模型详情", description = "按ID查询语义模型详情")
    public Result<SemModel> getModel(@Valid @RequestBody IdReq req) {
        return Result.success(metadataService.getModel(req.id()));
    }

    @Operation(summary = "基于数据集一键初始化语义模型与默认维度")
    @PostMapping("/models/init-from-dataset")
    @OperationLog(module = "语义层", operation = "初始化模型", description = "从Dataset一键初始化语义模型草稿")
    public Result<InitFromDatasetResp> initFromDataset(
            @Valid @RequestBody InitFromDatasetReq req,
            HttpServletRequest httpRequest,
            @RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
            @RequestHeader(value = "X-Username", required = false) String username) {
        semanticAccessGuard.assureManageAccess(httpRequest);
        String op = SemanticAccessGuard.resolveAuthenticatedOperatorName(httpRequest, operatorName, username);
        InitFromDatasetReq effective = new InitFromDatasetReq(
                req.datasetId(), req.modelCode(), req.modelName(), req.ontologyObjectCode(), op);
        return Result.success(metadataService.initFromDataset(effective));
    }

    @Operation(summary = "新增语义模型")
    @PostMapping("/models/create")
    @OperationLog(module = "语义层", operation = "新增模型", description = "创建语义模型草稿")
    public Result<SemModel> createModel(
            @RequestBody SemModel model,
            HttpServletRequest httpRequest,
            @RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
            @RequestHeader(value = "X-Username", required = false) String username) {
        semanticAccessGuard.assureManageAccess(httpRequest);
        String op = SemanticAccessGuard.resolveAuthenticatedOperatorName(httpRequest, operatorName, username);
        return Result.success(metadataService.createModel(model, op));
    }

    @Operation(summary = "更新语义模型")
    @PostMapping("/models/update")
    @OperationLog(module = "语义层", operation = "更新模型", description = "更新语义模型定义")
    public Result<SemModel> updateModel(
            @RequestBody SemModel model,
            HttpServletRequest httpRequest,
            @RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
            @RequestHeader(value = "X-Username", required = false) String username) {
        semanticAccessGuard.assureManageAccess(httpRequest);
        String op = SemanticAccessGuard.resolveAuthenticatedOperatorName(httpRequest, operatorName, username);
        return Result.success(metadataService.updateModel(model, op));
    }

    @Operation(summary = "语义模型审批流转")
    @PostMapping("/models/approve")
    @OperationLog(module = "语义层", operation = "审批模型", description = "流转语义模型审批状态")
    public Result<SemModel> approveModel(
            @Valid @RequestBody ApprovalReq req,
            HttpServletRequest httpRequest,
            @RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
            @RequestHeader(value = "X-Username", required = false) String username) {
        semanticAccessGuard.assureManageAccess(httpRequest);
        String op = SemanticAccessGuard.resolveAuthenticatedOperatorName(httpRequest, operatorName, username);
        return Result.success(metadataService.transitionModelApproval(
                new ApprovalReq(req.id(), req.targetStatus(), op)));
    }

    @Operation(summary = "删除语义模型")
    @PostMapping("/models/delete")
    @OperationLog(module = "语义层", operation = "删除模型", description = "逻辑删除语义模型")
    public Result<Void> deleteModel(
            @Valid @RequestBody IdReq req,
            HttpServletRequest httpRequest,
            @RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
            @RequestHeader(value = "X-Username", required = false) String username) {
        semanticAccessGuard.assureManageAccess(httpRequest);
        String op = SemanticAccessGuard.resolveAuthenticatedOperatorName(httpRequest, operatorName, username);
        metadataService.deleteModel(req.id(), op);
        return Result.success(null);
    }

    // -------------------------------------------------------------------------
    // Dimension
    // -------------------------------------------------------------------------

    @Operation(summary = "查询语义维度列表")
    @PostMapping("/dimensions/list")
    @OperationLog(module = "语义层", operation = "查询维度", description = "查询语义维度列表")
    public Result<List<SemDimension>> listDimensions(@RequestBody(required = false) DimensionQueryReq req) {
        return Result.success(metadataService.listDimensions(req));
    }

    @Operation(summary = "新增语义维度")
    @PostMapping("/dimensions/create")
    @OperationLog(module = "语义层", operation = "新增维度", description = "创建语义维度")
    public Result<SemDimension> createDimension(
            @RequestBody SemDimension dimension,
            HttpServletRequest httpRequest,
            @RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
            @RequestHeader(value = "X-Username", required = false) String username) {
        semanticAccessGuard.assureManageAccess(httpRequest);
        String op = SemanticAccessGuard.resolveAuthenticatedOperatorName(httpRequest, operatorName, username);
        return Result.success(metadataService.createDimension(dimension, op));
    }

    @Operation(summary = "更新语义维度")
    @PostMapping("/dimensions/update")
    @OperationLog(module = "语义层", operation = "更新维度", description = "更新语义维度")
    public Result<SemDimension> updateDimension(
            @RequestBody SemDimension dimension,
            HttpServletRequest httpRequest,
            @RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
            @RequestHeader(value = "X-Username", required = false) String username) {
        semanticAccessGuard.assureManageAccess(httpRequest);
        String op = SemanticAccessGuard.resolveAuthenticatedOperatorName(httpRequest, operatorName, username);
        return Result.success(metadataService.updateDimension(dimension, op));
    }

    @Operation(summary = "删除语义维度")
    @PostMapping("/dimensions/delete")
    @OperationLog(module = "语义层", operation = "删除维度", description = "逻辑删除语义维度")
    public Result<Void> deleteDimension(
            @Valid @RequestBody IdReq req,
            HttpServletRequest httpRequest,
            @RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
            @RequestHeader(value = "X-Username", required = false) String username) {
        semanticAccessGuard.assureManageAccess(httpRequest);
        String op = SemanticAccessGuard.resolveAuthenticatedOperatorName(httpRequest, operatorName, username);
        metadataService.deleteDimension(req.id(), op);
        return Result.success(null);
    }

    // -------------------------------------------------------------------------
    // Metric
    // -------------------------------------------------------------------------

    @Operation(summary = "查询语义指标列表")
    @PostMapping("/metrics/list")
    @OperationLog(module = "语义层", operation = "查询指标", description = "查询语义指标列表")
    public Result<List<SemMetric>> listMetrics(@RequestBody(required = false) MetricQueryReq req) {
        return Result.success(metadataService.listMetrics(req));
    }

    @Operation(summary = "查询语义指标详情")
    @PostMapping("/metrics/detail")
    @OperationLog(module = "语义层", operation = "查询指标详情", description = "按ID查询语义指标详情")
    public Result<SemMetric> getMetric(@Valid @RequestBody IdReq req) {
        return Result.success(metadataService.getMetric(req.id()));
    }

    @Operation(summary = "新增语义指标")
    @PostMapping("/metrics/create")
    @OperationLog(module = "语义层", operation = "新增指标", description = "创建语义指标草稿")
    public Result<SemMetric> createMetric(
            @RequestBody SemMetric metric,
            HttpServletRequest httpRequest,
            @RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
            @RequestHeader(value = "X-Username", required = false) String username) {
        semanticAccessGuard.assureManageAccess(httpRequest);
        String op = SemanticAccessGuard.resolveAuthenticatedOperatorName(httpRequest, operatorName, username);
        return Result.success(metadataService.createMetric(metric, op));
    }

    @Operation(summary = "更新语义指标")
    @PostMapping("/metrics/update")
    @OperationLog(module = "语义层", operation = "更新指标", description = "更新语义指标定义")
    public Result<SemMetric> updateMetric(
            @RequestBody SemMetric metric,
            HttpServletRequest httpRequest,
            @RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
            @RequestHeader(value = "X-Username", required = false) String username) {
        semanticAccessGuard.assureManageAccess(httpRequest);
        String op = SemanticAccessGuard.resolveAuthenticatedOperatorName(httpRequest, operatorName, username);
        return Result.success(metadataService.updateMetric(metric, op));
    }

    @Operation(summary = "语义指标审批流转")
    @PostMapping("/metrics/approve")
    @OperationLog(module = "语义层", operation = "审批指标", description = "流转语义指标审批状态")
    public Result<SemMetric> approveMetric(
            @Valid @RequestBody ApprovalReq req,
            HttpServletRequest httpRequest,
            @RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
            @RequestHeader(value = "X-Username", required = false) String username) {
        semanticAccessGuard.assureManageAccess(httpRequest);
        String op = SemanticAccessGuard.resolveAuthenticatedOperatorName(httpRequest, operatorName, username);
        return Result.success(metadataService.transitionMetricApproval(
                new ApprovalReq(req.id(), req.targetStatus(), op)));
    }

    @Operation(summary = "删除语义指标")
    @PostMapping("/metrics/delete")
    @OperationLog(module = "语义层", operation = "删除指标", description = "逻辑删除语义指标")
    public Result<Void> deleteMetric(
            @Valid @RequestBody IdReq req,
            HttpServletRequest httpRequest,
            @RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
            @RequestHeader(value = "X-Username", required = false) String username) {
        semanticAccessGuard.assureManageAccess(httpRequest);
        String op = SemanticAccessGuard.resolveAuthenticatedOperatorName(httpRequest, operatorName, username);
        metadataService.deleteMetric(req.id(), op);
        return Result.success(null);
    }

    // -------------------------------------------------------------------------
    // Relation
    // -------------------------------------------------------------------------

    @Operation(summary = "查询语义模型关联关系列表")
    @PostMapping("/relations/list")
    @OperationLog(module = "语义层", operation = "查询关联关系", description = "查询语义模型关联拓扑")
    public Result<List<SemRelation>> listRelations(@RequestBody(required = false) RelationQueryReq req) {
        return Result.success(metadataService.listRelations(req));
    }

    @Operation(summary = "新增语义模型关联关系")
    @PostMapping("/relations/create")
    @OperationLog(module = "语义层", operation = "新增关联关系", description = "创建语义模型关联关系")
    public Result<SemRelation> createRelation(
            @RequestBody SemRelation relation,
            HttpServletRequest httpRequest,
            @RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
            @RequestHeader(value = "X-Username", required = false) String username) {
        semanticAccessGuard.assureManageAccess(httpRequest);
        String op = SemanticAccessGuard.resolveAuthenticatedOperatorName(httpRequest, operatorName, username);
        return Result.success(metadataService.createRelation(relation, op));
    }

    @Operation(summary = "更新语义模型关联关系")
    @PostMapping("/relations/update")
    @OperationLog(module = "语义层", operation = "更新关联关系", description = "更新语义模型关联关系")
    public Result<SemRelation> updateRelation(
            @RequestBody SemRelation relation,
            HttpServletRequest httpRequest,
            @RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
            @RequestHeader(value = "X-Username", required = false) String username) {
        semanticAccessGuard.assureManageAccess(httpRequest);
        String op = SemanticAccessGuard.resolveAuthenticatedOperatorName(httpRequest, operatorName, username);
        return Result.success(metadataService.updateRelation(relation, op));
    }

    @Operation(summary = "启用或禁用语义模型关联关系")
    @PostMapping("/relations/status")
    @OperationLog(module = "语义层", operation = "切换关联状态", description = "启用或禁用语义模型关联关系")
    public Result<SemRelation> updateRelationStatus(
            @Valid @RequestBody RelationStatusReq req,
            HttpServletRequest httpRequest,
            @RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
            @RequestHeader(value = "X-Username", required = false) String username) {
        semanticAccessGuard.assureManageAccess(httpRequest);
        String op = SemanticAccessGuard.resolveAuthenticatedOperatorName(httpRequest, operatorName, username);
        return Result.success(metadataService.updateRelationStatus(
                new RelationStatusReq(req.id(), req.status(), op)));
    }

    @Operation(summary = "从本体服务导入模型关联草稿（默认 DISABLED）")
    @PostMapping("/relations/import-from-ontology")
    @OperationLog(module = "语义层", operation = "导入本体关系", description = "从ontology-service只读导入OntRelation为DISABLED草稿")
    public Result<OntologyRelationSyncService.ImportResult> importRelationsFromOntology(
            HttpServletRequest httpRequest,
            @RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
            @RequestHeader(value = "X-Username", required = false) String username) {
        semanticAccessGuard.assureManageAccess(httpRequest);
        String op = SemanticAccessGuard.resolveAuthenticatedOperatorName(httpRequest, operatorName, username);
        return Result.success(ontologyRelationSyncService.importFromOntology(op));
    }

    @Operation(summary = "删除语义模型关联关系")
    @PostMapping("/relations/delete")
    @OperationLog(module = "语义层", operation = "删除关联关系", description = "逻辑删除语义模型关联关系")
    public Result<Void> deleteRelation(
            @Valid @RequestBody IdReq req,
            HttpServletRequest httpRequest,
            @RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
            @RequestHeader(value = "X-Username", required = false) String username) {
        semanticAccessGuard.assureManageAccess(httpRequest);
        String op = SemanticAccessGuard.resolveAuthenticatedOperatorName(httpRequest, operatorName, username);
        metadataService.deleteRelation(req.id(), op);
        return Result.success(null);
    }

    // -------------------------------------------------------------------------
    // Golden QA
    // -------------------------------------------------------------------------

    @Operation(summary = "查询标准问答对列表")
    @PostMapping("/golden-qa/list")
    @OperationLog(module = "语义层", operation = "查询标准问答", description = "查询语义层标准问答对")
    public Result<List<SemGoldenQa>> listGoldenQas(@RequestBody(required = false) GoldenQaQueryReq req) {
        return Result.success(metadataService.listGoldenQas(req));
    }

    @Operation(summary = "新增标准问答对")
    @PostMapping("/golden-qa/create")
    @OperationLog(module = "语义层", operation = "新增标准问答", description = "创建语义层标准问答对")
    public Result<SemGoldenQa> createGoldenQa(
            @RequestBody SemGoldenQa qa,
            HttpServletRequest httpRequest,
            @RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
            @RequestHeader(value = "X-Username", required = false) String username) {
        semanticAccessGuard.assureManageAccess(httpRequest);
        String op = SemanticAccessGuard.resolveAuthenticatedOperatorName(httpRequest, operatorName, username);
        return Result.success(metadataService.createGoldenQa(qa, op));
    }

    @Operation(summary = "更新标准问答对")
    @PostMapping("/golden-qa/update")
    @OperationLog(module = "语义层", operation = "更新标准问答", description = "更新语义层标准问答对")
    public Result<SemGoldenQa> updateGoldenQa(
            @RequestBody SemGoldenQa qa,
            HttpServletRequest httpRequest,
            @RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
            @RequestHeader(value = "X-Username", required = false) String username) {
        semanticAccessGuard.assureManageAccess(httpRequest);
        String op = SemanticAccessGuard.resolveAuthenticatedOperatorName(httpRequest, operatorName, username);
        return Result.success(metadataService.updateGoldenQa(qa, op));
    }

    @Operation(summary = "删除标准问答对")
    @PostMapping("/golden-qa/delete")
    @OperationLog(module = "语义层", operation = "删除标准问答", description = "逻辑删除语义层标准问答对")
    public Result<Void> deleteGoldenQa(
            @Valid @RequestBody IdReq req,
            HttpServletRequest httpRequest,
            @RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
            @RequestHeader(value = "X-Username", required = false) String username) {
        semanticAccessGuard.assureManageAccess(httpRequest);
        String op = SemanticAccessGuard.resolveAuthenticatedOperatorName(httpRequest, operatorName, username);
        metadataService.deleteGoldenQa(req.id(), op);
        return Result.success(null);
    }
}
