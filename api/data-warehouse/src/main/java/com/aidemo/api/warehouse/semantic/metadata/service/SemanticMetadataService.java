package com.aidemo.api.warehouse.semantic.metadata.service;

import com.aidemo.api.warehouse.entity.DwDatasetFieldMeta;
import com.aidemo.api.warehouse.entity.DwDatasetRecommend;
import com.aidemo.api.warehouse.entity.DwDatasetTable;
import com.aidemo.api.warehouse.semantic.metadata.dto.SemanticMetadataDtos.ApprovalReq;
import com.aidemo.api.warehouse.semantic.metadata.dto.SemanticMetadataDtos.DimensionQueryReq;
import com.aidemo.api.warehouse.semantic.metadata.dto.SemanticMetadataDtos.GoldenQaQueryReq;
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
import com.aidemo.api.warehouse.semantic.metadata.mapper.SemDimensionMapper;
import com.aidemo.api.warehouse.semantic.metadata.mapper.SemGoldenQaMapper;
import com.aidemo.api.warehouse.semantic.metadata.mapper.SemMetricMapper;
import com.aidemo.api.warehouse.semantic.metadata.mapper.SemModelMapper;
import com.aidemo.api.warehouse.semantic.metadata.mapper.SemRelationMapper;
import com.aidemo.api.warehouse.service.DataIntelligenceService;
import com.aidemo.api.warehouse.service.DatasetService;
import com.aidemo.api.warehouse.util.BiSqlValidator;
import com.aidemo.api.warehouse.vo.DatasetFieldVO;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.util.IdUtil;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 语义层元数据管理服务（Model / Dimension / Metric / Relation / GoldenQA）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SemanticMetadataService {

    private static final Set<String> VALID_CARDINALITIES = Set.of("1:1", "N:1", "1:N", "N:M");
    private static final Set<String> TIME_TYPES = Set.of("DATE", "DATETIME", "TIMESTAMP");
    private static final Pattern METRIC_PLACEHOLDER = Pattern.compile("\\$\\{([a-zA-Z_]\\w{0,63})}");
    private static final String DEFAULT_OPERATOR = "system";

    @Value("${askdata.semantic.allow-self-approve:false}")
    private boolean allowSelfApprove;

    private final SemModelMapper modelMapper;
    private final SemDimensionMapper dimensionMapper;
    private final SemMetricMapper metricMapper;
    private final SemRelationMapper relationMapper;
    private final SemGoldenQaMapper goldenQaMapper;
    private final DatasetService datasetService;
    private final DataIntelligenceService dataIntelligenceService;
    private final ApplicationEventPublisher eventPublisher;
    private final ObjectMapper objectMapper;

    // -------------------------------------------------------------------------
    // SemModel CRUD & Approval
    // -------------------------------------------------------------------------

    public SemModel getModel(Long id) {
        SemModel model = modelMapper.selectById(id);
        if (model == null) {
            throw new BusinessException(404, "语义模型不存在: " + id);
        }
        return model;
    }

    public List<SemModel> listModels(ModelQueryReq req) {
        return modelMapper.selectList(
                req != null ? req.keyword() : null,
                req != null ? req.approvalStatus() : null);
    }

    @Transactional(rollbackFor = Exception.class)
    public SemModel createModel(SemModel model, String operator) {
        if (model.getCode() == null || model.getCode().isBlank()) {
            throw new BusinessException(400, "模型编码不能为空");
        }
        if (model.getDatasetId() == null) {
            throw new BusinessException(400, "datasetId 不能为空");
        }
        if (modelMapper.countByCode(model.getCode().trim(), null) > 0) {
            throw new BusinessException(400, "模型编码已存在: " + model.getCode());
        }
        BiSqlValidator.validateSemanticExpression(model.getDefaultFilterSql(), "模型默认过滤条件", true);
        String op = normalizeOperator(operator);
        model.setId(IdUtil.nextId());
        model.setCode(model.getCode().trim());
        model.setApprovalStatus(SemanticApprovalStatus.DRAFT);
        if (model.getVersion() == null) {
            model.setVersion(1);
        }
        model.setCreateBy(op);
        model.setUpdateBy(op);
        model.setDeleted(0);
        modelMapper.insert(model);
        log.info("[SemanticMeta] 创建语义模型: id={}, code={}, datasetId={}", model.getId(), model.getCode(), model.getDatasetId());
        return modelMapper.selectById(model.getId());
    }

    @Transactional(rollbackFor = Exception.class)
    public SemModel updateModel(SemModel model, String operator) {
        SemModel existing = getModel(model.getId());
        if (model.getCode() != null && !model.getCode().isBlank()
                && modelMapper.countByCode(model.getCode().trim(), existing.getId()) > 0) {
            throw new BusinessException(400, "模型编码已存在: " + model.getCode());
        }
        if (model.getDefaultFilterSql() != null) {
            BiSqlValidator.validateSemanticExpression(model.getDefaultFilterSql(), "模型默认过滤条件", true);
        }
        boolean coreChanged = (model.getDatasetId() != null && !Objects.equals(model.getDatasetId(), existing.getDatasetId()))
                || (model.getDefaultFilterSql() != null
                && !Objects.equals(model.getDefaultFilterSql().trim(),
                existing.getDefaultFilterSql() != null ? existing.getDefaultFilterSql().trim() : null));
        boolean wasPublished = SemanticApprovalStatus.PUBLISHED.equalsIgnoreCase(existing.getApprovalStatus());
        if (wasPublished && coreChanged) {
            model.setApprovalStatus(SemanticApprovalStatus.DRAFT);
        }
        model.setUpdateBy(normalizeOperator(operator));
        modelMapper.updateById(model);
        if (wasPublished) {
            String action = coreChanged ? SemanticMetadataEvent.ACTION_DELETE : SemanticMetadataEvent.ACTION_UPSERT;
            eventPublisher.publishEvent(new SemanticMetadataEvent(
                    SemanticMetadataEvent.TYPE_MODEL, existing.getId(), existing.getCode(), action));
        }
        return modelMapper.selectById(existing.getId());
    }

    @Transactional(rollbackFor = Exception.class)
    public SemModel transitionModelApproval(ApprovalReq req) {
        SemModel existing = getModel(req.id());
        String target = req.targetStatus().trim().toUpperCase(Locale.ROOT);
        SemanticApprovalStatus.assertTransitionAllowed(existing.getApprovalStatus(), target);

        String op = normalizeOperator(req.operator());
        if (SemanticApprovalStatus.PUBLISHED.equals(target)) {
            if (!allowSelfApprove && existing.getCreateBy() != null && existing.getCreateBy().equalsIgnoreCase(op)) {
                throw new BusinessException(403, "禁止自审发布本人创建的语义模型，请由其他管理员审批");
            }
            BiSqlValidator.validateSemanticExpression(existing.getDefaultFilterSql(), "模型默认过滤条件", true);
        }
        int nextVersion = SemanticApprovalStatus.PUBLISHED.equals(target)
                ? (existing.getVersion() == null ? 1 : existing.getVersion() + 1)
                : (existing.getVersion() == null ? 1 : existing.getVersion());
        String approvedBy = SemanticApprovalStatus.PUBLISHED.equals(target) ? op : existing.getApprovedBy();

        modelMapper.updateApprovalStatus(existing.getId(), target, nextVersion, approvedBy, op);
        log.info("[SemanticMeta] 模型审批状态流转: id={}, code={}, {} -> {}, version={}",
                existing.getId(), existing.getCode(), existing.getApprovalStatus(), target, nextVersion);

        if (SemanticApprovalStatus.PUBLISHED.equals(target)) {
            eventPublisher.publishEvent(new SemanticMetadataEvent(
                    SemanticMetadataEvent.TYPE_MODEL, existing.getId(), existing.getCode(), SemanticMetadataEvent.ACTION_UPSERT));
        } else if (SemanticApprovalStatus.OFFLINE.equals(target)
                || SemanticApprovalStatus.DRAFT.equals(target)) {
            eventPublisher.publishEvent(new SemanticMetadataEvent(
                    SemanticMetadataEvent.TYPE_MODEL, existing.getId(), existing.getCode(), SemanticMetadataEvent.ACTION_DELETE));
        }
        return modelMapper.selectById(existing.getId());
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteModel(Long id, String operator) {
        SemModel existing = getModel(id);
        List<SemMetric> childMetrics = metricMapper.selectList(id, null, null);
        if (childMetrics != null && !childMetrics.isEmpty()) {
            throw new BusinessException(400, "模型下仍存在 " + childMetrics.size() + " 个未删除指标，请先清理后再删除");
        }
        List<SemRelation> activeRelations = relationMapper.selectList(id, "ACTIVE");
        if (activeRelations != null && !activeRelations.isEmpty()) {
            throw new BusinessException(400, "模型仍存在活跃关联关系，请先禁用或删除后再删除模型");
        }
        modelMapper.softDeleteById(id, normalizeOperator(operator));
        eventPublisher.publishEvent(new SemanticMetadataEvent(
                SemanticMetadataEvent.TYPE_MODEL, existing.getId(), existing.getCode(), SemanticMetadataEvent.ACTION_DELETE));
    }

    /**
     * 基于现有 Dataset 一键初始化 {@code sem_model} 及默认 {@code sem_dimension}（草稿状态）。
     */
    @Transactional(rollbackFor = Exception.class)
    public InitFromDatasetResp initFromDataset(InitFromDatasetReq req) {
        DwDatasetTable dataset = datasetService.getEntityById(req.datasetId());
        if (dataset == null || (dataset.getDeleted() != null && dataset.getDeleted() != 0)) {
            throw new BusinessException(404, "数据集不存在: " + req.datasetId());
        }
        List<DatasetFieldVO> fields = datasetService.getFields(req.datasetId());
        List<DwDatasetFieldMeta> fieldMetas = dataIntelligenceService.getFieldMetas(req.datasetId());
        DwDatasetRecommend recommend = dataIntelligenceService.getRecommend(req.datasetId());

        Map<String, DwDatasetFieldMeta> metaMap = new HashMap<>();
        if (fieldMetas != null) {
            for (DwDatasetFieldMeta meta : fieldMetas) {
                if (meta.getFieldName() != null) {
                    metaMap.put(meta.getFieldName().toLowerCase(Locale.ROOT), meta);
                }
            }
        }

        String op = normalizeOperator(req.operator());
        String modelCode = (req.modelCode() != null && !req.modelCode().isBlank())
                ? req.modelCode().trim()
                : "sem_ds_" + dataset.getId();
        if (modelMapper.countByCode(modelCode, null) > 0) {
            throw new BusinessException(400, "初始化失败，模型编码已存在: " + modelCode);
        }

        String defaultTimeCol = recommend != null ? recommend.getRecommendedTimeField() : null;
        String primaryKeyCol = resolvePrimaryKeyCol(fields, metaMap);

        SemModel model = new SemModel();
        model.setId(IdUtil.nextId());
        model.setCode(modelCode);
        model.setName(req.modelName() != null && !req.modelName().isBlank() ? req.modelName().trim() : dataset.getName());
        model.setDescription("从数据集 [" + dataset.getName() + "] 自动初始化");
        model.setDatasetId(dataset.getId());
        model.setOntologyObjectCode(req.ontologyObjectCode());
        model.setPrimaryKeyCol(primaryKeyCol);
        model.setDefaultTimeCol(defaultTimeCol);
        model.setApprovalStatus(SemanticApprovalStatus.DRAFT);
        model.setVersion(1);
        model.setCreateBy(op);
        model.setUpdateBy(op);
        model.setDeleted(0);
        modelMapper.insert(model);

        List<SemDimension> createdDims = new ArrayList<>();
        if (fields != null) {
            for (DatasetFieldVO f : fields) {
                String col = f.getOriginName();
                if (col == null || col.isBlank()) {
                    continue;
                }
                if ("q".equalsIgnoreCase(f.getGroupType())) {
                    // 度量列默认留给指标定义，不自动建维度
                    continue;
                }
                DwDatasetFieldMeta meta = metaMap.get(col.toLowerCase(Locale.ROOT));
                SemDimension dim = new SemDimension();
                dim.setId(IdUtil.nextId());
                dim.setModelId(model.getId());
                dim.setCode(col);
                dim.setName(resolveDisplayName(f, meta));
                dim.setDimType(resolveDimType(col, f.getType(), meta, defaultTimeCol));
                dim.setExpr(col);
                dim.setDataType(normalizeDataType(f.getType()));
                dim.setIsCommon(0);
                dim.setDictMappingJson(meta != null ? meta.getEnumValues() : null);
                dim.setSynonymsJson(toSynonymsJson(meta != null ? meta.getAlias() : null));
                dim.setDescription(meta != null ? meta.getDescription() : null);
                dim.setStatus("ACTIVE");
                dim.setCreateBy(op);
                dim.setUpdateBy(op);
                dim.setDeleted(0);
                dimensionMapper.insert(dim);
                createdDims.add(dim);
            }
        }
        log.info("[SemanticMeta] 从数据集一键初始化完成: datasetId={}, modelId={}, code={}, dimCount={}",
                dataset.getId(), model.getId(), model.getCode(), createdDims.size());
        return new InitFromDatasetResp(modelMapper.selectById(model.getId()), createdDims);
    }

    // -------------------------------------------------------------------------
    // SemDimension CRUD
    // -------------------------------------------------------------------------

    public SemDimension getDimension(Long id) {
        SemDimension dim = dimensionMapper.selectById(id);
        if (dim == null) {
            throw new BusinessException(404, "语义维度不存在: " + id);
        }
        return dim;
    }

    public List<SemDimension> listDimensions(DimensionQueryReq req) {
        return dimensionMapper.selectList(
                req != null ? req.modelId() : null,
                req != null ? req.keyword() : null,
                req != null ? req.status() : null);
    }

    @Transactional(rollbackFor = Exception.class)
    public SemDimension createDimension(SemDimension dim, String operator) {
        if (dim.getModelId() == null || dim.getCode() == null || dim.getCode().isBlank()) {
            throw new BusinessException(400, "modelId 与 code 不能为空");
        }
        SemModel parentModel = getModel(dim.getModelId());
        if (dimensionMapper.countByModelAndCode(dim.getModelId(), dim.getCode().trim(), null) > 0) {
            throw new BusinessException(400, "同模型下维度编码已存在: " + dim.getCode());
        }
        BiSqlValidator.validateSemanticExpression(dim.getExpr(), "维度表达式", false);
        String op = normalizeOperator(operator);
        dim.setId(IdUtil.nextId());
        dim.setCode(dim.getCode().trim());
        if (dim.getDataType() == null || dim.getDataType().isBlank()) {
            dim.setDataType("STRING");
        }
        if (dim.getIsCommon() == null) {
            dim.setIsCommon(0);
        }
        if (dim.getStatus() == null || dim.getStatus().isBlank()) {
            dim.setStatus("ACTIVE");
        }
        dim.setCreateBy(op);
        dim.setUpdateBy(op);
        dim.setDeleted(0);
        dimensionMapper.insert(dim);
        if (SemanticApprovalStatus.PUBLISHED.equalsIgnoreCase(parentModel.getApprovalStatus())) {
            eventPublisher.publishEvent(new SemanticMetadataEvent(
                    SemanticMetadataEvent.TYPE_DIMENSION, dim.getId(), dim.getCode(), SemanticMetadataEvent.ACTION_UPSERT));
        }
        return dimensionMapper.selectById(dim.getId());
    }

    @Transactional(rollbackFor = Exception.class)
    public SemDimension updateDimension(SemDimension dim, String operator) {
        SemDimension existing = getDimension(dim.getId());
        if (dim.getCode() != null && !dim.getCode().isBlank()
                && dimensionMapper.countByModelAndCode(existing.getModelId(), dim.getCode().trim(), existing.getId()) > 0) {
            throw new BusinessException(400, "同模型下维度编码已存在: " + dim.getCode());
        }
        if (dim.getExpr() != null) {
            BiSqlValidator.validateSemanticExpression(dim.getExpr(), "维度表达式", false);
        }
        dim.setUpdateBy(normalizeOperator(operator));
        dimensionMapper.updateById(dim);
        SemModel parentModel = existing.getModelId() != null ? modelMapper.selectById(existing.getModelId()) : null;
        if (parentModel != null && SemanticApprovalStatus.PUBLISHED.equalsIgnoreCase(parentModel.getApprovalStatus())) {
            eventPublisher.publishEvent(new SemanticMetadataEvent(
                    SemanticMetadataEvent.TYPE_DIMENSION, existing.getId(),
                    dim.getCode() != null ? dim.getCode() : existing.getCode(),
                    SemanticMetadataEvent.ACTION_UPSERT));
        }
        return dimensionMapper.selectById(existing.getId());
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteDimension(Long id, String operator) {
        SemDimension existing = getDimension(id);
        dimensionMapper.softDeleteById(id, normalizeOperator(operator));
        eventPublisher.publishEvent(new SemanticMetadataEvent(
                SemanticMetadataEvent.TYPE_DIMENSION, existing.getId(), existing.getCode(), SemanticMetadataEvent.ACTION_DELETE));
    }

    // -------------------------------------------------------------------------
    // SemMetric CRUD & Approval
    // -------------------------------------------------------------------------

    public SemMetric getMetric(Long id) {
        SemMetric metric = metricMapper.selectById(id);
        if (metric == null) {
            throw new BusinessException(404, "语义指标不存在: " + id);
        }
        return metric;
    }

    public List<SemMetric> listMetrics(MetricQueryReq req) {
        return metricMapper.selectList(
                req != null ? req.modelId() : null,
                req != null ? req.keyword() : null,
                req != null ? req.approvalStatus() : null);
    }

    @Transactional(rollbackFor = Exception.class)
    public SemMetric createMetric(SemMetric metric, String operator) {
        if (metric.getCode() == null || metric.getCode().isBlank()) {
            throw new BusinessException(400, "指标编码不能为空");
        }
        if (!"RATIO".equalsIgnoreCase(metric.getMetricType()) && metric.getModelId() == null) {
            throw new BusinessException(400, "ATOMIC/DERIVED 指标必须绑定 modelId");
        }
        if (metric.getModelId() != null) {
            getModel(metric.getModelId());
        }
        if (metricMapper.countByCode(metric.getCode().trim(), null) > 0) {
            throw new BusinessException(400, "指标编码已存在: " + metric.getCode());
        }
        validateMetricExpressions(metric.getMetricType(), metric.getAggExpr(), metric.getFilterExpr());
        autoFillRatioRefMetrics(metric, metric.getMetricType(), metric.getAggExpr());
        String op = normalizeOperator(operator);
        metric.setId(IdUtil.nextId());
        metric.setCode(metric.getCode().trim());
        metric.setApprovalStatus(SemanticApprovalStatus.DRAFT);
        if (metric.getVersion() == null) {
            metric.setVersion(1);
        }
        if (metric.getPrecisionScale() == null) {
            metric.setPrecisionScale(2);
        }
        metric.setCreateBy(op);
        metric.setUpdateBy(op);
        metric.setDeleted(0);
        metricMapper.insert(metric);
        log.info("[SemanticMeta] 创建语义指标: id={}, code={}, type={}", metric.getId(), metric.getCode(), metric.getMetricType());
        return metricMapper.selectById(metric.getId());
    }

    @Transactional(rollbackFor = Exception.class)
    public SemMetric updateMetric(SemMetric metric, String operator) {
        SemMetric existing = getMetric(metric.getId());
        if (metric.getCode() != null && !metric.getCode().isBlank()
                && metricMapper.countByCode(metric.getCode().trim(), existing.getId()) > 0) {
            throw new BusinessException(400, "指标编码已存在: " + metric.getCode());
        }
        String effectiveType = metric.getMetricType() != null ? metric.getMetricType() : existing.getMetricType();
        String effectiveAggExpr = metric.getAggExpr() != null ? metric.getAggExpr() : existing.getAggExpr();
        String effectiveFilterExpr = metric.getFilterExpr() != null ? metric.getFilterExpr() : existing.getFilterExpr();
        validateMetricExpressions(effectiveType, metric.getAggExpr(), metric.getFilterExpr());
        autoFillRatioRefMetrics(metric, effectiveType, effectiveAggExpr);

        boolean coreChanged = (metric.getModelId() != null && !Objects.equals(metric.getModelId(), existing.getModelId()))
                || (metric.getMetricType() != null && !Objects.equals(metric.getMetricType(), existing.getMetricType()))
                || (metric.getAggType() != null && !Objects.equals(metric.getAggType(), existing.getAggType()))
                || (metric.getAggExpr() != null && !Objects.equals(metric.getAggExpr().trim(),
                existing.getAggExpr() != null ? existing.getAggExpr().trim() : null))
                || (metric.getFilterExpr() != null && !Objects.equals(metric.getFilterExpr().trim(),
                existing.getFilterExpr() != null ? existing.getFilterExpr().trim() : null));
        boolean wasPublished = SemanticApprovalStatus.PUBLISHED.equalsIgnoreCase(existing.getApprovalStatus());
        if (wasPublished && coreChanged) {
            metric.setApprovalStatus(SemanticApprovalStatus.DRAFT);
        }
        metric.setUpdateBy(normalizeOperator(operator));
        metricMapper.updateById(metric);
        if (wasPublished) {
            String action = coreChanged ? SemanticMetadataEvent.ACTION_DELETE : SemanticMetadataEvent.ACTION_UPSERT;
            eventPublisher.publishEvent(new SemanticMetadataEvent(
                    SemanticMetadataEvent.TYPE_METRIC, existing.getId(),
                    metric.getCode() != null ? metric.getCode() : existing.getCode(),
                    action));
        }
        return metricMapper.selectById(existing.getId());
    }

    @Transactional(rollbackFor = Exception.class)
    public SemMetric transitionMetricApproval(ApprovalReq req) {
        SemMetric existing = getMetric(req.id());
        String target = req.targetStatus().trim().toUpperCase(Locale.ROOT);
        SemanticApprovalStatus.assertTransitionAllowed(existing.getApprovalStatus(), target);

        String op = normalizeOperator(req.operator());
        if (SemanticApprovalStatus.PUBLISHED.equals(target)) {
            if (!allowSelfApprove && existing.getCreateBy() != null && existing.getCreateBy().equalsIgnoreCase(op)) {
                throw new BusinessException(403, "禁止自审发布本人创建的语义指标，请由其他管理员审批");
            }
            validateMetricExpressions(existing.getMetricType(), existing.getAggExpr(), existing.getFilterExpr());
        }
        int nextVersion = SemanticApprovalStatus.PUBLISHED.equals(target)
                ? (existing.getVersion() == null ? 1 : existing.getVersion() + 1)
                : (existing.getVersion() == null ? 1 : existing.getVersion());
        String approvedBy = SemanticApprovalStatus.PUBLISHED.equals(target) ? op : existing.getApprovedBy();

        metricMapper.updateApprovalStatus(existing.getId(), target, nextVersion, approvedBy, op);
        log.info("[SemanticMeta] 指标审批状态流转: id={}, code={}, {} -> {}, version={}",
                existing.getId(), existing.getCode(), existing.getApprovalStatus(), target, nextVersion);

        if (SemanticApprovalStatus.PUBLISHED.equals(target)) {
            eventPublisher.publishEvent(new SemanticMetadataEvent(
                    SemanticMetadataEvent.TYPE_METRIC, existing.getId(), existing.getCode(), SemanticMetadataEvent.ACTION_UPSERT));
        } else if (SemanticApprovalStatus.OFFLINE.equals(target)
                || SemanticApprovalStatus.DRAFT.equals(target)) {
            eventPublisher.publishEvent(new SemanticMetadataEvent(
                    SemanticMetadataEvent.TYPE_METRIC, existing.getId(), existing.getCode(), SemanticMetadataEvent.ACTION_DELETE));
        }
        return metricMapper.selectById(existing.getId());
    }

    private void validateMetricExpressions(String metricType, String aggExpr, String filterExpr) {
        if (aggExpr != null && !aggExpr.isBlank()) {
            String exprToCheck = "RATIO".equalsIgnoreCase(metricType)
                    ? METRIC_PLACEHOLDER.matcher(aggExpr).replaceAll("1.0")
                    : aggExpr;
            BiSqlValidator.validateSemanticExpression(exprToCheck, "指标聚合表达式", false);
        }
        if (filterExpr != null && !filterExpr.isBlank()) {
            BiSqlValidator.validateSemanticExpression(filterExpr, "指标过滤表达式", true);
        }
    }

    private void autoFillRatioRefMetrics(SemMetric metric, String metricType, String aggExpr) {
        if (!"RATIO".equalsIgnoreCase(metricType) || aggExpr == null || aggExpr.isBlank()) {
            return;
        }
        if (metric.getRefMetricCodesJson() != null && !metric.getRefMetricCodesJson().isBlank()) {
            return;
        }
        Set<String> refs = new LinkedHashSet<>();
        Matcher matcher = METRIC_PLACEHOLDER.matcher(aggExpr);
        while (matcher.find()) {
            refs.add(matcher.group(1));
        }
        if (!refs.isEmpty()) {
            try {
                metric.setRefMetricCodesJson(objectMapper.writeValueAsString(refs));
            } catch (Exception ignored) {
                // fallback silently
            }
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteMetric(Long id, String operator) {
        SemMetric existing = getMetric(id);
        metricMapper.softDeleteById(id, normalizeOperator(operator));
        eventPublisher.publishEvent(new SemanticMetadataEvent(
                SemanticMetadataEvent.TYPE_METRIC, existing.getId(), existing.getCode(), SemanticMetadataEvent.ACTION_DELETE));
    }

    // -------------------------------------------------------------------------
    // SemRelation CRUD & Activation Validation
    // -------------------------------------------------------------------------

    public SemRelation getRelation(Long id) {
        SemRelation rel = relationMapper.selectById(id);
        if (rel == null) {
            throw new BusinessException(404, "语义关联关系不存在: " + id);
        }
        return rel;
    }

    public List<SemRelation> listRelations(RelationQueryReq req) {
        return relationMapper.selectList(
                req != null ? req.modelId() : null,
                req != null ? req.status() : null);
    }

    @Transactional(rollbackFor = Exception.class)
    public SemRelation createRelation(SemRelation rel, String operator) {
        if (rel.getCode() == null || rel.getCode().isBlank()) {
            throw new BusinessException(400, "关系编码不能为空");
        }
        if (rel.getLeftModelId() == null || rel.getRightModelId() == null) {
            throw new BusinessException(400, "leftModelId 与 rightModelId 不能为空");
        }
        if (relationMapper.countByCode(rel.getCode().trim(), null) > 0) {
            throw new BusinessException(400, "关系编码已存在: " + rel.getCode());
        }
        String targetStatus = (rel.getStatus() == null || rel.getStatus().isBlank())
                ? "DISABLED" : rel.getStatus().trim().toUpperCase(Locale.ROOT);
        if ("ACTIVE".equals(targetStatus)) {
            assertRelationReadyToActivate(rel);
        }
        String op = normalizeOperator(operator);
        rel.setId(IdUtil.nextId());
        rel.setCode(rel.getCode().trim());
        if (rel.getJoinType() == null || rel.getJoinType().isBlank()) {
            rel.setJoinType("LEFT");
        }
        if (rel.getSourceType() == null || rel.getSourceType().isBlank()) {
            rel.setSourceType("MANUAL");
        }
        rel.setStatus(targetStatus);
        rel.setCreateBy(op);
        rel.setUpdateBy(op);
        rel.setDeleted(0);
        relationMapper.insert(rel);
        return relationMapper.selectById(rel.getId());
    }

    @Transactional(rollbackFor = Exception.class)
    public SemRelation updateRelation(SemRelation rel, String operator) {
        SemRelation existing = getRelation(rel.getId());
        if (rel.getCode() != null && !rel.getCode().isBlank()
                && relationMapper.countByCode(rel.getCode().trim(), existing.getId()) > 0) {
            throw new BusinessException(400, "关系编码已存在: " + rel.getCode());
        }
        rel.setUpdateBy(normalizeOperator(operator));
        relationMapper.updateById(rel);
        SemRelation updated = relationMapper.selectById(existing.getId());
        if ("ACTIVE".equalsIgnoreCase(updated.getStatus())) {
            assertRelationReadyToActivate(updated);
        }
        return updated;
    }

    @Transactional(rollbackFor = Exception.class)
    public SemRelation updateRelationStatus(RelationStatusReq req) {
        SemRelation existing = getRelation(req.id());
        String target = req.status().trim().toUpperCase(Locale.ROOT);
        if ("ACTIVE".equals(target)) {
            assertRelationReadyToActivate(existing);
        }
        relationMapper.updateStatus(existing.getId(), target, normalizeOperator(req.operator()));
        log.info("[SemanticMeta] 更新关系状态: id={}, code={}, status={}", existing.getId(), existing.getCode(), target);
        return relationMapper.selectById(existing.getId());
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteRelation(Long id, String operator) {
        getRelation(id);
        relationMapper.softDeleteById(id, normalizeOperator(operator));
    }

    /**
     * 强校验：启用前必须具备合法的 {@code cardinality} 与非空 {@code joinKeysJson}。
     */
    public void assertRelationReadyToActivate(SemRelation rel) {
        String card = rel.getCardinality() == null ? "" : rel.getCardinality().trim().toUpperCase(Locale.ROOT);
        if (!VALID_CARDINALITIES.contains(card)) {
            throw new BusinessException(400, "启用关联关系前必须配置合法 cardinality（1:1/N:1/1:N/N:M）");
        }
        if (rel.getJoinKeysJson() == null || rel.getJoinKeysJson().isBlank()) {
            throw new BusinessException(400, "启用关联关系前必须配置 joinKeysJson");
        }
        try {
            JsonNode arr = objectMapper.readTree(rel.getJoinKeysJson());
            if (!arr.isArray() || arr.isEmpty()) {
                throw new BusinessException(400, "joinKeysJson 必须为非空 JSON 数组");
            }
            for (JsonNode item : arr) {
                if (!item.hasNonNull("leftCol") || !item.hasNonNull("rightCol")
                        || item.get("leftCol").asText().isBlank()
                        || item.get("rightCol").asText().isBlank()) {
                    throw new BusinessException(400, "joinKeysJson 每项必须包含非空 leftCol 与 rightCol");
                }
            }
        } catch (BusinessException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new BusinessException(400, "joinKeysJson JSON 格式非法: " + ex.getMessage());
        }
    }

    // -------------------------------------------------------------------------
    // SemGoldenQa CRUD
    // -------------------------------------------------------------------------

    public SemGoldenQa getGoldenQa(Long id) {
        SemGoldenQa qa = goldenQaMapper.selectById(id);
        if (qa == null) {
            throw new BusinessException(404, "标准问答对不存在: " + id);
        }
        return qa;
    }

    public List<SemGoldenQa> listGoldenQas(GoldenQaQueryReq req) {
        return goldenQaMapper.selectList(
                req != null ? req.routeType() : null,
                req != null ? req.status() : null,
                req != null ? req.keyword() : null);
    }

    @Transactional(rollbackFor = Exception.class)
    public SemGoldenQa createGoldenQa(SemGoldenQa qa, String operator) {
        if (qa.getQuestion() == null || qa.getQuestion().isBlank()) {
            throw new BusinessException(400, "question 不能为空");
        }
        String op = normalizeOperator(operator);
        qa.setId(IdUtil.nextId());
        if (qa.getRouteType() == null || qa.getRouteType().isBlank()) {
            qa.setRouteType("SEMANTIC");
        }
        if (qa.getHitCount() == null) {
            qa.setHitCount(0L);
        }
        if (qa.getIsRegressionCase() == null) {
            qa.setIsRegressionCase(1);
        }
        if (qa.getStatus() == null || qa.getStatus().isBlank()) {
            qa.setStatus("ACTIVE");
        }
        qa.setCreateBy(op);
        qa.setUpdateBy(op);
        qa.setDeleted(0);
        goldenQaMapper.insert(qa);
        return goldenQaMapper.selectById(qa.getId());
    }

    @Transactional(rollbackFor = Exception.class)
    public SemGoldenQa updateGoldenQa(SemGoldenQa qa, String operator) {
        SemGoldenQa existing = getGoldenQa(qa.getId());
        qa.setUpdateBy(normalizeOperator(operator));
        goldenQaMapper.updateById(qa);
        return goldenQaMapper.selectById(existing.getId());
    }

    @Transactional(rollbackFor = Exception.class)
    public void deleteGoldenQa(Long id, String operator) {
        getGoldenQa(id);
        goldenQaMapper.softDeleteById(id, normalizeOperator(operator));
    }

    // -------------------------------------------------------------------------
    // Helpers
    // -------------------------------------------------------------------------

    private static String normalizeOperator(String operator) {
        return (operator == null || operator.isBlank()) ? DEFAULT_OPERATOR : operator.trim();
    }

    private static String resolvePrimaryKeyCol(List<DatasetFieldVO> fields, Map<String, DwDatasetFieldMeta> metaMap) {
        if (fields == null || fields.isEmpty()) {
            return "id";
        }
        for (DatasetFieldVO f : fields) {
            if ("id".equalsIgnoreCase(f.getOriginName())) {
                return f.getOriginName();
            }
        }
        for (DatasetFieldVO f : fields) {
            DwDatasetFieldMeta meta = f.getOriginName() == null ? null : metaMap.get(f.getOriginName().toLowerCase(Locale.ROOT));
            if (meta != null && "PERSON_ID".equalsIgnoreCase(meta.getSemanticRole())) {
                return f.getOriginName();
            }
        }
        return fields.get(0).getOriginName() != null ? fields.get(0).getOriginName() : "id";
    }

    private static String resolveDisplayName(DatasetFieldVO f, DwDatasetFieldMeta meta) {
        if (meta != null && meta.getDisplayName() != null && !meta.getDisplayName().isBlank()) {
            return meta.getDisplayName();
        }
        if (f.getName() != null && !f.getName().isBlank()) {
            return f.getName();
        }
        return f.getOriginName();
    }

    private static String resolveDimType(String col, String fieldType, DwDatasetFieldMeta meta, String defaultTimeCol) {
        if (defaultTimeCol != null && defaultTimeCol.equalsIgnoreCase(col)) {
            return "TIME";
        }
        if (meta != null && meta.getSemanticRole() != null) {
            String role = meta.getSemanticRole().toUpperCase(Locale.ROOT);
            if ("TIME".equals(role)) {
                return "TIME";
            }
            if ("PERSON_ID".equals(role)) {
                return "ENTITY_ID";
            }
        }
        if (fieldType != null && TIME_TYPES.contains(fieldType.toUpperCase(Locale.ROOT))) {
            return "TIME";
        }
        if (col.toLowerCase(Locale.ROOT).endsWith("_id") || "id".equalsIgnoreCase(col)) {
            return "ENTITY_ID";
        }
        return "CATEGORICAL";
    }

    private static String normalizeDataType(String fieldType) {
        if (fieldType == null || fieldType.isBlank()) {
            return "STRING";
        }
        String upper = fieldType.toUpperCase(Locale.ROOT);
        if (upper.contains("DATETIME") || upper.contains("TIMESTAMP")) {
            return "DATETIME";
        }
        if (upper.contains("DATE")) {
            return "DATE";
        }
        if (upper.contains("BIGINT")) {
            return "BIGINT";
        }
        if (upper.contains("INT")) {
            return "INT";
        }
        return "STRING";
    }

    private String toSynonymsJson(String alias) {
        if (alias == null || alias.isBlank()) {
            return null;
        }
        try {
            return objectMapper.writeValueAsString(List.of(alias.trim()));
        } catch (Exception ex) {
            log.debug("序列化同义词失败: alias={}", alias, ex);
            return null;
        }
    }
}
