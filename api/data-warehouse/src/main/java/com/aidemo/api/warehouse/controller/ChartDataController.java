package com.aidemo.api.warehouse.controller;
import com.aidemo.common.result.Result;
import com.aidemo.common.annotation.OperationLog;
import com.aidemo.api.warehouse.service.ChartDataService;
import com.aidemo.api.warehouse.service.SqlParamInjector;
import com.aidemo.api.warehouse.vo.DatasetUserContext;
import com.aidemo.api.warehouse.vo.ChartDataRequest;
import com.aidemo.api.warehouse.vo.ChartDataVO;
import com.aidemo.api.warehouse.vo.UserIdSo;
import com.aidemo.common.util.JwtService;
import io.jsonwebtoken.Claims;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
@Slf4j
@Tag(name = "图表数据查询（供 BI 调用）")
@RestController
@RequestMapping("/api/warehouse/chart")
@RequiredArgsConstructor
@OperationLog(module = "数据仓库", operation = "图表查询", description = "图表数据查询审计") // by [GLM] ZR 审计全覆盖（类级，方法未标注时回退）
public class ChartDataController {
    private final ChartDataService chartDataService;
    private final SqlParamInjector sqlParamInjector;
    private final JwtService jwtService;
    /**
     * 用户数据集上下文查询（供 BI 调用）。// by [GLM] CHB URL去ID：
     * GET userId query → POST body UserIdSo；userId 必须等于当前登录用户（token+X-User-Id 双重比对）的强校验保留。
     */
    @PostMapping("/user-context")
    public Result<DatasetUserContext> getUserContext(@Valid @RequestBody UserIdSo so,
            @RequestHeader(value = "X-User-Id", required = false) String authenticatedUserId,
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        Long userId = so.getUserId();
        Long tokenUserId = requireTokenUserId(authorization);
        if (!userId.equals(tokenUserId) || !String.valueOf(tokenUserId).equals(authenticatedUserId)) {
            throw new com.aidemo.common.exception.BusinessException(403, "只能读取当前登录用户的上下文");
        }
        SqlParamInjector.UserContext context = sqlParamInjector.loadUser(userId);
        if (context == null || context.deptId() == null || context.deptIds() == null || context.deptIds().isEmpty()) {
            throw new com.aidemo.common.exception.BusinessException("无法解析完整用户与部门上下文");
        }
        DatasetUserContext result = new DatasetUserContext();
        result.setUserId(context.userId());
        result.setUsername(context.username());
        result.setRealName(context.realName());
        result.setDeptId(context.deptId());
        result.setDeptIds(context.deptIds());
        return Result.success(result);
    }
    @Operation(summary = "执行图表数据查询")
    @PostMapping("/data")
    public Result<ChartDataVO> getChartData(@RequestBody ChartDataRequest request,
            @org.springframework.web.bind.annotation.RequestHeader(value = "X-User-Id", required = false) String userId,
            @RequestHeader(value = "Authorization", required = false) String authorization) {
        log.info("[getChartData] 图表数据查询请求, tableId={}", request.getTableId());
        Long uid = null;
        try { uid = userId == null || userId.isBlank() ? null : Long.parseLong(userId); } catch (NumberFormatException ignored) { /* 身份头 userId 非数字：按匿名处理（下游再判权限） */ }
        if (request.getUserContext() != null) {
            validateDatasetContext(request.getUserContext(), authorization, uid);
            return Result.success(chartDataService.getChartData(request, uid, request.getUserContext()));
        }
        return Result.success(chartDataService.getChartData(request, uid));
    }
    private Long requireTokenUserId(String authorization) {
        Claims claims = requireClaims(authorization);
        Long tokenUserId = jwtService.getUserId(claims);
        if (tokenUserId == null) {
            throw new com.aidemo.common.exception.BusinessException(401, "无效身份令牌");
        }
        return tokenUserId;
    }
    private void validateDatasetContext(DatasetUserContext context, String authorization, Long headerUserId) {
        Claims claims = requireClaims(authorization);
        Long tokenUserId = jwtService.getUserId(claims);
        Object claimDeptIds = claims.get("deptIds");
        Long claimDeptId;
        try {
            claimDeptId = Long.valueOf(String.valueOf(claims.get("deptId")));
        } catch (RuntimeException e) {
            throw new com.aidemo.common.exception.BusinessException(403, "数据集上下文令牌缺少部门信息");
        }
        // by [GLM] CHB S1067：主体一致性与部门一致性拆两个判定，单表达式运算符 ≤3
        if (!isSubjectConsistent(claims, tokenUserId, headerUserId, context)
                || !isDeptConsistent(claims, claimDeptId, claimDeptIds, context)) {
            throw new com.aidemo.common.exception.BusinessException(403, "数据集上下文令牌校验失败");
        }
    }

    /** 令牌主体一致性：contextType / userId（令牌 vs 请求 vs header）/ username */
    private static boolean isSubjectConsistent(Claims claims, Long tokenUserId, Long headerUserId,
                                               DatasetUserContext context) {
        return "BI_DATASET_CONTEXT".equals(claims.get("contextType"))
                && java.util.Objects.equals(tokenUserId, context.getUserId())
                && java.util.Objects.equals(tokenUserId, headerUserId)
                && java.util.Objects.equals(claims.get("username"), context.getUsername());
    }

    /** 令牌部门一致性：deptId 相等且 deptIds 列表完全一致 */
    private static boolean isDeptConsistent(Claims claims, Long claimDeptId, Object claimDeptIds,
                                            DatasetUserContext context) {
        if (!java.util.Objects.equals(claimDeptId, context.getDeptId())) {
            return false;
        }
        if (!(claimDeptIds instanceof java.util.List<?> tokenDeptIds)) {
            return false;
        }
        return tokenDeptIds.stream().map(String::valueOf).toList().equals(context.getDeptIds());
    }
    private Claims requireClaims(String authorization) {
        if (authorization == null || !authorization.startsWith("Bearer ")) {
            throw new com.aidemo.common.exception.BusinessException(401, "缺少身份令牌");
        }
        Claims claims = jwtService.validateToken(authorization.substring(7));
        if (claims == null) {
            throw new com.aidemo.common.exception.BusinessException(401, "身份令牌无效或已过期");
        }
        return claims;
    }
}
