//@AI-GEN:2026-10-13 [NEW] by [GLM] ZR
//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S1123/S1133：@Deprecated 补 Javadoc @deprecated 标签与移除计划
package com.aidemo.api.warehouse.controller;

import com.aidemo.api.warehouse.service.PublishedApiService;
import com.aidemo.api.warehouse.provider.QueryResult;
import com.aidemo.common.result.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 数据集开放访问端点（对外 API）。
 *
 * <p>路径 /api/warehouse/open/** 在网关白名单中（免 JWT），鉴权由
 * PublishedApiService.queryOpen 按 apiCode + token + 启用状态完成。
 * 匿名外部调用，不记 @OperationLog（无用户身份）。
 *
 * <p>豁免（契约豁免清单）：外部消费方按 code+token 契约 GET 接入（含旧路径 /open/{code}），
 * 不参与 URL 去 ID 翻转。
 * //@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID
 */
@Slf4j
@Tag(name = "数据集开放接口", description = "已发布数据集的对外访问端点")
@RestController
@RequestMapping("/api/warehouse/open")
@RequiredArgsConstructor
public class OpenApiController {

    private final PublishedApiService publishedApiService;

    @Operation(summary = "按令牌获取数据集数据")
    @GetMapping("/open")
    public Result<QueryResult> query(@RequestParam("code") String code,
                                     @RequestParam(value = "token", required = false) String token,
                                     @RequestParam(value = "pageNum", required = false) Integer pageNum,
                                     @RequestParam(value = "pageSize", required = false) Integer pageSize) {
        log.info("[open] 开放接口访问, code={}, pageNum={}, pageSize={}", code, pageNum, pageSize);
        return Result.success(publishedApiService.queryOpen(code, token, pageNum, pageSize));
    }

    /**
     * 兼容旧路径：外部系统已按 /api/warehouse/open/{code} 接入，保留至下一个大版本后移除。
     *
     * @deprecated 旧路径仅为外部系统兼容保留；迁完接入方后在下一个大版本删除本端点。
     */
    @Deprecated
    @Operation(summary = "按令牌获取数据集数据（兼容旧路径）", deprecated = true)
    @GetMapping("/{code}")
    public Result<QueryResult> queryLegacy(@PathVariable String code, // NOSONAR S1133 兼容旧路径端点：javadoc 已注明移除计划（迁完接入方后下一大版本删除），保留至到期
                                           @RequestParam(value = "token", required = false) String token,
                                           @RequestParam(value = "pageNum", required = false) Integer pageNum,
                                           @RequestParam(value = "pageSize", required = false) Integer pageSize) {
        log.info("[open-legacy] 开放接口访问（旧路径）, code={}, pageNum={}, pageSize={}", code, pageNum, pageSize);
        return Result.success(publishedApiService.queryOpen(code, token, pageNum, pageSize));
    }
}
