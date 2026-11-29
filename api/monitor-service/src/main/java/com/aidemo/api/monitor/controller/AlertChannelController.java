//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID：GET /page（查询对象含 id 等 ID 类字段）与 GET /detail（id）
// 翻转为 POST + JSON body（page 不挂 @Valid 以免触发新增/编辑的 @NotBlank 校验；
// api_path /api/monitor/* 裸路径条目方法无关，零种子改动）
//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S5411：toggle 入参 Boolean 判空解包（语义不变）
//@AI-GEN:2026-11-29 [FIX] by [GLM] CHB ADV-152 Sonar：S103/S1176/S139/S1774/S2208 行为保持整改
package com.aidemo.api.monitor.controller;

import com.aidemo.api.monitor.dto.ChannelConfigDTO;
import com.aidemo.api.monitor.dto.IdRequest;
import com.aidemo.api.monitor.dto.ToggleRequest;
import com.aidemo.api.monitor.entity.NotificationChannel;
import com.aidemo.api.monitor.service.NotificationChannelService;
import com.aidemo.api.monitor.support.ButtonPermissionChecker;
import com.aidemo.common.annotation.OperationLog;
import com.aidemo.common.result.PageResult;
import com.aidemo.common.result.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 通知渠道管理接口
 */
@Slf4j
@Tag(name = "通知渠道管理", description = "短信/邮箱/钉钉/企微等通知渠道配置")
@RestController
@RequestMapping("/api/monitor/channel")
@RequiredArgsConstructor
public class AlertChannelController {

    private final NotificationChannelService notificationChannelService;

    //@AI-GEN:2026-11-11 [FIX] by [GLM] CHB COD-AUTH 服务内按钮二次校验（fail-closed，与网关 /check 同源快照）
    private final ButtonPermissionChecker buttonPermissionChecker;

    /**
     * 分页查询渠道列表。//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID：GET 查询对象（含 ID 类字段）→ POST body ChannelConfigDTO
     */
    @Operation(summary = "分页查询")
    @OperationLog(module = "通知渠道", operation = "分页查询", description = "分页查询通知渠道")
    @PostMapping("/page")
    public Result<PageResult<NotificationChannel>> page(@RequestBody ChannelConfigDTO request) {
        log.info("[page] 分页查询通知渠道，type={}, channelRole={}", request.getType(), request.getChannelRole());
        return Result.success(notificationChannelService.page(request));
    }

    /**
     * 获取渠道详情（config 含 webhook/收件人等敏感配置，按既有查看码收紧）
     * //@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID：GET id → POST body IdRequest（既有 DTO 复用）
     */
    @Operation(summary = "获取详情")
    @OperationLog(module = "通知渠道", operation = "查询详情", description = "查询通知渠道详情")
    @PostMapping("/detail")
    public Result<NotificationChannel> getById(
            @RequestHeader(value = "X-Operator-Id", required = false) String operatorId,
                                               @Valid @RequestBody IdRequest request) {
        //@AI-GEN:2026-11-11 [FIX] by [GLM] CHB COD-AUTH 服务内按钮二次校验（种子 1266）
        buttonPermissionChecker.require(operatorId, "monitor:channel:view");
        Long id = request.getId();
        log.info("[getById] 查询通知渠道详情，id={}", id);
        return Result.success(notificationChannelService.getById(id));
    }

    /**
     * 创建通知渠道
     */
    @Operation(summary = "创建渠道")
    @OperationLog(module = "通知渠道", operation = "新增", description = "新增通知渠道配置")
    @PostMapping
    public Result<Void> create(
            @RequestHeader(value = "X-Operator-Id", required = false) String operatorId,
                               @Valid @RequestBody ChannelConfigDTO request) {
        //@AI-GEN:2026-11-11 [FIX] by [GLM] CHB COD-AUTH 服务内按钮二次校验（种子 1267）
        buttonPermissionChecker.require(operatorId, "monitor:channel:add");
        log.info("[create] 创建通知渠道，name={}, type={}", request.getName(), request.getType());
        notificationChannelService.create(request);
        return Result.success();
    }

    /**
     * 更新通知渠道
     */
    @Operation(summary = "更新渠道")
    @OperationLog(module = "通知渠道", operation = "修改", description = "修改通知渠道配置")
    @PostMapping("/update")
    public Result<Void> update(
            @RequestHeader(value = "X-Operator-Id", required = false) String operatorId,
                               @Valid @RequestBody ChannelConfigDTO request) {
        //@AI-GEN:2026-11-11 [FIX] by [GLM] CHB COD-AUTH 服务内按钮二次校验（种子 1268）
        buttonPermissionChecker.require(operatorId, "monitor:channel:edit");
        log.info("[update] 更新通知渠道，id={}, name={}", request.getId(), request.getName());
        if (request.getId() == null) {
            return Result.error("渠道ID不能为空");
        }
        notificationChannelService.update(request.getId(), request);
        return Result.success();
    }

    /**
     * 删除通知渠道
     */
    @Operation(summary = "删除渠道")
    @OperationLog(module = "通知渠道", operation = "删除", description = "删除通知渠道配置")
    @PostMapping("/delete")
    public Result<Void> delete(
            @RequestHeader(value = "X-Operator-Id", required = false) String operatorId,
                               @Valid @RequestBody IdRequest request) {
        //@AI-GEN:2026-11-11 [FIX] by [GLM] CHB COD-AUTH 服务内按钮二次校验（种子 1269）
        buttonPermissionChecker.require(operatorId, "monitor:channel:delete");
        log.info("[delete] 删除通知渠道，id={}", request.getId());
        notificationChannelService.delete(request.getId());
        return Result.success();
    }

    /**
     * 测试渠道连接
     */
    @Operation(summary = "测试连接")
    @OperationLog(module = "通知渠道", operation = "测试连接", description = "测试通知渠道连通性")
    @PostMapping("/test")
    public Result<String> testConnection(@RequestHeader(value = "X-Operator-Id", required = false) String operatorId,
                                         @Valid @RequestBody IdRequest request) {
        //@AI-GEN:2026-11-11 [FIX] by [GLM] CHB COD-AUTH 服务内按钮二次校验（种子 1270）
        buttonPermissionChecker.require(operatorId, "monitor:channel:test");
        Long id = request.getId();
        log.info("[testConnection] 测试通道连接，id={}", id);
        String result = notificationChannelService.testConnection(id);
        return Result.success(result);
    }

    /**
     * 启用/禁用渠道（前端列表开关调用）
     */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR（前端 el-switch 调用的 toggle 接口此前后端缺失，操作必然失败）
    @Operation(summary = "启用/禁用渠道")
    @OperationLog(module = "通知渠道", operation = "启停", description = "启用或禁用通知渠道")
    @PostMapping("/toggle")
    public Result<Void> toggle(
            @RequestHeader(value = "X-Operator-Id", required = false) String operatorId,
                               @Valid @RequestBody ToggleRequest request) {
        //@AI-GEN:2026-11-11 [FIX] by [GLM] CHB COD-AUTH 服务内按钮二次校验（zz-add-button-permissions-20261028）
        buttonPermissionChecker.require(operatorId, "monitor:channel:toggle");
        Long id = request.getId();
        //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S5411：Boolean 判空解包（@NotNull 已拦 null，TRUE.equals 等价且免拆箱 NPE 面）
        Integer enabled;
        if (Boolean.TRUE.equals(request.getEnabled())) {
            enabled = 1;
        } else {
            enabled = 0;
        }
        log.info("[toggle] 启停通知渠道，id={}, enabled={}", id, enabled);
        notificationChannelService.toggle(id, enabled);
        return Result.success();
    }
}
