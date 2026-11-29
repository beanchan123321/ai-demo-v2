// by [GLM] CHB URL去ID：GET /tree 无 ID 类参数，保持 GET（契约豁免清单）
package com.aidemo.api.warehouse.controller;
import com.aidemo.api.warehouse.service.DatasetGroupService;
import com.aidemo.api.warehouse.vo.DatasetGroupRequest;
import com.aidemo.api.warehouse.vo.DatasetGroupVO;
import com.aidemo.api.warehouse.vo.IdSo;
import com.aidemo.common.annotation.OperationLog;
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
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import java.util.List;
@Slf4j
@Tag(name = "数据集分组", description = "分组树 CRUD")
@RestController
@RequestMapping("/api/warehouse/dataset/group")
@RequiredArgsConstructor
public class DatasetGroupController {
    private final DatasetGroupService datasetGroupService;
    @Operation(summary = "获取分组树")
    @OperationLog(module = "数据集分组", operation = "查询", description = "获取数据集分组树")
    @GetMapping("/tree")
    public Result<List<DatasetGroupVO>> tree() {
        log.info("[tree] 获取分组树");
        return Result.success(datasetGroupService.tree());
    }
    @Operation(summary = "创建分组")
    @OperationLog(module = "数据集分组", operation = "新增", description = "新增数据集分组")
    @PostMapping("/save")
    public Result<Void> save(@Valid @RequestBody DatasetGroupRequest request) {
        log.info("[save] 创建分组, name={}", request.getName());
        datasetGroupService.save(request);
        return Result.success();
    }
    @Operation(summary = "编辑分组")
    @OperationLog(module = "数据集分组", operation = "编辑", description = "编辑数据集分组")
    @PostMapping("/update")
    public Result<Void> update(@Valid @RequestBody DatasetGroupRequest request) {
        if (request.getId() == null) {
            throw new com.aidemo.common.exception.BusinessException(400, "分组ID不能为空");
        }
        log.info("[update] 编辑分组, id={}, name={}", request.getId(), request.getName());
        datasetGroupService.update(request.getId(), request);
        return Result.success();
    }
    @Operation(summary = "删除分组")
    @OperationLog(module = "数据集分组", operation = "删除", description = "删除数据集分组")
    @PostMapping("/delete")
    public Result<Void> delete(@Valid @RequestBody IdSo so) {
        log.info("[delete] 删除分组, id={}", so.getId());
        datasetGroupService.delete(so.getId());
        return Result.success();
    }
}
