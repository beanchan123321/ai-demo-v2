//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S1144：删除未用私有方法 parseUserId
//@AI-GEN:2026-10-23 [FIX] by [GLM] CHB
//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB SEC-005：按钮级校验私有实现收敛到共享 ButtonPermissionChecker（判定口径不变）
//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID：GET /detail（id）翻转为 POST + body IdSo；
// tree/current/list 无 ID 类参数保持 GET（契约豁免；api_path /api/admin/* 裸路径，零种子改动）
//@AI-GEN:2026-11-15 [FIX] by [GLM] CHB 评审缺陷修复：①按钮级校验改传 HttpServletRequest（网关签名口径，COD-AUTH-01）②delete 接入 IdSo.totpCode step-up 双因素（原收而不消费，COD-AUTH-06）
package com.aidemo.api.admin.controller;

import com.aidemo.common.annotation.OperationLog;
import com.aidemo.api.admin.entity.SysMenu;
import com.aidemo.api.admin.service.SysMenuService;
import com.aidemo.api.admin.support.ButtonPermissionChecker;
import com.aidemo.api.admin.support.StepUpTotpGuard;
import com.aidemo.api.admin.vo.IdSo;
import com.aidemo.api.admin.vo.SysMenuRequest;
import com.aidemo.api.admin.vo.SysMenuVO;
import com.aidemo.common.result.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.BeanUtils;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 菜单控制器
 */
@Slf4j
@RestController
@RequestMapping("/api/admin/menu")
@RequiredArgsConstructor
@Tag(name = "菜单管理", description = "菜单树形结构CRUD接口")
public class SysMenuController {

    private final SysMenuService sysMenuService;
    /** 【SEC-005】包内共享按钮级校验支撑（原私有实现收敛） */
    private final ButtonPermissionChecker buttonPermissionChecker;
    /** 【SEC-016】高危操作 step-up 双因素鉴别（2026-11-15 起菜单删除同口径接入） */
    private final StepUpTotpGuard stepUpTotpGuard;

    @OperationLog(module = "菜单管理", operation = "查询菜单树", description = "查询菜单树形结构")
    @Operation(summary = "查询菜单树形结构")
    @GetMapping("/tree")
    public Result<List<SysMenuVO>> tree() {
        log.info("查询菜单树形结构");
        List<SysMenu> menuTree = sysMenuService.getMenuTree();
        List<SysMenuVO> voTree = convertMenuTree(menuTree);
        log.info("查询菜单树形结构完成, 共 {} 条", voTree.size());
        return Result.success(voTree);
    }

    @Operation(summary = "查询当前用户菜单树")
    @GetMapping("/current")
    public Result<List<SysMenuVO>> current() {
        log.info("查询当前用户菜单树");
        List<SysMenu> menuTree = sysMenuService.getCurrentUserMenuTree();
        List<SysMenuVO> voTree = convertMenuTree(menuTree);
        log.info("查询当前用户菜单树完成, 共 {} 条", voTree.size());
        return Result.success(voTree);
    }

    @OperationLog(module = "菜单管理", operation = "查询用户菜单", description = "查询所有菜单列表")
    @Operation(summary = "查询所有菜单列表")
    @GetMapping("/list")
    public Result<List<SysMenuVO>> list() {
        log.info("查询所有菜单列表");
        // Controller 不直接注入 Mapper，统一走 Service 2026-10-23 [FIX] by [GLM] CHB
        List<SysMenu> list = sysMenuService.listAll();
        List<SysMenuVO> voList = list.stream()
                .map(SysMenuVO::fromEntity)
                .collect(Collectors.toList());
        log.info("查询所有菜单列表完成, 共 {} 条", voList.size());
        return Result.success(voList);
    }

    /** 根据 ID 查询菜单。//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID：GET id → POST body IdSo */
    @OperationLog(module = "菜单管理", operation = "查询菜单详情", description = "根据ID查询菜单")
    @Operation(summary = "根据ID查询菜单")
    @PostMapping("/detail")
    public Result<SysMenuVO> getById(@Valid @RequestBody IdSo so) {
        Long id = so.getId();
        log.info("根据ID查询菜单, id: {}", id);
        SysMenu menu = sysMenuService.getById(id);
        if (menu == null) {
            log.warn("菜单不存在, id: {}", id);
            return Result.error("菜单不存在");
        }
        log.info("查询菜单成功, id: {}", id);
        return Result.success(SysMenuVO.fromEntity(menu));
    }

    /**
     * 递归转换菜单树为VO树
     */
    private List<SysMenuVO> convertMenuTree(List<SysMenu> menuList) {
        if (menuList == null) {
            return new ArrayList<>();
        }
        return menuList.stream()
                .map(menu -> {
                    SysMenuVO vo = SysMenuVO.fromEntity(menu);
                    if (menu.getChildren() != null && !menu.getChildren().isEmpty()) {
                        vo.setChildren(convertMenuTree(menu.getChildren()));
                    }
                    return vo;
                })
                .collect(Collectors.toList());
    }

    @OperationLog(module = "菜单管理", operation = "新增菜单", description = "新增菜单")
    @Operation(summary = "新增菜单")
    @PostMapping
    public Result<Void> save(@Valid @RequestBody SysMenuRequest request, HttpServletRequest httpRequest) {
        //@AI-GEN:2026-11-02 [FIX] by [GLM] ZR 等保越权整改：菜单写接口补按钮级权限二次校验（原缺失，TC-0036 同源）
        //@AI-GEN:2026-11-15 [FIX] by [GLM] CHB 操作人改走网关签名校验口径（COD-AUTH-01）
        requireButtonPermission(httpRequest, "menu:add");
        log.info("操作: 新增菜单, name: {}, parentId: {}", request.getMenuName(), request.getParentId());
        SysMenu menu = new SysMenu();
        BeanUtils.copyProperties(request, menu);
        boolean success = sysMenuService.save(menu);
        log.info("新增菜单结果: {}, name: {}", success ? "成功" : "失败", request.getMenuName());
        return success ? Result.success() : Result.error("新增失败");
    }

    @OperationLog(module = "菜单管理", operation = "修改菜单", description = "更新菜单")
    @Operation(summary = "更新菜单")
    @PostMapping("/update")
    public Result<Void> update(@Valid @RequestBody SysMenuRequest request, HttpServletRequest httpRequest) {
        //@AI-GEN:2026-11-02 [FIX] by [GLM] ZR 等保越权整改：补按钮级权限二次校验
        //@AI-GEN:2026-11-15 [FIX] by [GLM] CHB 操作人改走网关签名校验口径（COD-AUTH-01）
        requireButtonPermission(httpRequest, "menu:edit");
        Long id = request.getId();
        if (id == null) {
            throw new com.aidemo.common.exception.BusinessException("菜单ID不能为空");
        }
        log.info("操作: 更新菜单, id: {}, name: {}", id, request.getMenuName());
        SysMenu menu = new SysMenu();
        BeanUtils.copyProperties(request, menu);
        menu.setId(id);
        boolean success = sysMenuService.updateById(menu);
        log.info("更新菜单结果: {}, id: {}", success ? "成功" : "失败", id);
        return success ? Result.success() : Result.error("更新失败");
    }

    @OperationLog(module = "菜单管理", operation = "删除菜单", description = "删除菜单")
    @Operation(summary = "删除菜单")
    @PostMapping("/delete")
    public Result<Void> delete(@Valid @RequestBody com.aidemo.api.admin.vo.IdSo body, HttpServletRequest httpRequest) {
        //@AI-GEN:2026-11-02 [FIX] by [GLM] ZR 等保越权整改：补按钮级权限二次校验（TC-0036）
        //@AI-GEN:2026-11-15 [FIX] by [GLM] CHB 操作人改走网关签名校验口径（COD-AUTH-01）+ totpCode 由收而不消费改为 step-up 实校验（COD-AUTH-06）
        Long operatorId = requireButtonPermission(httpRequest, "menu:delete");
        // 【SEC-016】删除菜单属高危操作：已绑定 TOTP 的操作人必须携带有效动态码
        requireStepUpTotp(operatorId, body.getTotpCode());
        Long id = body.getId();
        log.info("操作: 删除菜单, id: {}, operatorId: {}", id, operatorId);
        // 检查是否有子菜单
        long childCount = sysMenuService.countByParentId(id);
        if (childCount > 0) {
            log.warn("删除菜单失败, 存在子菜单, id: {}, childCount: {}", id, childCount);
            return Result.error("请先删除子菜单");
        }
        boolean success = sysMenuService.removeById(id);
        log.info("删除菜单结果: {}, id: {}", success ? "成功" : "失败", id);
        return success ? Result.success() : Result.error("删除失败");
    }

    /**
     * 【等保2.0】按钮级权限后端二次校验：网关仅按 api_path 前缀授权，
     * 写操作在此按 permCode 精确拦截（与 SysUserController 同模式）。
     * //@AI-GEN:2026-11-02 [NEW] by [GLM] ZR
     * //@AI-GEN:2026-11-11 [MOD] by [GLM] CHB SEC-005：实现收敛到共享 ButtonPermissionChecker
     * //@AI-GEN:2026-11-15 [MOD] by [GLM] CHB COD-AUTH-01：入参改 HttpServletRequest，操作人经 ServletRequestUtil 网关签名校验口径解析
     */
    private Long requireButtonPermission(HttpServletRequest request, String permCode) {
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
