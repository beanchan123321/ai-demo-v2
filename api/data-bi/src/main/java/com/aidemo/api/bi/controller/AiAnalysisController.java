// by [GLM] CHB COD-AUTH 读路径 IDOR 收口：三个 AI 端点的 datasetId 直传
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
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import java.util.Map;
/**
 * AiAnalysisController：REST 控制器。
 */
@Slf4j
@Tag(name = "AI 智能分析", description = "图表推荐、数据洞察、异常检测")
@RestController
@RequestMapping("/api/bi/ai")
@RequiredArgsConstructor
public class AiAnalysisController {
    // by [GLM] CHB Sonar S109：HTTP 状态码字面量提取常量
    private static final int HTTP_BAD_REQUEST = 400;

    private final AiAnalysisService aiAnalysisService;
    /**
    * 对图表Type 执行推荐 操作。
     *
    * @param String 参数。
    * @param body 参数。
    * @param operatorName 参数。
     */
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
    /**
    * 处理generateInsights。
     *
    * @param String 参数。
    * @param body 参数。
    * @param operatorName 参数。
     */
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
    /**
    * 处理detectAnomalies。
     *
    * @param String 参数。
    * @param body 参数。
    * @param operatorName 参数。
     */
    @Operation(summary = "异常检测")
    @OperationLog(module = "驾驶舱", operation = "AI分析", description = "数据异常检测")
    @PostMapping("/anomaly-detect")
    public Result<Map<String, Object>> detectAnomalies(@RequestBody Map<String, Object> body,
            @RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
            @RequestHeader(value = "X-Username", required = false) String username) {
        Long datasetId = requireDatasetId(body);
        aiAnalysisService.assureDatasetAccessible(datasetId, operator(operatorName, username));
        Object fieldNameValue = body.get("fieldName");
        String fieldName = null;
        if (fieldNameValue != null) {
            fieldName = fieldNameValue.toString();
        }
        log.info("[AiAnalysisController#detectAnomalies] POST /api/bi/ai/anomaly-detect, datasetId={}, fieldName={}",
                datasetId, fieldName);
        return Result.success(aiAnalysisService.detectAnomalies(datasetId, fieldName));
    }
    /** 取网关注入的操作人名（X-Operator-Name 兜底 X-Username），用于数据集归属判定 // by [GLM] CHB COD-AUTH */
    private static String operator(String operatorName, String username) {
        if (operatorName != null && !operatorName.isBlank()) {
            return operatorName;
        }
        return username;
    }
    /** datasetId 必填且为正数（原实现 Long.valueOf(toString()) 缺键即 NPE 500） // by [GLM] CHB COD-AUTH */
    private static Long requireDatasetId(Map<String, Object> body) {
        Object value = null;
        if (body != null) {
            value = body.get("datasetId");
        }
        if (value == null || String.valueOf(value).isBlank()) {
            throw new BusinessException(HTTP_BAD_REQUEST, "datasetId不能为空");
        }
        try {
            long parsed;
            if (value instanceof Number number) {
                parsed = number.longValue();
            } else {
                parsed = Long.parseLong(String.valueOf(value));
            }
            if (parsed <= 0) {
                throw new NumberFormatException("datasetId must be positive");
            }
            return parsed;
        } catch (NumberFormatException e) {
            throw new BusinessException(HTTP_BAD_REQUEST, "datasetId格式无效");
        }
    }
}
