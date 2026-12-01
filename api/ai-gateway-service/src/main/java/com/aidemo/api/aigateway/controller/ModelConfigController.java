package com.aidemo.api.aigateway.controller;

import com.aidemo.api.aigateway.dto.ModelConfigReq;
import com.aidemo.api.aigateway.dto.ModelConfigVO;
import com.aidemo.api.aigateway.service.ModelConfigService;
import com.aidemo.common.annotation.OperationLog;
import com.aidemo.common.result.Result;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 动态模型配置管理接口（兼容网关白名单 POST 别名）。
 */
@OperationLog(module = "AI 设置", operation = "模型管理")
@RestController
@RequestMapping("/api/ai-gateway/models")
@RequiredArgsConstructor
public class ModelConfigController {

    private final ModelConfigService modelConfigService;

    @Value("${ai-gateway.default-tenant-id:1}")
    private Long defaultTenantId;

    /**
     * 查询模型配置列表。
     *
     * @param request HTTP 请求（解析租户头）
     * @param modelType 模型类型过滤（可空）
     * @param keyword 关键字过滤（可空）
     * @return 配置列表
     */
    public record ModelListReq(String modelType, String keyword) {}

    @OperationLog(module = "AI 设置", operation = "查询模型列表", description = "按类型与关键字查询动态模型配置列表")
    @PostMapping("/list")
    public Result<List<ModelConfigVO>> listByPost(
            HttpServletRequest request,
            @RequestBody(required = false) ModelListReq req) {
        return Result.success(modelConfigService.list(
                resolveTenantId(request),
                req != null ? req.modelType() : null,
                req != null ? req.keyword() : null));
    }

    @OperationLog(module = "AI 设置", operation = "查询模型列表", description = "按类型与关键字查询动态模型配置列表")
    @GetMapping
    public Result<List<ModelConfigVO>> list(
            HttpServletRequest request,
            @RequestParam(required = false) String modelType,
            @RequestParam(required = false) String keyword) {
        return Result.success(modelConfigService.list(resolveTenantId(request), modelType, keyword));
    }

    /**
     * 查询模型配置详情。
     *
     * @param request HTTP 请求（解析租户头）
     * @param id 配置 ID
     * @return 配置详情
     */
    @OperationLog(module = "AI 设置", operation = "查询模型详情", description = "根据ID查询动态AI模型配置详情")
    @RequestMapping(value = {"/{id}", "/{id}/detail"}, method = {RequestMethod.GET, RequestMethod.POST})
    public Result<ModelConfigVO> getById(HttpServletRequest request, @PathVariable Long id) {
        return Result.success(modelConfigService.getById(resolveTenantId(request), id));
    }

    /**
     * 新增模型配置。
     *
     * @param request HTTP 请求（解析租户头）
     * @param req 请求参数
     * @return 新建配置
     */
    @OperationLog(module = "AI 设置", operation = "新增模型配置", description = "创建动态AI模型配置并加密存储API Key")
    @PostMapping
    public Result<ModelConfigVO> create(HttpServletRequest request, @Valid @RequestBody ModelConfigReq req) {
        return Result.success(modelConfigService.create(resolveTenantId(request), req));
    }

    /**
     * 更新模型配置。
     *
     * @param request HTTP 请求（解析租户头）
     * @param id 配置 ID
     * @param req 请求参数
     * @return 更新后配置
     */
    @OperationLog(module = "AI 设置", operation = "更新模型配置", description = "修改动态AI模型配置与密钥")
    @RequestMapping(value = {"/{id}", "/{id}/update"}, method = {RequestMethod.PUT, RequestMethod.POST})
    public Result<ModelConfigVO> update(HttpServletRequest request,
                                        @PathVariable Long id,
                                        @Valid @RequestBody ModelConfigReq req) {
        return Result.success(modelConfigService.update(resolveTenantId(request), id, req));
    }

    /**
     * 启用/停用模型配置。
     *
     * @param request HTTP 请求（解析租户头）
     * @param id 配置 ID
     * @param body 请求体（含 isEnabled）
     * @return 空结果
     */
    @OperationLog(module = "AI 设置", operation = "启停模型配置", description = "切换动态AI模型配置启用或停用状态")
    @RequestMapping(value = {"/{id}/status"}, method = {RequestMethod.PUT, RequestMethod.POST})
    public Result<Void> updateStatus(HttpServletRequest request,
                                     @PathVariable Long id,
                                     @RequestBody Map<String, Integer> body) {
        Integer isEnabled = body.get("isEnabled");
        modelConfigService.updateStatus(resolveTenantId(request), id, isEnabled);
        return Result.success(null);
    }

    /**
     * 删除（软删除）模型配置。
     *
     * @param request HTTP 请求（解析租户头）
     * @param id 配置 ID
     * @return 空结果
     */
    @OperationLog(module = "AI 设置", operation = "删除模型配置", description = "逻辑删除动态AI模型配置")
    @RequestMapping(value = {"/{id}", "/{id}/delete"}, method = {RequestMethod.DELETE, RequestMethod.POST})
    public Result<Void> delete(HttpServletRequest request, @PathVariable Long id) {
        modelConfigService.delete(resolveTenantId(request), id);
        return Result.success(null);
    }

    /**
     * 测试模型连通性（不回传任何明文密钥）。
     */
    @OperationLog(module = "AI 设置", operation = "测试模型连通性", description = "校验动态模型配置的远端连通性与响应状态")
    @PostMapping("/{id}/test")
    public Result<Map<String, Object>> testConnection(HttpServletRequest request, @PathVariable Long id) {
        return Result.success(modelConfigService.testConnection(resolveTenantId(request), id));
    }

    private Long resolveTenantId(HttpServletRequest request) {
        String header = request.getHeader("X-Tenant-Id");
        if (StringUtils.hasText(header)) {
            try {
                return Long.parseLong(header.trim());
            } catch (NumberFormatException ignored) {
                return defaultTenantId;
            }
        }
        return defaultTenantId;
    }
}
