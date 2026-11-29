//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID：GET /page（查询对象含 id/datasourceId/datasetId 等 ID 类字段）
// 与 GET /detail（id）翻转为 POST + JSON body（page 不挂 @Valid 以免触发新增/编辑的 @NotBlank 校验分组；
// api_path /api/monitor/* 裸路径条目方法无关，零种子改动）
//@AI-GEN:2026-11-29 [FIX] by [GLM] CHB ADV-152 Sonar：S103/S1176/S139/S2208 行为保持整改
package com.aidemo.api.monitor.controller;

import com.aidemo.api.monitor.dto.IdRequest;
import com.aidemo.api.monitor.dto.MonitorRuleRequest;
import com.aidemo.api.monitor.dto.ToggleRequest;
import com.aidemo.api.monitor.entity.MonitorRule;
import com.aidemo.api.monitor.service.MonitorRuleService;
import com.aidemo.api.monitor.service.SchedulerService;
import com.aidemo.api.monitor.support.ButtonPermissionChecker;
import com.aidemo.common.annotation.OperationLog;
import com.aidemo.common.result.PageResult;
import com.aidemo.common.result.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 监控规则管理接口
 */
@Slf4j
@Tag(name = "监控规则管理", description = "智能监控告警规则 CRUD + 触发执行")
@RestController
@RequestMapping("/api/monitor/rule")
@RequiredArgsConstructor
public class MonitorRuleController {
    
    private final MonitorRuleService monitorRuleService;
    private final SchedulerService schedulerService;

    //@AI-GEN:2026-11-11 [FIX] by [GLM] CHB COD-AUTH 服务内按钮二次校验（fail-closed，与网关 /check 同源快照）
    private final ButtonPermissionChecker buttonPermissionChecker;
    
    /**
     * 分页查询监控规则。//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID：GET 查询对象（含 ID 类字段）→ POST body MonitorRuleRequest
     */
    @Operation(summary = "分页查询")
    @OperationLog(module = "监控规则", operation = "分页查询", description = "分页查询监控告警规则")
    @PostMapping("/page")
    public Result<PageResult<MonitorRule>> page(@RequestBody MonitorRuleRequest request) {
        log.info("[page] 分页查询监控规则，keyword={}, pageNum={}, pageSize={}",
                request.getName(), request.getPageNum(), request.getPageSize());
        return Result.success(monitorRuleService.page(request));
    }

    /**
     * 根据 ID 获取详情。//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID：GET id → POST body IdRequest（既有 DTO 复用）
     */
    @Operation(summary = "获取详情")
    @OperationLog(module = "监控规则", operation = "查询详情", description = "查询监控告警规则详情")
    @PostMapping("/detail")
    //@AI-GEN:2026-11-15 [FIX] by [GLM] CHB（P1读鉴权：detail 补按钮二次校验，COD-AUTH）
    public Result<MonitorRule> getById(
            @RequestHeader(value = "X-Operator-Id", required = false) String operatorId,
            @Valid @RequestBody IdRequest request) {
        // 种子 1260
        buttonPermissionChecker.require(operatorId, "monitor:rule:view");
        Long id = request.getId();
        log.info("[getById] 查询监控规则详情，id={}", id);
        return Result.success(monitorRuleService.getById(id));
    }
    
    /**
     * 创建监控规则
     */
    @Operation(summary = "创建规则")
    @OperationLog(module = "监控规则", operation = "新增", description = "新增监控告警规则")
    @PostMapping
    public Result<Void> create(
            @RequestHeader(value = "X-Operator-Id", required = false) String operatorId,
                               @Valid @RequestBody MonitorRuleRequest request) {
        //@AI-GEN:2026-11-11 [FIX] by [GLM] CHB COD-AUTH 服务内按钮二次校验（种子 1261）
        buttonPermissionChecker.require(operatorId, "monitor:rule:add");
        log.info("[create] 创建监控规则，name={}", request.getName());
        monitorRuleService.create(request);
        return Result.success();
    }

    /**
     * 更新监控规则
     */
    @Operation(summary = "更新规则")
    @OperationLog(module = "监控规则", operation = "修改", description = "修改监控告警规则")
    @PostMapping("/update")
    public Result<Void> update(
            @RequestHeader(value = "X-Operator-Id", required = false) String operatorId,
                               @Valid @RequestBody MonitorRuleRequest request) {
        //@AI-GEN:2026-11-11 [FIX] by [GLM] CHB COD-AUTH 服务内按钮二次校验（种子 1262）
        buttonPermissionChecker.require(operatorId, "monitor:rule:edit");
        log.info("[update] 更新监控规则，id={}, name={}", request.getId(), request.getName());
        if (request.getId() == null) {
            return Result.error("规则ID不能为空");
        }
        monitorRuleService.update(request.getId(), request);
        return Result.success();
    }

    /**
     * 删除监控规则
     */
    @Operation(summary = "删除规则")
    @OperationLog(module = "监控规则", operation = "删除", description = "删除监控告警规则")
    @PostMapping("/delete")
    public Result<Void> delete(
            @RequestHeader(value = "X-Operator-Id", required = false) String operatorId,
                               @Valid @RequestBody IdRequest request) {
        //@AI-GEN:2026-11-11 [FIX] by [GLM] CHB COD-AUTH 服务内按钮二次校验（种子 1263）
        buttonPermissionChecker.require(operatorId, "monitor:rule:delete");
        log.info("[delete] 删除监控规则，id={}", request.getId());
        monitorRuleService.delete(request.getId());
        return Result.success();
    }

    /**
     * 启用/禁用规则
     */
    @Operation(summary = "重置通知次数")
    @OperationLog(module = "监控规则", operation = "重置通知次数", description = "重置监控规则通知次数")
    @PostMapping("/reset-notification-count")
    public Result<Void> resetNotificationCount(
            @RequestHeader(value = "X-Operator-Id", required = false) String operatorId,
                                               @Valid @RequestBody IdRequest request) {
        //@AI-GEN:2026-11-11 [FIX] by [GLM] CHB COD-AUTH 服务内按钮二次校验（前端按钮码 monitor:rule:edit）
        buttonPermissionChecker.require(operatorId, "monitor:rule:edit");
        Long id = request.getId();
        monitorRuleService.resetNotificationCount(id);
        return Result.success();
    }

    /**
     * 立即执行规则
     *
     * @param operatorId 操作人 ID（按钮权限校验用，缺省时 fail-closed 拒绝）
     * @param request    规则 ID 请求体
     * @return 执行结果
     */
    @OperationLog(module = "监控规则", operation = "立即执行", description = "立即执行监控告警规则")
    @PostMapping("/execute")
    public Result<Void> executeNow(
            @RequestHeader(value = "X-Operator-Id", required = false) String operatorId,
                                   @Valid @RequestBody IdRequest request) {
        //@AI-GEN:2026-11-11 [FIX] by [GLM] CHB COD-AUTH 服务内按钮二次校验（zz-add-button-permissions-20261028）
        buttonPermissionChecker.require(operatorId, "monitor:rule:execute");
        Long id = request.getId();
        schedulerService.executeNow(id);
        return Result.success();
    }

    /**
     * 启用/禁用规则
     *
     * @param operatorId 操作人 ID（按钮权限校验用，缺省时 fail-closed 拒绝）
     * @param request    规则 ID 与启停状态请求体
     * @return 切换结果
     */
    @OperationLog(module = "监控规则", operation = "启用/禁用", description = "切换监控规则状态")
    @PostMapping("/toggle")
    public Result<Void> toggleEnabled(
            @RequestHeader(value = "X-Operator-Id", required = false) String operatorId,
                                      @Valid @RequestBody ToggleRequest request) {
        //@AI-GEN:2026-11-11 [FIX] by [GLM] CHB COD-AUTH 服务内按钮二次校验（种子 1264）
        buttonPermissionChecker.require(operatorId, "monitor:rule:toggle");
        Long id = request.getId();
        Boolean enabled = request.getEnabled();
        log.info("[toggleEnabled] 切换规则状态，id={}, enabled={}", id, enabled);
        monitorRuleService.toggleEnabled(id, enabled);
        return Result.success();
    }
}
