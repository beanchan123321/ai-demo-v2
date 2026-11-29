// by [GLM] ZR
// by [GLM] CHB URL去ID：GET /by-dataset（datasetId）翻转为 POST + body DatasetIdSo；
// GET /open 为外部消费方契约（code+token 自鉴权），按契约豁免保持 GET
// by [GLM] CHB publish 端点补 @Valid（原缺失致 PublishedApiRequest @NotBlank/@Size 全部失效，可发布空名称接口）
package com.aidemo.api.warehouse.controller;
import com.aidemo.api.warehouse.entity.DwPublishedApi;
import com.aidemo.api.warehouse.service.PublishedApiService;
import com.aidemo.api.warehouse.vo.DatasetIdSo;
import com.aidemo.api.warehouse.vo.IdSo;
import com.aidemo.api.warehouse.vo.PublishedApiRequest;
import com.aidemo.api.warehouse.provider.QueryResult;
import com.aidemo.common.annotation.OperationLog;
import com.aidemo.common.exception.BusinessException;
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
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
/**
 * 数据集发布接口：将数据集动态发布为对外 API，支持启用/停用。
 * 开放访问端点为 GET /api/warehouse/open/{code}（网关白名单，token 鉴权）。
 */
@Slf4j
@Tag(name = "数据集发布接口", description = "数据集发布为对外 API 的管理")
@RestController
@RequestMapping("/api/warehouse/publish-api")
@RequiredArgsConstructor
public class PublishedApiController {
    private final PublishedApiService publishedApiService;
    @Operation(summary = "发布数据集为对外 API")
    @OperationLog(module = "数据集管理", operation = "发布接口", description = "发布数据集为对外 API")
    @PostMapping
    public Result<DwPublishedApi> publish(@Valid @RequestBody PublishedApiRequest request,
                                          @RequestHeader(value = "X-Username", required = false) String username) {
        // by [GLM] ZR 补挂 @Valid：此前 description @Size(1000) 在发布路径不生效，超长直接撞 DB 列宽
        log.info("[publish] 发布数据集接口, datasetId={}, name={}", request.getDatasetId(), request.getName());
        return Result.success(publishedApiService.publish(request, username));
    }
    /** 查询数据集已发布的接口。// by [GLM] CHB URL去ID：GET datasetId → POST body DatasetIdSo */
    @Operation(summary = "查询数据集已发布的接口")
    @OperationLog(module = "数据集管理", operation = "查询", description = "查询数据集发布接口")
    @PostMapping("/by-dataset")
    public Result<DwPublishedApi> getByDataset(@Valid @RequestBody DatasetIdSo so) {
        return Result.success(publishedApiService.getByDataset(so.getDatasetId()));
    }
    @Operation(summary = "更新接口（名称/描述/启用停用）")
    @OperationLog(module = "数据集管理", operation = "更新接口", description = "更新发布接口配置")
    @PostMapping("/update")
    public Result<DwPublishedApi> update(@Valid @RequestBody PublishedApiRequest request) {
        if (request.getId() == null) {
            return Result.error("发布接口ID不能为空");
        }
        log.info("[update] 更新发布接口, id={}, status={}", request.getId(), request.getStatus());
        return Result.success(publishedApiService.update(request.getId(), request));
    }
    @Operation(summary = "重新生成访问令牌")
    @OperationLog(module = "数据集管理", operation = "重置令牌", description = "重置发布接口访问令牌")
    @PostMapping("/refresh-token")
    public Result<DwPublishedApi> refreshToken(@Valid @RequestBody IdSo so) {
        return Result.success(publishedApiService.refreshToken(so.getId()));
    }
    @Operation(summary = "删除发布接口")
    @OperationLog(module = "数据集管理", operation = "删除接口", description = "删除发布接口")
    @PostMapping("/delete")
    public Result<Void> delete(@Valid @RequestBody IdSo so) {
        publishedApiService.delete(so.getId());
        return Result.success();
    }
    /**
     * 开放访问端点（免网关 JWT，网关白名单路径）：外部系统携带 token 获取数据集数据。
     * 不加 @OperationLog：匿名外部调用，无 X-User-Id 身份，避免审计脏数据。
     * 豁免（契约豁免清单）：外部消费方按 code+token 契约 GET 接入，不参与 URL 去 ID 翻转。
     * // by [GLM] CHB URL去ID
     */
    @Operation(summary = "开放访问端点")
    @GetMapping("/open")
    public Result<QueryResult> open(@RequestParam("code") String code,
                                    @RequestParam(value = "token", required = false) String token,
                                    @RequestParam(value = "pageNum", required = false) Integer pageNum,
                                    @RequestParam(value = "pageSize", required = false) Integer pageSize) {
        log.info("[open] 开放接口访问, code={}, pageNum={}, pageSize={}", code, pageNum, pageSize);
        return Result.success(publishedApiService.queryOpen(code, token, pageNum, pageSize));
    }
}
