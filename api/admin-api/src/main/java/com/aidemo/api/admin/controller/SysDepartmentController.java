//@AI-GEN:2026-10-23 [FIX] by [GLM] CHB
//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB SEC-005 写接口按钮级二次校验：新增/编辑/删除分别要求 dept:add/edit/delete（PRJ-AZL-01 红线3）
//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID：GET /detail（id）翻转为 POST + body IdSo；
// tree、list（name/status 非 ID）保持 GET（契约豁免）
//@AI-GEN:2026-11-15 [FIX] by [GLM] CHB 按钮级校验改传 HttpServletRequest（网关签名口径 ServletRequestUtil，COD-AUTH-01），不再解析原始 X-User-Id
package com.aidemo.api.admin.controller;

import com.aidemo.api.admin.entity.SysDepartment;
import com.aidemo.api.admin.service.SysDepartmentService;
import com.aidemo.api.admin.support.ButtonPermissionChecker;
import com.aidemo.api.admin.vo.IdSo;
import com.aidemo.api.admin.vo.SysDepartmentRequest;
import com.aidemo.common.annotation.OperationLog;
import com.aidemo.common.result.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * 部门管理控制器
 */
@Slf4j
@RestController
@RequestMapping("/api/admin/dept")
@RequiredArgsConstructor
@Tag(name = "部门管理", description = "部门树形结构管理接口")
public class SysDepartmentController {

    private final SysDepartmentService departmentService;
    /** 【SEC-005】按钮级二次校验（与网关 /check 同源权限快照） */
    private final ButtonPermissionChecker buttonPermissionChecker;

    @Operation(summary = "获取部门树")
    @GetMapping("/tree")
    @OperationLog(module = "部门管理", operation = "获取部门树", description = "获取部门树形结构")
    public Result<List<Map<String, Object>>> getTree() {
        log.info("[getTree] 获取部门树形结构");
        List<Map<String, Object>> tree = departmentService.getDepartmentTree();
        log.info("[getTree] 获取部门树完成, 共 {} 个根节点", tree.size());
        return Result.success(tree);
    }

    @Operation(summary = "获取部门列表")
    @GetMapping("/list")
    @OperationLog(module = "部门管理", operation = "获取部门列表", description = "条件查询部门列表")
    public Result<List<SysDepartment>> list(
            @RequestParam(value = "name", required = false) String name,
            @RequestParam(value = "status", required = false) Integer status) {
        log.info("[list] 获取部门列表, name={}, status={}", name, status);
        List<SysDepartment> list = departmentService.list(name, status);
        log.info("[list] 获取部门列表完成, 共 {} 条", list.size());
        return Result.success(list);
    }

    /** 获取部门详情。//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID：GET id → POST body IdSo */
    @Operation(summary = "获取部门详情")
    @PostMapping("/detail")
    @OperationLog(module = "部门管理", operation = "获取部门详情", description = "根据ID查询部门详情")
    public Result<SysDepartment> getById(@Valid @RequestBody IdSo so) {
        Long id = so.getId();
        log.info("[getById] 获取部门详情, id={}", id);
        SysDepartment dept = departmentService.getById(id);
        if (dept == null) {
            log.warn("[getById] 部门不存在, id={}", id);
            return Result.error("部门不存在");
        }
        log.info("[getById] 查询部门详情成功, id={}", id);
        return Result.success(dept);
    }

    @Operation(summary = "新增部门")
    @PostMapping
    @OperationLog(module = "部门管理", operation = "新增部门", description = "新增部门")
    // 使用请求 VO + @Valid 校验，不再直接接收实体（VO 不含 deleted 等内部字段）
    // 2026-10-23 [FIX] by [GLM] CHB
    public Result<Void> save(@Valid @RequestBody SysDepartmentRequest request, HttpServletRequest httpRequest) {
        //@AI-GEN:2026-11-15 [FIX] by [GLM] CHB 操作人改走网关签名校验口径（COD-AUTH-01）
        buttonPermissionChecker.require(httpRequest, "dept:add"); //@AI-GEN:2026-11-11 [NEW] by [GLM] CHB SEC-005
        log.info("[save] 新增部门, name={}, parentId={}", request.getName(), request.getParentId());
        boolean success = departmentService.save(request);
        log.info("[save] 新增部门结果: {}, name={}", success ? "成功" : "失败", request.getName());
        return success ? Result.success() : Result.error("新增部门失败");
    }

    @Operation(summary = "更新部门")
    @PostMapping("/update")
    @OperationLog(module = "部门管理", operation = "更新部门", description = "更新部门信息")
    // 使用请求 VO + @Valid 校验；Service 层拷贝到实体，deleted 字段不可通过 update 修改
    // 2026-10-23 [FIX] by [GLM] CHB
    public Result<Void> update(@Valid @RequestBody SysDepartmentRequest request, HttpServletRequest httpRequest) {
        //@AI-GEN:2026-11-15 [FIX] by [GLM] CHB 操作人改走网关签名校验口径（COD-AUTH-01）
        buttonPermissionChecker.require(httpRequest, "dept:edit"); //@AI-GEN:2026-11-11 [NEW] by [GLM] CHB SEC-005
        Long id = request.getId();
        if (id == null) {
            throw new com.aidemo.common.exception.BusinessException("部门ID不能为空");
        }
        log.info("[update] 更新部门, id={}", id);
        boolean success = departmentService.updateById(id, request);
        log.info("[update] 更新部门结果: {}, id={}", success ? "成功" : "失败", id);
        return success ? Result.success() : Result.error("更新部门失败");
    }

    @Operation(summary = "删除部门")
    @PostMapping("/delete")
    @OperationLog(module = "部门管理", operation = "删除部门", description = "逻辑删除部门")
    public Result<Void> delete(@Valid @RequestBody com.aidemo.api.admin.vo.IdSo body, HttpServletRequest httpRequest) {
        //@AI-GEN:2026-11-15 [FIX] by [GLM] CHB 操作人改走网关签名校验口径（COD-AUTH-01）
        buttonPermissionChecker.require(httpRequest, "dept:delete"); //@AI-GEN:2026-11-11 [NEW] by [GLM] CHB SEC-005
        Long id = body.getId();
        log.info("[delete] 删除部门, id={}", id);
        boolean success = departmentService.removeById(id);
        log.info("[delete] 删除部门结果: {}, id={}", success ? "成功" : "失败", id);
        return success ? Result.success() : Result.error("删除部门失败");
    }
}
