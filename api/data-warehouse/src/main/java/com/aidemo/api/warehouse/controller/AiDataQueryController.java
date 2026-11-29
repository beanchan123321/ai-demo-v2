// by [GLM] CHB
// by [GLM] CHB URL去ID：含 ID 类参数的 GET（datasets/fields、digest、schema、recommend）
// 翻转为 POST + JSON body；GET /datasets（keyword/pageNum/pageSize）无 ID 类参数保持 GET（契约豁免）
// by [GLM] CHB（P0修安全：/query 入口补 @Valid，激活 QueryRequest/FilterSpec 校验，COD-GEN-02）
package com.aidemo.api.warehouse.controller;
import com.aidemo.api.warehouse.entity.DwDatasetDigest;
import com.aidemo.api.warehouse.entity.DwDatasetFieldMeta;
import com.aidemo.api.warehouse.entity.DwDatasetRecommend;
import com.aidemo.api.warehouse.service.AiDataQueryService;
import com.aidemo.api.warehouse.service.DataIntelligenceService;
import com.aidemo.api.warehouse.service.DatasetService;
import com.aidemo.api.warehouse.service.impl.AiConfigGenerationServiceImpl;
import com.aidemo.api.warehouse.vo.DatasetFieldVO;
import com.aidemo.api.warehouse.vo.DatasetIdSo;
import com.aidemo.api.warehouse.vo.DatasetTableVO;
import com.aidemo.api.warehouse.vo.FilterSpec;
import com.aidemo.api.warehouse.vo.IdSo;
import com.aidemo.api.warehouse.vo.QueryRequest;
import com.aidemo.api.warehouse.vo.QueryResponse;
import com.aidemo.common.annotation.OperationLog;
import com.aidemo.common.result.PageResult;
import com.aidemo.common.result.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
/**
 * AI Agent 数据查询接口 — 统一查询 + 元数据发现
 *
 * <p>端点:
 * <ul>
 *   <li>POST /ai/query — 统一查询（覆盖 12 大数据能力）</li>
 *   <li>GET  /ai/datasets — 数据集清单（元数据发现）</li>
 *   <li>GET  /ai/datasets/fields?id= — 字段定义</li>
 *   <li>GET  /ai/digest?datasetId= — 数据摘要</li>
 *   <li>GET  /ai/schema?datasetId= — 字段扩展元数据</li>
 *   <li>GET  /ai/recommend?datasetId= — 查询推荐</li>
 * </ul>
 */
@Slf4j
@Tag(name = "AI Agent 数据查询", description = "供 AI Agent 调用的统一数据仓库查询接口")
@RestController
@RequestMapping("/api/warehouse/ai")
@RequiredArgsConstructor
public class AiDataQueryController {
    private final DatasetService datasetService;
    private final AiDataQueryService aiDataQueryService;
    private final DataIntelligenceService dataIntelligenceService;
    private final AiConfigGenerationServiceImpl aiConfigGenerationService;
    // ═══════════════════════════════════════════════════
    // 统一查询（覆盖全部 12 大数据能力）
    // ═══════════════════════════════════════════════════
    @Operation(summary = "统一数据查询（分页/过滤/裁剪/排序/聚合/TopN/分组/时间窗口/抽样/游标/摘要/执行计划）")
    @PostMapping("/query")
    @OperationLog(module = "数据集", operation = "查询", description = "AI统一数据查询")
    public Result<QueryResponse> query(@Valid @RequestBody QueryRequest request) {
        log.info("[query] 统一查询请求, datasetId={}", request.getDatasetId());
        return Result.success(aiDataQueryService.query(request));
    }
    // ═══════════════════════════════════════════════════
    // 元数据发现（Metadata Discovery）
    // ═══════════════════════════════════════════════════
    /** 获取数据集清单。豁免：keyword/pageNum/pageSize 均非 ID 类参数，保持 GET（契约豁免清单） // by [GLM] CHB URL去ID */
    @Operation(summary = "获取数据集清单")
    @GetMapping("/datasets")
    @OperationLog(module = "数据集", operation = "查询", description = "AI查询数据集清单")
    public Result<PageResult<DatasetTableVO>> listDatasets(
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "100") int pageSize) {
        log.info("[listDatasets] 获取数据集清单, keyword={}, page={}/{}", keyword, pageNum, pageSize);
        return Result.success(datasetService.page(null, keyword, pageNum, pageSize));
    }
    /** 获取数据集字段定义。// by [GLM] CHB URL去ID：GET id → POST body IdSo（data-bi DataWarehouseClient 已同步翻转） */
    @Operation(summary = "获取数据集字段定义")
    @PostMapping("/datasets/fields")
    @OperationLog(module = "数据集", operation = "查询", description = "AI查询数据集字段定义")
    public Result<List<DatasetFieldVO>> getFields(@Valid @RequestBody IdSo so) {
        log.info("[getFields] 获取字段定义, datasetId={}", so.getId());
        return Result.success(datasetService.getFields(so.getId()));
    }
    // ═══════════════════════════════════════════════════
    // 数据智能（Digest / Schema Discovery / Recommendation）
    // ═══════════════════════════════════════════════════
    /** 获取数据摘要（Data Digest）。// by [GLM] CHB URL去ID：GET datasetId → POST body DatasetIdSo */
    @Operation(summary = "获取数据摘要（Data Digest）")
    @PostMapping("/digest")
    @OperationLog(module = "数据集", operation = "查询", description = "查询数据摘要")
    public Result<DwDatasetDigest> getDigest(@Valid @RequestBody DatasetIdSo so) {
        log.info("[getDigest] 获取数据摘要, datasetId={}", so.getDatasetId());
        DwDatasetDigest digest = dataIntelligenceService.getDigest(so.getDatasetId());
        return Result.success(digest);
    }
    /** 获取字段扩展元数据（Schema Discovery）。// by [GLM] CHB URL去ID：GET datasetId → POST body DatasetIdSo */
    @Operation(summary = "获取字段扩展元数据（Schema Discovery）")
    @PostMapping("/schema")
    @OperationLog(module = "数据集字段", operation = "查询", description = "查询字段扩展元数据")
    public Result<List<DwDatasetFieldMeta>> getSchema(@Valid @RequestBody DatasetIdSo so) {
        log.info("[getSchema] 获取字段扩展元数据, datasetId={}", so.getDatasetId());
        return Result.success(dataIntelligenceService.getFieldMetas(so.getDatasetId()));
    }
    /** 获取查询推荐（Recommendation）。// by [GLM] CHB URL去ID：GET datasetId → POST body DatasetIdSo */
    @Operation(summary = "获取查询推荐（Recommendation）")
    @PostMapping("/recommend")
    @OperationLog(module = "数据集", operation = "查询", description = "查询数据集推荐配置")
    public Result<DwDatasetRecommend> getRecommend(@Valid @RequestBody DatasetIdSo so) {
        log.info("[getRecommend] 获取查询推荐, datasetId={}", so.getDatasetId());
        DwDatasetRecommend recommend = dataIntelligenceService.getRecommend(so.getDatasetId());
        return Result.success(recommend);
    }
    // ── 写入端点（数据集管理页面编辑用） ────────────
    @Operation(summary = "保存数据摘要")
    @PostMapping("/digest/save")
    @OperationLog(module = "数据集", operation = "编辑", description = "保存数据摘要")
    public Result<Void> saveDigest(@RequestBody DwDatasetDigest digest) {
        log.info("[saveDigest] 保存数据摘要, datasetId={}", digest.getDatasetId());
        dataIntelligenceService.saveDigest(digest);
        return Result.success(null);
    }
    @Operation(summary = "保存字段扩展元数据（批量覆盖）")
    @PostMapping("/schema/save")
    @OperationLog(module = "数据集字段", operation = "批量编辑", description = "保存字段扩展元数据")
    public Result<Void> saveFieldMetas(@RequestBody List<DwDatasetFieldMeta> metas) {
        log.info("[saveFieldMetas] 保存字段元数据, count={}", metas != null ? metas.size() : 0);
        dataIntelligenceService.saveFieldMetas(metas);
        return Result.success(null);
    }
    @Operation(summary = "保存查询推荐")
    @PostMapping("/recommend/save")
    @OperationLog(module = "数据集", operation = "编辑", description = "保存查询推荐配置")
    public Result<Void> saveRecommend(@RequestBody DwDatasetRecommend recommend) {
        log.info("[saveRecommend] 保存查询推荐, datasetId={}", recommend.getDatasetId());
        dataIntelligenceService.saveRecommend(recommend);
        return Result.success(null);
    }
    // ═══════════════════════════════════════════════════
    // AI 配置生成
    // ═══════════════════════════════════════════════════
    @Operation(summary = "AI 生成数据集配置（摘要+字段元数据+查询推荐）")
    @PostMapping("/generate-config")
    @OperationLog(module = "数据集", operation = "生成", description = "AI生成数据集配置")
    public Result<Map<String, Object>> generateConfig(@RequestBody Map<String, Object> request) {
        Object datasetIdValue = request.get("datasetId");
        if (datasetIdValue == null || datasetIdValue.toString().isBlank()) {
            throw new com.aidemo.common.exception.BusinessException("datasetId不能为空");
        }
        final Long datasetId;
        try {
            datasetId = Long.valueOf(datasetIdValue.toString());
        } catch (NumberFormatException e) {
            throw new com.aidemo.common.exception.BusinessException("datasetId格式非法");
        }
        log.info("[generateConfig] AI生成配置请求, datasetId={}", datasetId);
        String auxiliaryText = request.get("auxiliaryText") != null ? request.get("auxiliaryText").toString() : "";
        AiConfigGenerationServiceImpl.AiConfigResult result = aiConfigGenerationService.generateConfig(datasetId, auxiliaryText);
        Map<String, Object> response = new HashMap<>();
        response.put("digest", result.digest());
        response.put("fieldMetas", result.fieldMetas());
        response.put("recommend", result.recommend());
        return Result.success(response);
    }
}
