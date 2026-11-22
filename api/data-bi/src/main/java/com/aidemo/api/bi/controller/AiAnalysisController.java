//@AI-GEN:2026-11-15 [FIX] by [GLM] CHB COD-AUTH 读路径 IDOR 收口：三个 AI 端点的 datasetId 直传
// 原无归属校验——现统一前置 assureDatasetAccessible（operator 缺失 401；按 bi_chart_view 反查引用看板，
// 任一看板通过 assureDraftReadAccess 放行，否则 403），并补 datasetId 缺失/格式防御（400）
package com.aidemo.api.bi.controller;

import com.aidemo.api.bi.service.AiAnalysisService;
import com.aidemo.common.annotation.OperationLog;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.result.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@Slf4j
@Tag(name = "AI 智能分析", description = "图表推荐、数据洞察、异常检测")
@RestController
@RequestMapping("/api/bi/ai")
@RequiredArgsConstructor
public class AiAnalysisController {

    private final AiAnalysisService aiAnalysisService;

    @Operation(summary = "图表类型推荐")
    @OperationLog(module = "驾驶舱", operation = "AI分析", description = "图表类型推荐")
    @PostMapping("/chart-recommend")
    public Result<Map<String, Object>> recommendChartType(@RequestBody Map<String, Object> body,
                                                          @RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
                                                          @RequestHeader(value = "X-Username", required = false) String username) {
        Long datasetId = requireDatasetId(body);
        aiAnalysisService.assureDatasetAccessible(datasetId, operator(operatorName, username));
        log.info("[AiAnalysisController#recommendChartType] POST /api/bi/ai/chart-recommend, datasetId={}", datasetId);
        return Result.success(aiAnalysisService.recommendChartType(datasetId));
    }

    @Operation(summary = "数据洞察")
    @OperationLog(module = "驾驶舱", operation = "AI分析", description = "生成数据洞察")
    @PostMapping("/data-insights")
    public Result<Map<String, Object>> generateInsights(@RequestBody Map<String, Object> body,
                                                        @RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
                                                        @RequestHeader(value = "X-Username", required = false) String username) {
        Long datasetId = requireDatasetId(body);
        aiAnalysisService.assureDatasetAccessible(datasetId, operator(operatorName, username));
        log.info("[AiAnalysisController#generateInsights] POST /api/bi/ai/data-insights, datasetId={}", datasetId);
        return Result.success(aiAnalysisService.generateInsights(datasetId));
    }

    @Operation(summary = "异常检测")
    @OperationLog(module = "驾驶舱", operation = "AI分析", description = "数据异常检测")
    @PostMapping("/anomaly-detect")
    public Result<Map<String, Object>> detectAnomalies(@RequestBody Map<String, Object> body,
                                                       @RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
                                                       @RequestHeader(value = "X-Username", required = false) String username) {
        Long datasetId = requireDatasetId(body);
        aiAnalysisService.assureDatasetAccessible(datasetId, operator(operatorName, username));
        String fieldName = body.get("fieldName") != null ? body.get("fieldName").toString() : null;
        log.info("[AiAnalysisController#detectAnomalies] POST /api/bi/ai/anomaly-detect, datasetId={}, fieldName={}", datasetId, fieldName);
        return Result.success(aiAnalysisService.detectAnomalies(datasetId, fieldName));
    }

    /** 取网关注入的操作人名（X-Operator-Name 兜底 X-Username），用于数据集归属判定 //@AI-GEN:2026-11-15 [NEW] by [GLM] CHB COD-AUTH */
    private String operator(String operatorName, String username) {
        return operatorName != null && !operatorName.isBlank() ? operatorName : username;
    }

    /** datasetId 必填且为正数（原实现 Long.valueOf(toString()) 缺键即 NPE 500） //@AI-GEN:2026-11-15 [NEW] by [GLM] CHB COD-AUTH */
    private Long requireDatasetId(Map<String, Object> body) {
        Object value = body == null ? null : body.get("datasetId");
        if (value == null || String.valueOf(value).isBlank()) {
            throw new BusinessException(400, "datasetId不能为空");
        }
        try {
            long parsed = value instanceof Number number ? number.longValue() : Long.parseLong(String.valueOf(value));
            if (parsed <= 0) {
                throw new NumberFormatException("datasetId must be positive");
            }
            return parsed;
        } catch (NumberFormatException e) {
            throw new BusinessException(400, "datasetId格式无效");
        }
    }
}
