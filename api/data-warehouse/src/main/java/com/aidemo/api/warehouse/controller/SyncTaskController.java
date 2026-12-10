// by [GLM] CHB
// by [GLM] CHB URL去ID：含 ID 类参数的 GET（detail/status/restart-all-cdc/status）
// 翻转为 POST + JSON body；/list（keyword/pageNum/pageSize）无 ID 类参数保持 GET（契约豁免）
package com.aidemo.api.warehouse.controller;
import com.aidemo.common.annotation.OperationLog;
import com.aidemo.common.result.PageResult;
import com.aidemo.common.result.Result;
import com.aidemo.api.warehouse.service.SyncTaskService;
import com.aidemo.api.warehouse.vo.CdcRestartBatchSo;
import com.aidemo.api.warehouse.vo.IdSo;
import com.aidemo.api.warehouse.vo.SyncTaskRequest;
import com.aidemo.api.warehouse.vo.SyncTaskVO;
import com.aidemo.api.warehouse.vo.CdcRestartBatchVO;
import com.aidemo.api.warehouse.vo.SourceColumnsQuerySo;
import com.aidemo.api.warehouse.vo.SourceColumnsResponseVO;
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
@Slf4j
@Tag(name = "数据同步管理")
@RestController
@RequestMapping("/api/warehouse/sync")
@RequiredArgsConstructor
public class SyncTaskController {
    private final SyncTaskService syncTaskService;
    /** 分页查询同步任务。豁免：keyword/pageNum/pageSize 均非 ID 类参数，保持 GET（契约豁免清单） // by [GLM] CHB URL去ID */
    @Operation(summary = "分页查询同步任务")
    @GetMapping("/list")
    @OperationLog(module = "数据同步", operation = "查询", description = "分页查询同步任务")
    public Result<PageResult<SyncTaskVO>> list(
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "10") int pageSize) {
        log.info("[list] 分页查询同步任务, keyword={}, page={}/{}", keyword, pageNum, pageSize);
        return Result.success(syncTaskService.page(keyword, pageNum, pageSize));
    }
    /** 同步任务详情。// by [GLM] CHB URL去ID：GET id → POST body IdSo */
    @Operation(summary = "同步任务详情")
    @PostMapping("/detail")
    public Result<SyncTaskVO> getById(@Valid @RequestBody IdSo so) {
        log.info("[getById] 查询同步任务详情, id={}", so.getId());
        return Result.success(syncTaskService.getById(so.getId()));
    }
    @Operation(summary = "创建同步任务")
    @PostMapping("/create")
    @OperationLog(module = "数据同步", operation = "新增", description = "创建同步任务")
    public Result<Long> create(@Valid @RequestBody SyncTaskRequest request) {
        log.info("[create] 创建同步任务, name={}", request.getName());
        return Result.success(syncTaskService.create(request, 1L));
    }
    @Operation(summary = "修改同步任务")
    @PostMapping("/update")
    @OperationLog(module = "数据同步", operation = "修改", description = "修改同步任务")
    public Result<Void> update(@Valid @RequestBody SyncTaskRequest request) {
        if (request.getId() == null) {
            throw new com.aidemo.common.exception.BusinessException(400, "同步任务ID不能为空");
        }
        log.info("[update] 修改同步任务, id={}, name={}", request.getId(), request.getName());
        syncTaskService.update(request.getId(), request);
        return Result.success();
    }
    @Operation(summary = "启动同步")
    @PostMapping("/start")
    @OperationLog(module = "数据同步", operation = "启动", description = "启动同步任务")
    public Result<Void> start(@Valid @RequestBody IdSo so) {
        log.info("[start] 启动同步任务, id={}", so.getId());
        syncTaskService.start(so.getId());
        return Result.success();
    }
    @Operation(summary = "停止同步")
    @PostMapping("/stop")
    @OperationLog(module = "数据同步", operation = "停止", description = "停止同步任务")
    public Result<Void> stop(@Valid @RequestBody IdSo so) {
        log.info("[stop] 停止同步任务, id={}", so.getId());
        syncTaskService.stop(so.getId());
        return Result.success();
    }
    @Operation(summary = "删除同步任务")
    @PostMapping("/delete")
    @OperationLog(module = "数据同步", operation = "删除", description = "删除同步任务")
    public Result<Void> delete(@Valid @RequestBody IdSo so) {
        log.info("[delete] 删除同步任务, id={}", so.getId());
        syncTaskService.delete(so.getId());
        return Result.success();
    }
    @Operation(summary = "提交 CDC 批量重启任务", description = "立即返回批次 ID，使用批次状态接口查询进度")
    @PostMapping("/restart-all-cdc")
    @OperationLog(module = "数据同步", operation = "重启全部", description = "提交所有 CDC 同步任务重启批次")
    public Result<CdcRestartBatchVO> restartAllCdc() {
        log.info("[restartAllCdc] 提交 CDC 批量重启批次");
        return Result.success(syncTaskService.submitRestartAllCdcTasks());
    }
    /** 查询 CDC 批量重启进度。// by [GLM] CHB URL去ID：GET batchId → POST body CdcRestartBatchSo */
    @Operation(summary = "查询 CDC 批量重启进度")
    @PostMapping("/restart-all-cdc/status")
    public Result<CdcRestartBatchVO> restartAllCdcStatus(@Valid @RequestBody CdcRestartBatchSo so) {
        return Result.success(syncTaskService.getCdcRestartBatch(so.getBatchId()));
    }
    /** 查询同步任务实时状态。// by [GLM] CHB URL去ID：GET id → POST body IdSo */
    @Operation(summary = "查询同步任务实时状态", description = "返回同步进度、行数、错误信息")
    @PostMapping("/status")
    public Result<SyncTaskVO> status(@Valid @RequestBody IdSo so) {
        log.info("[status] 查询同步任务状态, id={}", so.getId());
        return Result.success(syncTaskService.getById(so.getId()));
    }

    @Operation(summary = "查询源表字段元数据与敏感分级建议")
    @PostMapping("/source-columns")
    public Result<SourceColumnsResponseVO> sourceColumns(@Valid @RequestBody SourceColumnsQuerySo so) {
        log.info("[sourceColumns] 查询源表字段元数据, datasourceId={}, table={}", so.getDatasourceId(), so.getTableName());
        return Result.success(syncTaskService.getSourceColumns(so));
    }
}
