//@AI-GEN:2026-11-13 [MOD] by [GLM] CHB 审计操作名规范化：@OperationLog.operation 去英文裸名，统一中文业务描述
//@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
//@AI-GEN:2026-10-23 [FIX] by [GLM] CHB
//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB SEC-005 写接口按钮级二次校验：新增/编辑/删除（含批量删）分别要求 role-group:add/edit/delete（种子权限点 1277-1279，角色 1/6 已授权）
//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID：page（查询对象含 deptId）与 detail（id）翻转为 POST + JSON body；
// list 无参数保持 GET（契约豁免；api_path /api/admin/* 裸路径，零种子改动）
//@AI-GEN:2026-11-15 [FIX] by [GLM] CHB 按钮级校验改传 HttpServletRequest（网关签名口径 ServletRequestUtil，COD-AUTH-01），不再解析原始 X-User-Id
package com.aidemo.api.admin.controller;

import com.aidemo.api.admin.entity.SysRoleGroup;
import com.aidemo.api.admin.service.SysRoleGroupService;
import com.aidemo.api.admin.support.ButtonPermissionChecker;
import com.aidemo.api.admin.vo.IdSo;
import com.aidemo.api.admin.vo.SysRoleGroupDetailVO;
import com.aidemo.api.admin.vo.SysRoleGroupRequest;
import com.aidemo.api.admin.vo.SysRoleGroupVO;
import com.aidemo.common.annotation.OperationLog;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.result.PageResult;
import com.aidemo.common.result.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 角色组控制器
 * 角色组是一组角色的集合：用户可分配角色组，登录时按组内全部角色加载权限
 */
@Slf4j
@RestController
@RequestMapping("/api/admin/role-group")
@RequiredArgsConstructor
@Tag(name = "角色组管理", description = "角色组CRUD与组员维护接口")
public class SysRoleGroupController {

    private final SysRoleGroupService sysRoleGroupService;
    /** 【SEC-005】按钮级二次校验（与网关 /check 同源权限快照） */
    private final ButtonPermissionChecker buttonPermissionChecker;

    /** 分页查询角色组列表。//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID：查询对象含 deptId → POST body SysRoleGroupRequest（字段名不变，类不变） */
    @OperationLog(module = "角色组管理", operation = "分页查询角色组", description = "分页查询角色组列表")
    @Operation(summary = "分页查询角色组列表（关键字+单位筛选）")
    @PostMapping("/page")
    public Result<PageResult<SysRoleGroupVO>> page(@RequestBody SysRoleGroupRequest query) {
        log.info("分页查询角色组列表, pageNum: {}, pageSize: {}, keyword: {}, deptId: {}",
                query.getPageNum(), query.getPageSize(), query.getKeyword(), query.getDeptId());

        PageResult<SysRoleGroup> pageResult = sysRoleGroupService.page(
                query.getPageNum(), query.getPageSize(), query.getKeyword(), query.getDeptId());

        List<SysRoleGroupVO> voRecords = pageResult.getRecords().stream()
                .map(SysRoleGroupVO::fromEntity)
                .collect(Collectors.toList());
        PageResult<SysRoleGroupVO> pageResultVO = PageResult.of(
                voRecords, pageResult.getTotal(), query.getPageNum(), query.getPageSize());

        log.info("分页查询角色组列表结果, 共 {} 条", pageResultVO.getTotal());
        return Result.success(pageResultVO);
    }

    @OperationLog(module = "角色组管理", operation = "查询角色组列表", description = "查询所有角色组列表")
    @Operation(summary = "查询所有角色组列表（下拉选择用）")
    @GetMapping("/list")
    public Result<List<SysRoleGroupVO>> list() {
        List<SysRoleGroupVO> voList = sysRoleGroupService.listAll().stream()
                .map(SysRoleGroupVO::fromEntity)
                .collect(Collectors.toList());
        log.info("查询所有角色组列表完成, 共 {} 条", voList.size());
        return Result.success(voList);
    }

    /** 查询角色组详情（含组内角色及单位、关联用户数）。//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID：GET id → POST body IdSo */
    @OperationLog(module = "角色组管理", operation = "查询角色组详情", description = "查询角色组详情")
    @Operation(summary = "查询角色组详情（含组内角色及单位、关联用户数）")
    @PostMapping("/detail")
    public Result<SysRoleGroupDetailVO> getDetail(@Valid @RequestBody IdSo so) {
        Long id = so.getId();
        log.info("查询角色组详情, id: {}", id);
        return Result.success(sysRoleGroupService.getDetail(id));
    }

    @OperationLog(module = "角色组管理", operation = "新增角色组", description = "新增角色组")
    @Operation(summary = "新增角色组")
    @PostMapping
    // 用 SaveCheck 分组触发 @NotBlank(group=SaveCheck) 的名称必填校验（@Valid 不校验分组注解）
    // 2026-10-23 [FIX] by [GLM] CHB
    public Result<Void> save(@Validated(SysRoleGroupRequest.SaveCheck.class) @RequestBody SysRoleGroupRequest request,
            HttpServletRequest httpRequest) {
        //@AI-GEN:2026-11-15 [FIX] by [GLM] CHB 操作人改走网关签名校验口径（COD-AUTH-01）
        buttonPermissionChecker.require(httpRequest, "role-group:add"); //@AI-GEN:2026-11-11 [NEW] by [GLM] CHB SEC-005
        log.info("操作: 新增角色组, name: {}, roleIds数量: {}",
                request.getGroupName(), request.getRoleIds() != null ? request.getRoleIds().size() : 0);
        SysRoleGroup group = new SysRoleGroup();
        BeanUtils.copyProperties(request, group);
        boolean success = sysRoleGroupService.save(group, request.getRoleIds());
        return success ? Result.success() : Result.error("新增失败");
    }

    @OperationLog(module = "角色组管理", operation = "修改角色组", description = "更新角色组")
    @Operation(summary = "更新角色组（全量覆盖组内角色）")
    @PostMapping("/update")
    // 同 save：SaveCheck 分组校验，否则 groupName 必填约束失效
    // 2026-10-23 [FIX] by [GLM] CHB
    public Result<Void> update(
            @Validated(SysRoleGroupRequest.SaveCheck.class) @RequestBody SysRoleGroupRequest request,
            HttpServletRequest httpRequest) {
        //@AI-GEN:2026-11-15 [FIX] by [GLM] CHB 操作人改走网关签名校验口径（COD-AUTH-01）
        buttonPermissionChecker.require(httpRequest, "role-group:edit"); //@AI-GEN:2026-11-11 [NEW] by [GLM] CHB SEC-005
        Long id = request.getId();
        if (id == null) {
            throw new BusinessException("角色组ID不能为空");
        }
        log.info("操作: 更新角色组, id: {}, name: {}", id, request.getGroupName());
        SysRoleGroup group = new SysRoleGroup();
        BeanUtils.copyProperties(request, group);
        group.setId(id);
        boolean success = sysRoleGroupService.updateById(group, request.getRoleIds());
        return success ? Result.success() : Result.error("更新失败");
    }

    @OperationLog(module = "角色组管理", operation = "删除角色组", description = "删除角色组")
    @Operation(summary = "删除角色组（逻辑删）")
    @PostMapping("/delete")
    public Result<Void> delete(@Valid @RequestBody com.aidemo.api.admin.vo.IdSo body, HttpServletRequest httpRequest) {
        //@AI-GEN:2026-11-15 [FIX] by [GLM] CHB 操作人改走网关签名校验口径（COD-AUTH-01）
        buttonPermissionChecker.require(httpRequest, "role-group:delete"); //@AI-GEN:2026-11-11 [NEW] by [GLM] CHB SEC-005
        Long id = body.getId();
        log.info("操作: 删除角色组, id: {}", id);
        boolean success = sysRoleGroupService.removeById(id);
        return success ? Result.success() : Result.error("删除失败");
    }

    @OperationLog(module = "角色组管理", operation = "批量删除角色组", description = "批量删除角色组")
    @Operation(summary = "批量删除角色组")
    @PostMapping("/batch-delete")
    public Result<Void> batchDelete(@RequestBody Map<String, List<Long>> body, HttpServletRequest httpRequest) {
        //@AI-GEN:2026-11-15 [FIX] by [GLM] CHB 操作人改走网关签名校验口径（COD-AUTH-01）
        buttonPermissionChecker.require(httpRequest, "role-group:delete"); //@AI-GEN:2026-11-11 [NEW] by [GLM] CHB SEC-005（批量删除与单删同码）
        List<Long> ids = body.get("ids");
        if (ids == null || ids.isEmpty()) {
            throw new BusinessException("请选择要删除的角色组");
        }
        log.info("操作: 批量删除角色组, 数量: {}", ids.size());
        boolean success = sysRoleGroupService.removeByIds(ids);
        return success ? Result.success() : Result.error("删除失败");
    }
}
