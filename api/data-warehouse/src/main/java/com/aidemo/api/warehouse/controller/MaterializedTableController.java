// by [GLM] CHB
// by [GLM] CHB URL去ID：GET /config/detail（id）翻转为 POST + body IdSo；
// /config/list 无 ID 类参数保持 GET（契约豁免）
package com.aidemo.api.warehouse.controller;
import com.aidemo.common.annotation.OperationLog;
import com.aidemo.common.result.Result;
import com.aidemo.api.warehouse.entity.DwMaterializedTable;
import com.aidemo.api.warehouse.mapper.DwMaterializedTableMapper;
import com.aidemo.api.warehouse.service.impl.MaterializedTableRefreshService;
import com.aidemo.api.warehouse.vo.IdSo;
import com.aidemo.api.warehouse.vo.TableNameSo;
import com.aidemo.common.util.IdUtil;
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
import org.springframework.web.bind.annotation.RestController;
import java.util.List;
import java.util.Map;
@Slf4j
@Tag(name = "物化表管理")
@RestController
@RequestMapping("/api/warehouse/materialized")
@RequiredArgsConstructor
public class MaterializedTableController {
    private final MaterializedTableRefreshService refreshService;
    private final DwMaterializedTableMapper matTableMapper;
    @Operation(summary = "刷新全部物化表")
    @PostMapping("/refresh-all")
    @OperationLog(module = "数据仓库", operation = "刷新", description = "刷新全部物化表")
    public Result<Map<String, String>> refreshAll() {
        log.info("[refreshAll] 刷新全部物化表");
        // 异步：全部表串行全量刷新需数分钟到数十分钟，同步执行必超网关 300s；
        // 全局 REFRESH_LOCK 保证与定时刷新/单表刷新跨实例互斥
        return Result.success(refreshService.submitRefreshAll());
    }
    @Operation(summary = "刷新单张物化表")
    @PostMapping("/refresh")
    @OperationLog(module = "数据仓库", operation = "刷新", description = "刷新单张物化表")
    public Result<String> refreshOne(@RequestBody TableNameSo so) {
        log.info("[refreshOne] 刷新物化表, tableName={}", so.getTableName());
        // 异步：大表全量刷新 10-20 分钟，同步执行必超网关 300s；完成后列表行数/时间自动更新
        return Result.success(refreshService.submitRefresh(so.getTableName()));
    }
    // ── 物化表配置 CRUD ──────────────────────────
    /** 查询全部物化表配置。豁免：无 ID 类参数，保持 GET（契约豁免清单） // by [GLM] CHB URL去ID */
    @Operation(summary = "查询全部物化表配置")
    @GetMapping("/config/list")
    @OperationLog(module = "数据仓库", operation = "查询", description = "查询全部物化表配置")
    public Result<List<DwMaterializedTable>> listAll() {
        log.info("[listAll] 查询全部物化表配置");
        return Result.success(matTableMapper.selectAll());
    }
    /** 查询物化表配置详情。// by [GLM] CHB URL去ID：GET id → POST body IdSo */
    @Operation(summary = "查询物化表配置详情")
    @PostMapping("/config/detail")
    @OperationLog(module = "数据仓库", operation = "查询", description = "查询物化表配置详情")
    public Result<DwMaterializedTable> getById(@Valid @RequestBody IdSo so) {
        log.info("[getById] 查询物化表配置详情, id={}", so.getId());
        DwMaterializedTable mt = matTableMapper.selectById(so.getId());
        if (mt == null) {
            return Result.error("物化表配置不存在");
        }
        return Result.success(mt);
    }
    @Operation(summary = "新增物化表配置")
    @PostMapping("/config/add")
    @OperationLog(module = "数据仓库", operation = "新增", description = "新增物化表配置")
    public Result<Long> add(@RequestBody DwMaterializedTable entity) {
        log.info("[add] 新增物化表配置, tableName={}", entity.getTableName());
        if (matTableMapper.selectByTableName(entity.getTableName()) != null) {
            return Result.error("物化表配置已存在：" + entity.getTableName());
        }
        entity.setId(IdUtil.nextId());
        if (entity.getEnabled() == null) {
            entity.setEnabled(1);
        }
        if (entity.getSortOrder() == null) {
            entity.setSortOrder(99);
        }
        if (entity.getRefreshInterval() == null) {
            entity.setRefreshInterval(300);
        }
        refreshService.synchronizeTableSchema(entity.getTableName(), entity.getRefreshSql());
        matTableMapper.insert(entity);
        refreshService.synchronizeDatasetFields(entity.getTableName(), entity.getRefreshSql());
        refreshService.refreshIfDatasetBound(entity.getTableName());
        return Result.success(entity.getId());
    }
    @Operation(summary = "修改物化表配置")
    @PostMapping("/config/update")
    @OperationLog(module = "数据仓库", operation = "修改", description = "修改物化表配置")
    public Result<Void> update(@RequestBody DwMaterializedTable entity) {
        log.info("[update] 修改物化表配置, id={}", entity.getId());
        if (entity.getId() == null) {
            return Result.error("配置 ID 不能为空");
        }
        DwMaterializedTable current = matTableMapper.selectById(entity.getId());
        if (current == null) {
            return Result.error("物化表配置不存在");
        }
        String targetName = entity.getTableName() != null ? entity.getTableName() : current.getTableName();
        String targetSql = entity.getRefreshSql() != null ? entity.getRefreshSql() : current.getRefreshSql();
        boolean schemaInputChanged = entity.getTableName() != null || entity.getRefreshSql() != null;
        if (schemaInputChanged) {
            DwMaterializedTable sameName = matTableMapper.selectByTableName(targetName);
            if (sameName != null && !sameName.getId().equals(entity.getId())) {
                return Result.error("物化表配置已存在：" + targetName);
            }
            refreshService.synchronizeTableSchema(targetName, targetSql);
        }
        matTableMapper.update(entity);
        if (schemaInputChanged) {
            refreshService.synchronizeDatasetFields(targetName, targetSql);
            refreshService.refreshIfDatasetBound(targetName);
        }
        return Result.success();
    }
    @Operation(summary = "删除物化表配置")
    @PostMapping("/config/delete")
    @OperationLog(module = "数据仓库", operation = "删除", description = "删除物化表配置")
    public Result<Void> delete(@Valid @RequestBody IdSo so) {
        log.info("[delete] 删除物化表配置, id={}", so.getId());
        matTableMapper.deleteById(so.getId());
        return Result.success();
    }
}
