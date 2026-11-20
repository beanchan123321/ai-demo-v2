//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S1068：删除未用注入字段 tokenService（构造参数同步收窄）
//@AI-GEN:2026-10-23 [FIX] by [GLM] CHB
//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB SEC-005：按钮级校验私有实现收敛到共享 ButtonPermissionChecker（判定口径不变）；GET /role/users 读接口收紧保持 role:assign-user 同码
//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID：含 ID 类参数的 GET 全部翻转——detail/baseDetail→POST body IdSo；
// menus/permissions/users 读端点因既有 POST（分配语义）占用同路径，改子路径 /menus/query、/permissions/query、/users/query；
// page 查询对象 SysRoleRequest 含 deptId（ID 类字段）→ POST @RequestBody（类不变，不挂 @Valid 以免触发新增校验分组）
// （api_path /api/admin/role 裸路径前缀匹配覆盖，零种子改动；list 无参数保持 GET 豁免）
//@AI-GEN:2026-11-15 [FIX] by [GLM] CHB 评审缺陷修复：①按钮级校验改传 HttpServletRequest（网关签名口径，COD-AUTH-01）②delete 接入 IdSo.totpCode step-up 双因素（原收而不消费，COD-AUTH-06）③update 禁改内置角色 roleCode、非内置改码需 step-up（COD-AUTH-03）
package com.aidemo.api.admin.controller;

import com.aidemo.common.annotation.OperationLog;
import com.aidemo.api.admin.entity.SysRole;
import com.aidemo.api.admin.service.SysRoleService;
import com.aidemo.api.admin.support.ButtonPermissionChecker;
import com.aidemo.api.admin.support.StepUpTotpGuard;
import com.aidemo.api.admin.vo.IdSo;
import com.aidemo.api.admin.vo.SysRoleDetailVO;
import com.aidemo.api.admin.vo.SysRoleMenuAssignRequest;
import com.aidemo.api.admin.vo.SysRolePermissionAssignRequest;
import com.aidemo.api.admin.vo.SysRoleRequest;
import com.aidemo.api.admin.vo.SysRoleUserAssignRequest;
import com.aidemo.api.admin.vo.SysRoleVO;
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
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 角色控制器
 */
@Slf4j
@RestController
@RequestMapping("/api/admin/role")
@RequiredArgsConstructor
@Tag(name = "角色管理", description = "角色CRUD与权限分配接口")
public class SysRoleController {

    private final SysRoleService sysRoleService;
    /** 【SEC-005】包内共享按钮级校验支撑（原私有实现收敛） */
    private final ButtonPermissionChecker buttonPermissionChecker;
    /** 【SEC-016】高危操作 step-up 双因素鉴别（2026-11-15 起角色删除/改码同口径接入） */
    private final StepUpTotpGuard stepUpTotpGuard;

    /** 分页查询角色列表。//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID：查询对象含 deptId（ID 类字段）→ POST body SysRoleRequest（字段名不变，类不变） */
    @OperationLog(module = "角色管理", operation = "分页查询角色", description = "分页查询角色列表")
    @Operation(summary = "分页查询角色列表")
    @PostMapping("/page")
    public Result<PageResult<SysRoleVO>> page(@RequestBody SysRoleRequest query) {

        log.info("分页查询角色列表, pageNum: {}, pageSize: {}, roleName: {}, deptId: {}",
                query.getPageNum(), query.getPageSize(), query.getRoleName(), query.getDeptId());

        //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR 单位筛选
        PageResult<SysRole> pageResult = sysRoleService.pageRoles(
                query.getPageNum(), query.getPageSize(), query.getRoleName(), query.getDeptId());

        List<SysRoleVO> voRecords = pageResult.getRecords().stream()
                .map(SysRoleVO::fromEntity)
                .collect(Collectors.toList());
        PageResult<SysRoleVO> pageResultVO = PageResult.of(
                voRecords,
                pageResult.getTotal(),
                query.getPageNum(),
                query.getPageSize()
        );

        log.info("分页查询角色列表结果, 共 {} 条", pageResultVO.getTotal());
        return Result.success(pageResultVO);
    }

    /** 查询角色详情（含所属单位与关联数量统计）。//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID：GET id → POST body IdSo */
    @OperationLog(module = "角色管理", operation = "查询角色详情", description = "查询角色详情")
    @Operation(summary = "查询角色详情（含所属单位与关联数量统计）")
    @PostMapping("/detail")
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
    public Result<SysRoleDetailVO> getDetail(@Valid @RequestBody IdSo so) {
        Long id = so.getId();
        log.info("查询角色详情, id: {}", id);
        return Result.success(sysRoleService.getRoleDetail(id));
    }

    /** 查询所有角色列表。豁免：无参数，保持 GET（契约豁免清单） //@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID */
    @OperationLog(module = "角色管理", operation = "查询角色列表", description = "查询所有角色列表")
    @Operation(summary = "查询所有角色列表")
    @GetMapping("/list")
    public Result<List<SysRoleVO>> list() {
        log.info("查询所有角色列表");
        // Controller 不直接注入 Mapper，统一走 Service 2026-10-23 [FIX] by [GLM] CHB
        List<SysRole> list = sysRoleService.listAll();
        List<SysRoleVO> voList = list.stream()
                .map(SysRoleVO::fromEntity)
                .collect(Collectors.toList());
        log.info("查询所有角色列表完成, 共 {} 条", voList.size());
        return Result.success(voList);
    }

    /** 根据 ID 查询角色。//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID：GET id → POST body IdSo */
    @OperationLog(module = "角色管理", operation = "查询角色信息", description = "根据ID查询角色")
    @Operation(summary = "根据ID查询角色")
    @PostMapping("/baseDetail")
    public Result<SysRoleVO> getById(@Valid @RequestBody IdSo so) {
        Long id = so.getId();
        log.info("根据ID查询角色, id: {}", id);
        SysRole role = sysRoleService.getById(id);
        if (role == null) {
            log.warn("角色不存在, id: {}", id);
            return Result.error("角色不存在");
        }
        log.info("查询角色成功, id: {}", id);
        return Result.success(SysRoleVO.fromEntity(role));
    }

    @OperationLog(module = "角色管理", operation = "新增角色", description = "新增角色")
    @Operation(summary = "新增角色")
    @PostMapping
    public Result<Void> save(@Valid @RequestBody SysRoleRequest request, HttpServletRequest httpRequest) {
        //@AI-GEN:2026-11-15 [FIX] by [GLM] CHB 操作人改走网关签名校验口径（COD-AUTH-01）
        requireButtonPermission(httpRequest, "role:add"); //@AI-GEN:2026-10-27 [MOD] by [GLM] ZR 等保越权整改
        log.info("操作: 新增角色, name: {}, roleCode: {}", request.getRoleName(), request.getRoleCode());
        // 检查角色编码是否已存在。
        // 原子性说明（2026-11-15 FIX，保持现状不大改）：本查重与后续 insert 非同一原子操作，
        // 并发新建同码角色存在 TOCTOU 窗口，最终由 sys_role.role_code 唯一索引兜底——撞键时
        // DuplicateKeyException 作为系统错误返回（事务回滚，不会产生半写），不构成提权面。
        SysRole existRole = sysRoleService.getByRoleCode(request.getRoleCode());
        if (existRole != null) {
            log.warn("新增角色失败, 角色编码已存在, roleCode: {}", request.getRoleCode());
            return Result.error("角色编码已存在");
        }
        SysRole role = new SysRole();
        BeanUtils.copyProperties(request, role);
        boolean success = sysRoleService.save(role);
        log.info("新增角色结果: {}, name: {}", success ? "成功" : "失败", request.getRoleName());
        return success ? Result.success() : Result.error("新增失败");
    }

    @OperationLog(module = "角色管理", operation = "修改角色", description = "更新角色")
    @Operation(summary = "更新角色")
    @PostMapping("/update")
    public Result<Void> update(@Valid @RequestBody SysRoleRequest request, HttpServletRequest httpRequest) {
        //@AI-GEN:2026-11-15 [FIX] by [GLM] CHB 操作人改走网关签名校验口径（COD-AUTH-01）
        Long operatorId = requireButtonPermission(httpRequest, "role:edit"); //@AI-GEN:2026-10-27 [MOD] by [GLM] ZR
        Long id = request.getId();
        if (id == null) {
            throw new BusinessException("角色ID不能为空");
        }
        log.info("操作: 更新角色, id: {}, name: {}", id, request.getRoleName());
        // 【2026-11-15 FIX】roleCode 是互斥矩阵与网关 api_path 授权的关联键，改码属提权面（COD-AUTH-03）：
        // ①内置角色（复用 delete 的判定规则）一律禁止修改 roleCode；②非内置角色本次改码需 step-up 双因素
        SysRole existing = sysRoleService.getById(id);
        if (existing == null) {
            throw new BusinessException("角色不存在");
        }
        if (isRoleCodeChanged(existing.getRoleCode(), request.getRoleCode())) {
            if (sysRoleService.isBuiltInRole(id)) {
                log.warn("【COD-AUTH-03】内置角色禁止修改 roleCode: operatorId={}, roleId={}, roleCode={}",
                        operatorId, id, existing.getRoleCode());
                throw new BusinessException(403, "内置角色不允许修改角色编码");
            }
            log.info("【COD-AUTH-03】非内置角色修改 roleCode，执行 step-up 双因素校验: operatorId={}, roleId={}",
                    operatorId, id);
            requireStepUpTotp(operatorId, request.getTotpCode());
        }
        // 更新时排除自身 id 查重 roleCode，防止改码撞唯一键 2026-10-23 [FIX] by [GLM] CHB
        // 原子性说明（2026-11-15 FIX，保持现状不大改）：查重与 update 非原子，并发改码窗口由
        // sys_role.role_code 唯一索引兜底（DuplicateKeyException 回滚，无半写）。
        SysRole existRole = sysRoleService.getByRoleCode(request.getRoleCode());
        if (existRole != null && !existRole.getId().equals(id)) {
            log.warn("更新角色失败, 角色编码已存在, roleCode: {}", request.getRoleCode());
            throw new BusinessException("角色编码已存在");
        }
        SysRole role = new SysRole();
        BeanUtils.copyProperties(request, role);
        role.setId(id);
        boolean success = sysRoleService.updateById(role);
        log.info("更新角色结果: {}, id: {}", success ? "成功" : "失败", id);
        return success ? Result.success() : Result.error("更新失败");
    }

    @OperationLog(module = "角色管理", operation = "删除角色", description = "删除角色")
    @Operation(summary = "删除角色")
    @PostMapping("/delete")
    public Result<Void> delete(@Valid @RequestBody com.aidemo.api.admin.vo.IdSo body, HttpServletRequest httpRequest) {
        //@AI-GEN:2026-11-15 [FIX] by [GLM] CHB 操作人改走网关签名校验口径（COD-AUTH-01）+ totpCode 由收而不消费改为 step-up 实校验（COD-AUTH-06）
        Long operatorId = requireButtonPermission(httpRequest, "role:delete"); //@AI-GEN:2026-10-27 [MOD] by [GLM] ZR
        // 【SEC-016】删除角色属高危操作：已绑定 TOTP 的操作人必须携带有效动态码
        requireStepUpTotp(operatorId, body.getTotpCode());
        Long id = body.getId();
        log.info("操作: 删除角色, id: {}, operatorId: {}", id, operatorId);
        boolean success = sysRoleService.removeById(id);
        log.info("删除角色结果: {}, id: {}", success ? "成功" : "失败", id);
        return success ? Result.success() : Result.error("删除失败");
    }

    /** 【2026-11-15 FIX】roleCode 是否发生实际变更（null/空白按未提供处理，大小写不敏感比对） */
    private boolean isRoleCodeChanged(String existingCode, String newCode) {
        if (newCode == null || newCode.isBlank()) {
            return false;
        }
        return !newCode.trim().equalsIgnoreCase(existingCode == null ? "" : existingCode.trim());
    }

    /**
     * 获取角色的菜单 ID 列表。//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID：原 GET /menus?id= 翻转为
     * POST body {id}；因既有 POST /menus（分配菜单）占用同路径，读端点改子路径 /menus/query，
     * api_path /api/admin/role 裸路径前缀匹配覆盖、零种子改动。
     */
    @OperationLog(module = "角色管理", operation = "查询角色菜单", description = "获取角色的菜单ID列表")
    @Operation(summary = "获取角色的菜单ID列表")
    @PostMapping("/menus/query")
    public Result<List<Long>> getRoleMenus(@Valid @RequestBody IdSo so) {
        Long id = so.getId();
        log.info("获取角色的菜单ID列表, roleId: {}", id);
        List<Long> menuIds = sysRoleService.getRoleMenuIds(id);
        log.info("获取角色的菜单ID列表完成, roleId: {}, 共 {} 个", id, menuIds.size());
        return Result.success(menuIds);
    }

    @OperationLog(module = "角色管理", operation = "分配角色菜单", description = "分配角色菜单")
    @Operation(summary = "分配角色菜单")
    @PostMapping("/menus")
    public Result<Void> assignMenus(@Valid @RequestBody SysRoleMenuAssignRequest body, HttpServletRequest httpRequest) {
        //@AI-GEN:2026-11-15 [FIX] by [GLM] CHB 操作人改走网关签名校验口径（COD-AUTH-01）
        requireButtonPermission(httpRequest, "role:assign-menu"); //@AI-GEN:2026-10-27 [MOD] by [GLM] ZR
        // 使用专用 VO + @Valid 校验，替代裸 Map 接参 2026-10-23 [FIX] by [GLM] CHB
        Long id = body.getRoleId();
        List<Long> menuIds = body.getMenuIds();
        log.info("操作: 分配角色菜单, roleId: {}, menuIds数量: {}", id, menuIds != null ? menuIds.size() : 0);
        sysRoleService.assignMenus(id, menuIds);
        log.info("分配角色菜单完成, roleId: {}", id);
        return Result.success();
    }

    /**
     * 获取角色的权限 ID 列表。//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID：原 GET /permissions?id= 翻转为
     * POST body {id}；因既有 POST /permissions（分配权限）占用同路径，读端点改子路径 /permissions/query。
     */
    @OperationLog(module = "角色管理", operation = "查询角色权限", description = "获取角色的权限ID列表")
    @Operation(summary = "获取角色的权限ID列表")
    @PostMapping("/permissions/query")
    public Result<java.util.List<String>> getRolePermissions(@Valid @RequestBody IdSo so) {
        Long id = so.getId();
        log.info("获取角色的权限ID列表, roleId: {}", id);
        // 字符串化：雪花 ID 超 JS 安全整数，数字回显会精度丢失导致勾选失效 //@AI-GEN:2026-10-16 [MOD] by [GLM] ZR
        java.util.List<String> permissionIds = sysRoleService.getRolePermissionIdsAsStrings(id);
        log.info("获取角色的权限ID列表完成, roleId: {}, 共 {} 个", id, permissionIds.size());
        return Result.success(permissionIds);
    }

    @OperationLog(module = "角色管理", operation = "分配角色权限", description = "分配角色权限")
    @Operation(summary = "分配角色权限")
    @PostMapping("/permissions")
    public Result<Void> assignPermissions(@Valid @RequestBody SysRolePermissionAssignRequest body,
            HttpServletRequest httpRequest) {
        //@AI-GEN:2026-11-15 [FIX] by [GLM] CHB 操作人改走网关签名校验口径（COD-AUTH-01）
        requireButtonPermission(httpRequest, "role:assign-permission"); //@AI-GEN:2026-10-27 [MOD] by [GLM] ZR
        // 使用专用 VO + @Valid 校验，替代裸 Map 接参 2026-10-23 [FIX] by [GLM] CHB
        Long id = body.getRoleId();
        List<Long> permissionIds = body.getPermissionIds();
        log.info("操作: 分配角色权限, roleId: {}, permissionIds数量: {}", id, permissionIds != null ? permissionIds.size() : 0);
        sysRoleService.assignPermissions(id, permissionIds);
        log.info("分配角色权限完成, roleId: {}", id);
        return Result.success();
    }

    /**
     * 获取角色的用户 ID 列表。//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID：原 GET /users?id= 翻转为
     * POST body {id}；因既有 POST /users（分配用户）占用同路径，读端点改子路径 /users/query。
     */
    @OperationLog(module = "角色管理", operation = "查询角色用户", description = "获取角色的用户ID列表")
    @Operation(summary = "获取角色的用户ID列表")
    @PostMapping("/users/query")
    //@AI-GEN:2026-11-11 [FIX] by [GLM] CHB 读接口收紧：合法调用方仅"分配用户"弹窗预填（前端按钮已按 role:assign-user 显隐），
    // 与写侧 POST /users 同码；role:view 持有者无此 UI 流程，不存在误伤
    public Result<List<Long>> getRoleUsers(@Valid @RequestBody IdSo so, HttpServletRequest httpRequest) {
        //@AI-GEN:2026-11-15 [FIX] by [GLM] CHB 操作人改走网关签名校验口径（COD-AUTH-01）
        requireButtonPermission(httpRequest, "role:assign-user");
        Long id = so.getId();
        log.info("获取角色的用户ID列表, roleId: {}", id);
        List<Long> userIds = sysRoleService.getRoleUserIds(id);
        log.info("获取角色的用户ID列表完成, roleId: {}, 共 {} 个", id, userIds.size());
        return Result.success(userIds);
    }

    @OperationLog(module = "角色管理", operation = "分配角色用户", description = "分配角色用户")
    @Operation(summary = "分配角色用户")
    @PostMapping("/users")
    public Result<Void> assignUsers(@Valid @RequestBody SysRoleUserAssignRequest body, HttpServletRequest httpRequest) {
        //@AI-GEN:2026-11-15 [FIX] by [GLM] CHB 操作人改走网关签名校验口径（COD-AUTH-01）
        requireButtonPermission(httpRequest, "role:assign-user"); //@AI-GEN:2026-10-27 [MOD] by [GLM] ZR
        Long id = body.getRoleId();
        List<Long> userIds = body.getUserIds();
        log.info("操作: 分配角色用户, roleId: {}, userIds数量: {}", id, userIds != null ? userIds.size() : 0);
        sysRoleService.assignUsers(id, userIds);
        log.info("分配角色用户完成, roleId: {}", id);
        return Result.success();
    }

    /**
     * 【等保2.0】按钮级权限二次校验 //@AI-GEN:2026-10-27 [NEW] by [GLM] ZR
     * 角色写操作（含 assignUsers/assignPermissions）属垂直提权面，前端 hasPermission 仅展示控制，
     * 必须以操作人身份反查权限编码作访问控制。
     * //@AI-GEN:2026-11-15 [MOD] by [GLM] CHB COD-AUTH-01：入参改 HttpServletRequest，
     * 操作人经 ServletRequestUtil 网关签名校验口径解析（内网直连伪造身份头无法通过）
     */
    private Long requireButtonPermission(HttpServletRequest request, String permCode) {
        //@AI-GEN:2026-11-11 [MOD] by [GLM] CHB SEC-005：私有实现收敛到共享 ButtonPermissionChecker（判定口径不变）
        return buttonPermissionChecker.require(request, permCode);
    }

    /**
     * 【SEC-016】高危操作 step-up 双因素鉴别（2026-11-15 FIX，COD-AUTH-06）：
     * 已绑定 TOTP 的操作人必须携带有效动态码；未绑定放行并告警（渐进式强制）。
     */
    private void requireStepUpTotp(Long operatorId, String totpCode) {
        stepUpTotpGuard.require(operatorId, totpCode);
    }
}
