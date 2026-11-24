// 微应用注册中心接口：分页/启用清单/新增/编辑/逻辑删除/启停
// SEC-005：写接口按 micro:edit 做按钮级二次校验（网关 api_path 只到 /api/admin/micro-app/**）
package com.aidemo.api.admin.controller;

import com.aidemo.api.admin.service.MicroAppService;
import com.aidemo.api.admin.support.ButtonPermissionChecker;
import com.aidemo.api.admin.vo.MicroAppQuery;
import com.aidemo.api.admin.vo.MicroAppRequest;
import com.aidemo.api.admin.vo.MicroAppVO;
import com.aidemo.common.annotation.OperationLog;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.result.PageResult;
import com.aidemo.common.result.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 微应用管理控制器。
 */
@Slf4j
@RestController
@RequestMapping("/api/admin/micro-app")
@RequiredArgsConstructor
@Tag(name = "微应用管理", description = "微应用注册中心分页、启用清单与维护接口")
public class MicroAppController {

    private static final String EDIT_PERMISSION = "micro:edit";

    private final MicroAppService microAppService;
    private final ButtonPermissionChecker buttonPermissionChecker;

    /** 分页查询微应用（keyword 模糊 appCode/appName，status 空串忽略） */
    @OperationLog(module = "微应用管理", operation = "分页查询微应用", description = "分页查询微应用列表")
    @Operation(summary = "分页查询微应用列表")
    @PostMapping("/page")
    public Result<PageResult<MicroAppVO>> page(@RequestBody(required = false) MicroAppQuery query) {
        MicroAppQuery q = query != null ? query : new MicroAppQuery();
        log.info("分页查询微应用, pageNum: {}, pageSize: {}, keyword: {}, status: {}",
                q.getPageNum(), q.getPageSize(), q.getKeyword(), q.getStatus());
        return Result.success(microAppService.page(q));
    }

    /** Shell 启动用启用清单 */
    @OperationLog(module = "微应用管理", operation = "查询启用微应用", description = "查询启用微应用清单")
    @Operation(summary = "查询启用微应用清单")
    @GetMapping("/enabled")
    public Result<List<MicroAppVO>> enabled() {
        return Result.success(microAppService.listEnabled());
    }

    /** 新增微应用，返回新 id（前端不依赖） */
    @OperationLog(module = "微应用管理", operation = "新增微应用", description = "注册微应用")
    @Operation(summary = "新增微应用")
    @PostMapping("/save")
    public Result<Long> save(@RequestBody MicroAppRequest request, HttpServletRequest httpRequest) {
        buttonPermissionChecker.require(httpRequest, EDIT_PERMISSION);
        log.info("操作: 新增微应用, appCode: {}", request != null ? request.getAppCode() : null);
        return Result.success(microAppService.save(request));
    }

    /** 编辑微应用（appCode 不可修改） */
    @OperationLog(module = "微应用管理", operation = "修改微应用", description = "更新微应用")
    @Operation(summary = "更新微应用")
    @PostMapping("/update")
    public Result<Void> update(@RequestBody MicroAppRequest request, HttpServletRequest httpRequest) {
        buttonPermissionChecker.require(httpRequest, EDIT_PERMISSION);
        if (request == null || request.getId() == null) {
            throw new BusinessException("微应用ID不能为空");
        }
        log.info("操作: 更新微应用, id: {}", request.getId());
        microAppService.update(request);
        return Result.success();
    }

    /** 逻辑删除微应用 */
    @OperationLog(module = "微应用管理", operation = "删除微应用", description = "逻辑删除微应用")
    @Operation(summary = "删除微应用（逻辑删）")
    @PostMapping("/delete")
    public Result<Void> delete(@RequestBody MicroAppRequest request, HttpServletRequest httpRequest) {
        buttonPermissionChecker.require(httpRequest, EDIT_PERMISSION);
        if (request == null || request.getId() == null) {
            throw new BusinessException("微应用ID不能为空");
        }
        log.info("操作: 删除微应用, id: {}", request.getId());
        microAppService.delete(request.getId());
        return Result.success();
    }

    /** 启停微应用 */
    @OperationLog(module = "微应用管理", operation = "启停微应用", description = "更新微应用状态")
    @Operation(summary = "更新微应用状态")
    @PostMapping("/status")
    public Result<Void> status(@RequestBody MicroAppRequest request, HttpServletRequest httpRequest) {
        buttonPermissionChecker.require(httpRequest, EDIT_PERMISSION);
        if (request == null || request.getId() == null) {
            throw new BusinessException("微应用ID不能为空");
        }
        log.info("操作: 更新微应用状态, id: {}, status: {}", request.getId(), request.getStatus());
        microAppService.updateStatus(request.getId(), request.getStatus());
        return Result.success();
    }
}
