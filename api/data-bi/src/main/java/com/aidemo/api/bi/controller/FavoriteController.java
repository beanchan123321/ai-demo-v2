// by [GLM] CHB URL去ID：GET /check（targetType+targetId 属 ID 类参数组合）
// 翻转为 POST + JSON body（复用 FavoriteToggleRequest）；/list 仅 header userId + targetType 非 ID 类筛选，保持 GET（契约豁免）
// by [GLM] CHB COD-AUTH 身份口径统一：X-User-Id 由可选改必填（缺失 401）——
// 收藏是按用户隔离的个人数据，匿名/缺身份请求不再放行（原缺省返回空列表或空操作）
package com.aidemo.api.bi.controller;
import com.aidemo.api.bi.entity.BiUserFavorite;
import com.aidemo.api.bi.service.FavoriteService;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.annotation.OperationLog;
import com.aidemo.common.result.Result;
import io.swagger.v3.oas.annotations.Operation;
import jakarta.validation.Valid;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import java.util.List;
/**
 * FavoriteController：REST 控制器。
 */
@Slf4j
@Tag(name = "用户收藏", description = "收藏驾驶舱/数据集")
@RestController
@RequestMapping("/api/bi/favorite")
@RequiredArgsConstructor
public class FavoriteController {
    // by [GLM] CHB Sonar S109：HTTP 状态码字面量提取常量
    private static final int HTTP_UNAUTHORIZED = 401;

    private final FavoriteService favoriteService;
    /** 查询用户收藏列表。豁免：userId 来自网关注入头（非 URL 参数），targetType 非 ID 类筛选，保持 GET（契约豁免清单） // by [GLM] CHB URL去ID */
    /**
    * 对目标数据 执行列出 操作。
     *
    * @param userId 参数。
    * @return 结果。
     */
    @Operation(summary = "查询用户收藏列表")
    @OperationLog(module = "驾驶舱", operation = "查询", description = "查询收藏列表")
    @GetMapping("/list")
    public Result<List<BiUserFavorite>> list(
            @RequestHeader(value = "X-User-Id", required = false) Long userId,
            @RequestParam(required = false) String targetType) {
        requireUserId(userId);
        log.info("[FavoriteController#list] GET /api/bi/favorite/list, userId={}, targetType={}", userId, targetType);
        return Result.success(favoriteService.listByUser(userId, targetType));
    }
    @Operation(summary = "切换收藏状态")
    @OperationLog(module = "驾驶舱", operation = "收藏", description = "切换收藏")
    // by [GLM] CHB COD-FE-01：参数由 query 迁入 body（前端 data 传体走 SM4 加密）。
    /**
    * 对目标数据 执行切换 操作。
     *
    * @param request 参数。
    * @return 结果。
     */
    @PostMapping("/toggle")
    public Result<Long> toggle(
            @Valid @RequestBody com.aidemo.api.bi.vo.FavoriteToggleRequest request,
            @RequestHeader(value = "X-User-Id", required = false) Long userId) {
        requireUserId(userId);
        log.info("[FavoriteController#toggle] POST /api/bi/favorite/toggle, userId={}, targetType={}, targetId={}",
                userId, request.getTargetType(), request.getTargetId());
        Long resultId = favoriteService.toggleFavorite(userId, request.getTargetType(), request.getTargetId());
        return Result.success(resultId);
    }
    /** 检查是否已收藏。// by [GLM] CHB URL去ID：GET targetType+targetId → POST body FavoriteToggleRequest（既有 DTO 复用） */
    /**
    * 对目标数据 执行校验 操作。
     *
    * @param request 参数。
    * @return 结果。
     */
    @Operation(summary = "检查是否已收藏")
    @PostMapping("/check")
    public Result<Boolean> check(
            @Valid @RequestBody com.aidemo.api.bi.vo.FavoriteToggleRequest request,
            @RequestHeader(value = "X-User-Id", required = false) Long userId) {
        requireUserId(userId);
        log.info("[FavoriteController#check] POST /api/bi/favorite/check, userId={}, targetType={}, targetId={}",
                userId, request.getTargetType(), request.getTargetId());
        return Result.success(favoriteService.isFavorite(userId, request.getTargetType(), request.getTargetId()));
    }
    /** 收藏按用户隔离，身份头缺失即 401（原可空，匿名请求静默返回空集） // by [GLM] CHB COD-AUTH */
    private static void requireUserId(Long userId) {
        if (userId == null || userId <= 0) {
            throw new BusinessException(HTTP_UNAUTHORIZED, "未登录或缺少用户身份");
        }
    }
}
