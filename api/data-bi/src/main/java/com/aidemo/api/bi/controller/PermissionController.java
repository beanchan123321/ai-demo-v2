//@AI-GEN:2026-11-11 [FIX] by [GLM] CHB 行/字段权限配置补归属（等保遗留 #3）：
// save/delete 四个写端点取网关注入操作人（X-Operator-Name 兜底 X-Username）下传服务层——
// 新增记录 create_by、更新/删除前做归属校验；头由网关剥离重写，客户端无法伪造。
//@AI-GEN:2026-11-15 [FIX] by [GLM] CHB COD-AUTH 读路径 IDOR 收口：/row/list、/field/list 下传 operator，
// 服务层按 create_by=operator 隔离回传（历史 NULL 行 fail-closed 隐藏）
//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID：GET /row/list、/field/list（datasetId）翻转为 POST + JSON body
package com.aidemo.api.bi.controller;

import com.aidemo.api.bi.entity.BiFieldPermission;
import com.aidemo.api.bi.entity.BiRowPermission;
import com.aidemo.api.bi.service.PermissionService;
import com.aidemo.api.bi.vo.DatasetIdSo;
import com.aidemo.api.bi.vo.IdSo;
import com.aidemo.common.annotation.OperationLog;
import com.aidemo.common.result.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Slf4j
@Tag(name = "数据权限", description = "行级权限和字段权限管理")
@RestController
@RequestMapping("/api/bi/permission")
@RequiredArgsConstructor
public class PermissionController {

    private final PermissionService permissionService;

    /** 查询行级权限列表。//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID：GET datasetId → POST body DatasetIdSo */
    @Operation(summary = "查询行级权限列表")
    @OperationLog(module = "数据分析", operation = "查询", description = "查询行级权限")
    //@AI-GEN:2026-11-15 [FIX] by [GLM] CHB COD-AUTH：读路径按创建者隔离，operator 下传服务层过滤 create_by
    @PostMapping("/row/list")
    public Result<List<BiRowPermission>> listRowPermissions(@Valid @RequestBody DatasetIdSo so,
                                                            @RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
                                                            @RequestHeader(value = "X-Username", required = false) String username) {
        log.info("[PermissionController#listRowPermissions] POST /api/bi/permission/row/list, datasetId={}", so.getDatasetId());
        return Result.success(permissionService.listRowPermissions(so.getDatasetId(), operator(operatorName, username)));
    }

    @Operation(summary = "保存行级权限")
    @OperationLog(module = "数据分析", operation = "保存", description = "保存行级权限")
    @PostMapping("/row/save")
    public Result<Long> saveRowPermission(@RequestBody BiRowPermission entity,
                                          @RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
                                          @RequestHeader(value = "X-Username", required = false) String username) {
        log.info("[PermissionController#saveRowPermission] POST /api/bi/permission/row/save, dataset={}, target={}#{}",
                entity.getDatasetId(), entity.getTargetType(), entity.getTargetId());
        return Result.success(permissionService.saveRowPermission(entity, operator(operatorName, username)));
    }

    @Operation(summary = "删除行级权限")
    @OperationLog(module = "数据分析", operation = "删除", description = "删除行级权限")
    @PostMapping("/row/delete")
    public Result<Void> deleteRowPermission(@Valid @RequestBody IdSo so,
                                            @RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
                                            @RequestHeader(value = "X-Username", required = false) String username) {
        log.info("[PermissionController#deleteRowPermission] POST /api/bi/permission/row/delete, id={}", so.getId());
        permissionService.deleteRowPermission(so.getId(), operator(operatorName, username));
        return Result.success();
    }

    /** 查询字段权限列表。//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID：GET datasetId → POST body DatasetIdSo */
    @Operation(summary = "查询字段权限列表")
    @OperationLog(module = "数据分析", operation = "查询", description = "查询字段权限列表")
    //@AI-GEN:2026-11-15 [FIX] by [GLM] CHB COD-AUTH：读路径按创建者隔离，operator 下传服务层过滤 create_by
    @PostMapping("/field/list")
    public Result<List<BiFieldPermission>> listFieldPermissions(@Valid @RequestBody DatasetIdSo so,
                                                                @RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
                                                                @RequestHeader(value = "X-Username", required = false) String username) {
        log.info("[PermissionController#listFieldPermissions] POST /api/bi/permission/field/list, datasetId={}", so.getDatasetId());
        return Result.success(permissionService.listFieldPermissions(so.getDatasetId(), operator(operatorName, username)));
    }

    @Operation(summary = "保存字段权限")
    @OperationLog(module = "数据分析", operation = "保存", description = "保存字段权限")
    @PostMapping("/field/save")
    public Result<Long> saveFieldPermission(@RequestBody BiFieldPermission entity,
                                            @RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
                                            @RequestHeader(value = "X-Username", required = false) String username) {
        log.info("[PermissionController#saveFieldPermission] POST /api/bi/permission/field/save, dataset={}, field={}, target={}#{}",
                entity.getDatasetId(), entity.getFieldName(), entity.getTargetType(), entity.getTargetId());
        return Result.success(permissionService.saveFieldPermission(entity, operator(operatorName, username)));
    }

    @Operation(summary = "删除字段权限")
    @OperationLog(module = "数据分析", operation = "删除", description = "删除字段权限")
    @PostMapping("/field/delete")
    public Result<Void> deleteFieldPermission(@Valid @RequestBody IdSo so,
                                              @RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
                                              @RequestHeader(value = "X-Username", required = false) String username) {
        log.info("[PermissionController#deleteFieldPermission] POST /api/bi/permission/field/delete, id={}", so.getId());
        permissionService.deleteFieldPermission(so.getId(), operator(operatorName, username));
        return Result.success();
    }

    /** 取网关注入的操作人名（X-Operator-Name 兜底 X-Username），用于权限配置归属判定与 create_by 记录 //@AI-GEN:2026-11-11 [NEW] by [GLM] CHB */
    private String operator(String operatorName, String username) {
        return operatorName != null && !operatorName.isBlank() ? operatorName : username;
    }
}
