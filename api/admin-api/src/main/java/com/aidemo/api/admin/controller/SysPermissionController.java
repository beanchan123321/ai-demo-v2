//@AI-GEN:2026-11-13 [MOD] by [GLM] CHB 审计操作名规范化：@OperationLog.operation 去英文裸名，统一中文业务描述
//@AI-GEN:2026-10-23 [FIX] by [GLM] CHB
//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB SEC-005 写接口按钮级二次校验：新增/编辑/删除分别要求 permission:add/edit/delete（网关 api_path 前缀授权不足以约束写操作，PRJ-AZL-01 红线3）
//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID：page（查询对象含 menuId）、menu（menuId）、detail（id）
// 翻转为 POST + JSON body；list（permType 非 ID）保持 GET（契约豁免）
//@AI-GEN:2026-11-15 [FIX] by [GLM] CHB 按钮级校验改传 HttpServletRequest（网关签名口径 ServletRequestUtil，COD-AUTH-01），不再解析原始 X-User-Id
package com.aidemo.api.admin.controller;

import com.aidemo.common.annotation.OperationLog;
import com.aidemo.api.admin.entity.SysPermission;
import com.aidemo.api.admin.service.SysPermissionService;
import com.aidemo.api.admin.support.ButtonPermissionChecker;
import com.aidemo.api.admin.vo.IdSo;
import com.aidemo.api.admin.vo.MenuIdSo;
import com.aidemo.api.admin.vo.SysPermissionRequest;
import com.aidemo.api.admin.vo.SysPermissionVO;
import com.aidemo.common.result.PageResult;
import com.aidemo.common.result.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.stream.Collectors;

/**
 * 权限控制器
 */
@Slf4j
@RestController
@RequestMapping("/api/admin/permission")
@RequiredArgsConstructor
@Tag(name = "权限管理", description = "权限CRUD接口")
public class SysPermissionController {

    private final SysPermissionService sysPermissionService;
    /** 【SEC-005】按钮级二次校验（与网关 /check 同源权限快照） */
    private final ButtonPermissionChecker buttonPermissionChecker;

    /** 分页查询权限列表。//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID：查询对象含 menuId → POST body SysPermissionRequest（字段名不变，类不变） */
    @OperationLog(module = "权限管理", operation = "分页查询权限", description = "分页查询权限列表")
    @Operation(summary = "分页查询权限列表")
    @PostMapping("/page")
    public Result<PageResult<SysPermissionVO>> page(@RequestBody SysPermissionRequest query) {
        log.info("[page] 分页查询权限列表, pageNum={}, pageSize={}, permType={}, menuId={}",
                query.getPageNum(), query.getPageSize(), query.getPermType(), query.getMenuId());

        PageResult<SysPermission> pageResult = sysPermissionService.pagePermissions(
                query.getPageNum(), query.getPageSize(),
                query.getPermType(), query.getMenuId());

        List<SysPermissionVO> voRecords = pageResult.getRecords().stream()
                .map(SysPermissionVO::fromEntity)
                .collect(Collectors.toList());
        PageResult<SysPermissionVO> pageResultVO = PageResult.of(
                voRecords,
                pageResult.getTotal(),
                query.getPageNum(),
                query.getPageSize()
        );

        log.info("分页查询权限列表结果, 共 {} 条", pageResultVO.getTotal());
        return Result.success(pageResultVO);
    }

    @OperationLog(module = "权限管理", operation = "查询权限列表", description = "查询所有权限列表")
    @Operation(summary = "查询所有权限列表")
    @GetMapping("/list")
    public Result<List<SysPermissionVO>> list(@RequestParam(required = false) Integer permType) {
        log.info("查询所有权限列表, permType: {}", permType);
        List<SysPermission> list;
        if (permType != null) {
            list = sysPermissionService.getByPermType(permType);
        } else {
            // Controller 不直接注入 Mapper，统一走 Service 2026-10-23 [FIX] by [GLM] CHB
            list = sysPermissionService.listAll();
        }
        List<SysPermissionVO> voList = list.stream()
                .map(SysPermissionVO::fromEntity)
                .collect(Collectors.toList());
        log.info("查询所有权限列表完成, 共 {} 条", voList.size());
        return Result.success(voList);
    }

    /** 根据菜单 ID 查询权限列表。//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID：GET menuId → POST body MenuIdSo */
    @OperationLog(module = "权限管理", operation = "按菜单查询权限", description = "根据菜单ID查询权限列表")
    @Operation(summary = "根据菜单ID查询权限列表")
    @PostMapping("/menu")
    public Result<List<SysPermissionVO>> getByMenuId(@Valid @RequestBody MenuIdSo so) {
        Long menuId = so.getMenuId();
        log.info("根据菜单ID查询权限列表, menuId: {}", menuId);
        List<SysPermission> list = sysPermissionService.getByMenuId(menuId);
        List<SysPermissionVO> voList = list.stream()
                .map(SysPermissionVO::fromEntity)
                .collect(Collectors.toList());
        log.info("根据菜单ID查询权限列表完成, menuId: {}, 共 {} 个", menuId, voList.size());
        return Result.success(voList);
    }

    /** 根据 ID 查询权限。//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID：GET id → POST body IdSo */
    @OperationLog(module = "权限管理", operation = "查询权限详情", description = "根据ID查询权限")
    @Operation(summary = "根据ID查询权限")
    @PostMapping("/detail")
    public Result<SysPermissionVO> getById(@Valid @RequestBody IdSo so) {
        Long id = so.getId();
        log.info("根据ID查询权限, id: {}", id);
        SysPermission permission = sysPermissionService.getById(id);
        if (permission == null) {
            log.warn("权限不存在, id: {}", id);
            return Result.error("权限不存在");
        }
        log.info("查询权限成功, id: {}", id);
        return Result.success(SysPermissionVO.fromEntity(permission));
    }

    @OperationLog(module = "权限管理", operation = "新增权限", description = "新增权限")
    @Operation(summary = "新增权限")
    @PostMapping
    public Result<Void> save(@Valid @RequestBody SysPermissionRequest request, HttpServletRequest httpRequest) {
        //@AI-GEN:2026-11-15 [FIX] by [GLM] CHB 操作人改走网关签名校验口径（COD-AUTH-01）
        buttonPermissionChecker.require(httpRequest, "permission:add"); //@AI-GEN:2026-11-11 [NEW] by [GLM] CHB SEC-005
        log.info("操作: 新增权限, name: {}, permType: {}, menuId: {}", request.getPermName(), request.getPermType(), request.getMenuId());
        SysPermission permission = new SysPermission();
        BeanUtils.copyProperties(request, permission);
        boolean success = sysPermissionService.save(permission);
        log.info("新增权限结果: {}, name: {}", success ? "成功" : "失败", request.getPermName());
        return success ? Result.success() : Result.error("新增失败");
    }

    @OperationLog(module = "权限管理", operation = "修改权限", description = "更新权限")
    @Operation(summary = "更新权限")
    @PostMapping("/update")
    public Result<Void> update(@Valid @RequestBody SysPermissionRequest request, HttpServletRequest httpRequest) {
        //@AI-GEN:2026-11-15 [FIX] by [GLM] CHB 操作人改走网关签名校验口径（COD-AUTH-01）
        buttonPermissionChecker.require(httpRequest, "permission:edit"); //@AI-GEN:2026-11-11 [NEW] by [GLM] CHB SEC-005
        Long id = request.getId();
        if (id == null) {
            throw new com.aidemo.common.exception.BusinessException("权限ID不能为空");
        }
        log.info("操作: 更新权限, id: {}, name: {}", id, request.getPermName());
        SysPermission permission = new SysPermission();
        BeanUtils.copyProperties(request, permission);
        permission.setId(id);
        boolean success = sysPermissionService.updateById(permission);
        log.info("更新权限结果: {}, id: {}", success ? "成功" : "失败", id);
        return success ? Result.success() : Result.error("更新失败");
    }

    @OperationLog(module = "权限管理", operation = "删除权限", description = "删除权限")
    @Operation(summary = "删除权限")
    @PostMapping("/delete")
    public Result<Void> delete(@Valid @RequestBody com.aidemo.api.admin.vo.IdSo body, HttpServletRequest httpRequest) {
        //@AI-GEN:2026-11-15 [FIX] by [GLM] CHB 操作人改走网关签名校验口径（COD-AUTH-01）
        buttonPermissionChecker.require(httpRequest, "permission:delete"); //@AI-GEN:2026-11-11 [NEW] by [GLM] CHB SEC-005
        Long id = body.getId();
        log.info("操作: 删除权限, id: {}", id);
        boolean success = sysPermissionService.removeById(id);
        log.info("删除权限结果: {}, id: {}", success ? "成功" : "失败", id);
        return success ? Result.success() : Result.error("删除失败");
    }
}
