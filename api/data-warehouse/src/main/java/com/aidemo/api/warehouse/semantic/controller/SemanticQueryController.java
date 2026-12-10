package com.aidemo.api.warehouse.semantic.controller;

import com.aidemo.api.warehouse.semantic.askdata.drilldown.SemanticDrilldownService;
import com.aidemo.api.warehouse.semantic.askdata.router.SemanticAskDataRouter;
import com.aidemo.api.warehouse.semantic.compiler.MqlQuery;
import com.aidemo.api.warehouse.semantic.sync.SemanticIndexSyncListener;
import com.aidemo.api.warehouse.vo.QueryResponse;
import com.aidemo.common.annotation.OperationLog;
import com.aidemo.common.auth.InternalAuthToken;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.result.Result;
import com.aidemo.common.util.ServletRequestUtil;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

/**
 * 语义层确定性查询与明细下钻接口（含面向 BI / Agent 的内部签名端点）。
 */
@Slf4j
@Tag(name = "语义层查询引擎", description = "MQL 确定性执行、双路问数与语义明细下钻")
@RestController
@RequiredArgsConstructor
@OperationLog(module = "语义层", operation = "语义查询", description = "语义层确定性查询与下钻")
public class SemanticQueryController {

    private final SemanticAskDataRouter askDataRouter;
    private final SemanticDrilldownService drilldownService;
    private final SemanticIndexSyncListener indexSyncListener;
    private final com.aidemo.api.warehouse.semantic.metadata.service.SemanticAccessGuard semanticAccessGuard;

    @Data
    public static class MqlExecuteReq {
        private MqlQuery mql;
        private Long userId;
        private String traceId;
    }

    @Data
    public static class AskSemanticReq {
        private String question;
        private Long userId;
        private String traceId;
    }

    @Operation(summary = "确定性执行 MQL 查询（免 LLM）")
    @PostMapping("/api/warehouse/semantic/query/mql")
    @OperationLog(module = "语义层", operation = "执行MQL", description = "确定性编译并执行MQL查询")
    public Result<QueryResponse> executeMql(
            @RequestBody MqlExecuteReq req,
            HttpServletRequest httpRequest,
            @RequestHeader(value = "X-Trace-Id", required = false) String headerTraceId) {
        Long userId = requireAuthenticatedUserId(httpRequest);
        String traceId = (req != null && req.getTraceId() != null) ? req.getTraceId() : headerTraceId;
        MqlQuery mql = req != null ? req.getMql() : null;
        return Result.success(askDataRouter.executeMql(mql, userId, traceId));
    }

    @Operation(summary = "双路语义问数试跑（NL2MQL）")
    @PostMapping("/api/warehouse/semantic/query/ask")
    @OperationLog(module = "语义层", operation = "语义问数", description = "双路语义问数路由")
    public Result<QueryResponse> askSemantic(
            @RequestBody AskSemanticReq req,
            HttpServletRequest httpRequest,
            @RequestHeader(value = "X-Trace-Id", required = false) String headerTraceId) {
        Long userId = requireAuthenticatedUserId(httpRequest);
        String traceId = (req != null && req.getTraceId() != null) ? req.getTraceId() : headerTraceId;
        String question = req != null ? req.getQuestion() : null;
        return Result.success(askDataRouter.tryRouteSemantic(question, userId, traceId).orElseGet(() -> {
            QueryResponse fallback = new QueryResponse();
            fallback.setQuerySource("DATASET");
            return fallback;
        }));
    }

    @Operation(summary = "语义指标明细下钻")
    @PostMapping("/api/warehouse/semantic/query/drilldown")
    @OperationLog(module = "语义层", operation = "明细下钻", description = "从语义指标下钻至Dataset明细")
    public Result<QueryResponse> drilldown(
            @RequestBody SemanticDrilldownService.DrilldownRequest req,
            HttpServletRequest httpRequest,
            @RequestHeader(value = "X-Trace-Id", required = false) String headerTraceId) {
        Long userId = requireAuthenticatedUserId(httpRequest);
        if (req != null) {
            req.setUserId(userId);
            if (req.getTraceId() == null) {
                req.setTraceId(headerTraceId);
            }
        }
        return Result.success(drilldownService.drilldown(req));
    }

    @Operation(summary = "手工重放失败的语义索引同步任务")
    @PostMapping("/api/warehouse/semantic/query/sync-replay")
    @OperationLog(module = "语义层", operation = "索引补偿重放", description = "重放sem:sync:pending失败任务")
    public Result<Integer> replayPendingSync(HttpServletRequest httpRequest) {
        semanticAccessGuard.assureManageAccess(httpRequest);
        return Result.success(indexSyncListener.replayPendingCompensation());
    }

    /**
     * 内部 MQL 确定性执行端点（供 data-bi 免 AI 刷新 / ai-agent-service 调用）。
     */
    @Operation(summary = "内部 MQL 确定性执行（签名鉴权）")
    @PostMapping("/internal/warehouse/semantic/mql")
    @OperationLog(module = "语义层内部接口", operation = "内部执行MQL", description = "供BI与Agent内部调用的确定性MQL查询")
    public Result<QueryResponse> internalExecuteMql(
            @RequestBody MqlExecuteReq req,
            HttpServletRequest httpRequest) {
        if (InternalAuthToken.isConfigured()
                && !InternalAuthToken.matches(httpRequest.getHeader("X-Internal-Token"))) {
            throw new BusinessException(401, "缺少或无效的内部服务令牌");
        }
        Long operatorId = ServletRequestUtil.getOperatorId(httpRequest);
        if (operatorId == null) {
            throw new BusinessException(401, "缺少或无效的内部身份签名");
        }
        Long effectiveUserId = (req != null && req.getUserId() != null) ? req.getUserId() : operatorId;
        String traceId = (req != null && req.getTraceId() != null)
                ? req.getTraceId() : httpRequest.getHeader("X-Trace-Id");
        return Result.success(askDataRouter.executeMql(req != null ? req.getMql() : null, effectiveUserId, traceId));
    }

    /**
     * 内部语义下钻端点（供 data-bi / ai-agent-service 内部签名调用）。
     */
    @Operation(summary = "内部语义明细下钻（签名鉴权）")
    @PostMapping("/internal/warehouse/semantic/drilldown")
    @OperationLog(module = "语义层内部接口", operation = "内部语义下钻", description = "供BI与Agent内部调用的语义明细下钻")
    public Result<QueryResponse> internalDrilldown(
            @RequestBody SemanticDrilldownService.DrilldownRequest req,
            HttpServletRequest httpRequest) {
        if (InternalAuthToken.isConfigured()
                && !InternalAuthToken.matches(httpRequest.getHeader("X-Internal-Token"))) {
            throw new BusinessException(401, "缺少或无效的内部服务令牌");
        }
        Long operatorId = ServletRequestUtil.getOperatorId(httpRequest);
        if (operatorId == null) {
            throw new BusinessException(401, "缺少或无效的内部身份签名");
        }
        if (req != null) {
            if (req.getUserId() == null) {
                req.setUserId(operatorId);
            }
            if (req.getTraceId() == null) {
                req.setTraceId(httpRequest.getHeader("X-Trace-Id"));
            }
        }
        return Result.success(drilldownService.drilldown(req));
    }

    private static Long requireAuthenticatedUserId(HttpServletRequest httpRequest) {
        Long uid = com.aidemo.api.warehouse.semantic.metadata.service.SemanticAccessGuard
                .resolveAuthenticatedUserId(httpRequest);
        if (uid == null || uid <= 0) {
            throw new BusinessException(401, "未登录或缺少有效用户身份");
        }
        return uid;
    }
}
