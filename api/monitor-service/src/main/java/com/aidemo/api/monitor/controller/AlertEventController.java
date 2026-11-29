//@AI-GEN:2026-10-25 [MOD] by [GLM] CHB（补齐等保操作审计注解）
//@AI-GEN:2026-10-23 [MOD] by [GLM] CHB
//@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
//@AI-GEN:2026-11-11 [FIX] by [GLM] CHB COD-AUTH 服务内按钮二次校验：delete/batchDelete 接 monitor:alert-event:delete
//@AI-GEN:2026-11-11 [FIX] by [GLM] CHB COD-AUTH（种子 1281，fail-closed）
//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID：GET /detail（id）与 /export（ids 为 ID 类参数列表）翻转为 POST + JSON body；
// /page（keyword 等非 ID 筛选）与 /unread（仅 limit）保持 GET（契约豁免清单明列）
//@AI-GEN:2026-11-29 [FIX] by [GLM] CHB ADV-152 Sonar：S103/S1176/S139/S1774/S109/S2325/S2208 行为保持整改
package com.aidemo.api.monitor.controller;

import com.aidemo.api.monitor.dto.AlertEventExportSo;
import com.aidemo.api.monitor.dto.IdRequest;
import com.aidemo.api.monitor.entity.MonitorAlertEvent;
import com.aidemo.api.monitor.entity.MonitorNotificationHistory;
import com.aidemo.api.monitor.service.AlertEventService;
import com.aidemo.api.monitor.service.NotificationHistoryService;
import com.aidemo.api.monitor.support.ButtonPermissionChecker;
import com.aidemo.common.annotation.OperationLog;
import com.aidemo.common.result.PageResult;
import com.aidemo.common.result.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 告警管理接口（需求 5.9 告警管理：列表/详情/删除/批量删除/导出/站内未读）
 */
@Slf4j
@Tag(name = "告警管理", description = "告警事件列表、详情、删除、导出与站内未读通知")
@RestController
@RequestMapping("/api/monitor/alert-event")
@RequiredArgsConstructor
public class AlertEventController {

    //@AI-GEN:2026-11-29 [FIX] by [GLM] CHB ADV-152 Sonar：S109 站内未读默认分页常量化（原内联 20）
    private static final int UNREAD_DEFAULT_LIMIT = 20;

    private final AlertEventService alertEventService;
    private final NotificationHistoryService notificationHistoryService;

    //@AI-GEN:2026-11-11 [FIX] by [GLM] CHB COD-AUTH 服务内按钮二次校验（fail-closed，与网关 /check 同源快照）
    private final ButtonPermissionChecker buttonPermissionChecker;

    /**
     * 分页查询告警事件。豁免：keyword/alertType/alertLevel/siteRead/page 均非 ID 类参数，
     * 保持 GET（契约豁免清单） //@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID
     */
    @Operation(summary = "分页查询")
    @OperationLog(module = "告警管理", operation = "分页查询", description = "分页查询告警事件")
    @GetMapping("/page")
    //@AI-GEN:2026-10-27 [MOD] by [GLM] CHB（X-User-Id：SYSTEM 事件仅管理员可见）
    public Result<PageResult<MonitorAlertEvent>> page(
            @RequestHeader(value = "X-User-Id", required = false) String userIdHeader,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String alertType,
            @RequestParam(required = false) String alertLevel,
            @RequestParam(required = false) Integer siteRead,
            @RequestParam(defaultValue = "1") Integer pageNum,
            @RequestParam(defaultValue = "20") Integer pageSize) {
        //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR（新增 alertLevel 过滤）
        log.info("[page] 分页查询告警事件，keyword={}, alertType={}, alertLevel={}, siteRead={}",
                keyword, alertType, alertLevel, siteRead);
        return Result.success(alertEventService.page(parseUserId(userIdHeader), keyword,
                alertType, alertLevel, siteRead, pageNum, pageSize));
    }

    /**
     * 告警详情（含该事件关联的通知历史）。//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID：GET id → POST body IdRequest（既有 DTO 复用）
     */
    @Operation(summary = "获取详情")
    @OperationLog(module = "告警管理", operation = "查询详情", description = "查询告警事件详情")
    @PostMapping("/detail")
    //@AI-GEN:2026-11-15 [FIX] by [GLM] CHB（P1读鉴权：detail 补操作人透传，SYSTEM 事件可见性校验）
    public Result<Map<String, Object>> getById(
            @RequestHeader(value = "X-User-Id", required = false) String userIdHeader,
                                               @Valid @RequestBody IdRequest request) {
        Long id = request.getId();
        MonitorAlertEvent event = alertEventService.getById(parseUserId(userIdHeader), id);
        List<MonitorNotificationHistory> notifications = notificationHistoryService.listByEventId(id);
        return Result.success(Map.of("event", event, "notifications", notifications));
    }

    /**
     * 删除单条告警记录
     */
    @Operation(summary = "删除告警")
    @OperationLog(module = "告警管理", operation = "删除", description = "删除单条告警事件")
    @PostMapping("/delete")
    //@AI-GEN:2026-10-27 [MOD] by [GLM] CHB（SYSTEM 事件仅管理员可删）
    public Result<Void> delete(@RequestHeader(value = "X-User-Id", required = false) String userIdHeader,
                               @RequestHeader(value = "X-Operator-Id", required = false) String operatorId,
                               @Valid @RequestBody IdRequest request) {
        //@AI-GEN:2026-11-11 [FIX] by [GLM] CHB COD-AUTH 服务内按钮二次校验（种子 1281）
        buttonPermissionChecker.require(operatorId, "monitor:alert-event:delete");
        log.info("[delete] 删除告警事件，id={}", request.getId());
        alertEventService.delete(parseUserId(userIdHeader), request.getId());
        return Result.success();
    }

    /**
     * 批量删除告警记录
     */
    @Operation(summary = "批量删除")
    @OperationLog(module = "告警管理", operation = "批量删除", description = "批量删除告警事件")
    @PostMapping("/batch-delete")
    //@AI-GEN:2026-10-27 [MOD] by [GLM] CHB（SYSTEM 事件仅管理员可删）
    public Result<Void> batchDelete(@RequestHeader(value = "X-User-Id", required = false) String userIdHeader,
                                    @RequestHeader(value = "X-Operator-Id", required = false) String operatorId,
                                    @RequestBody List<Long> ids) {
        //@AI-GEN:2026-11-11 [FIX] by [GLM] CHB COD-AUTH 服务内按钮二次校验（种子 1281）
        buttonPermissionChecker.require(operatorId, "monitor:alert-event:delete");
        log.info("[batchDelete] 批量删除告警事件，count={}", ids == null ? 0 : ids.size());
        alertEventService.batchDelete(parseUserId(userIdHeader), ids);
        return Result.success();
    }

    /**
     * 导出 Excel（勾选 ids 时导出选中，否则按过滤条件导出全部）
     * //@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID：GET ids+筛选 query → POST body AlertEventExportSo（字段名不变）
     */
    @Operation(summary = "导出Excel")
    @OperationLog(module = "告警管理", operation = "导出Excel", description = "导出告警事件Excel文件")
    @PostMapping("/export")
    //@AI-GEN:2026-10-27 [MOD] by [GLM] CHB（非管理员导出不含 SYSTEM 事件）
    public void export(@RequestHeader(value = "X-User-Id", required = false) String userIdHeader,
                       @RequestBody AlertEventExportSo so,
                       HttpServletResponse response) {
        //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR（新增 alertLevel 过滤）
        List<Long> ids = so.getIds();
        String keyword = so.getKeyword();
        String alertLevel = so.getAlertLevel();
        log.info("[export] 导出告警事件，ids={}, keyword={}, alertLevel={}", ids, keyword, alertLevel);
        alertEventService.export(parseUserId(userIdHeader), ids, keyword,
                so.getAlertType(), alertLevel, so.getSiteRead(), response);
    }

    /**
     * 站内未读告警（轮询接口）。豁免：仅 limit（非 ID 类参数），契约豁免清单明列保持 GET //@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID
     */
    @Operation(summary = "站内未读告警")
    @GetMapping("/unread")
    //@AI-GEN:2026-11-13 [FIX] by [GLM] CHB 审计操作名由裸英文 unread 改为业务描述（原值直接进操作/异常日志「操作」列）
    @OperationLog(module = "智能监控告警", operation = "查询未读告警", description = "查询当前用户站内未读告警（轮询）")
    //@AI-GEN:2026-10-27 [MOD] by [GLM] CHB（非管理员轮询不含 SYSTEM 事件，弹窗不再全站广播）
    public Result<List<MonitorAlertEvent>> unread(
            @RequestHeader(value = "X-User-Id", required = false) String userIdHeader,
                                                  @RequestParam(defaultValue = "20") Integer limit) {
        int effectiveLimit;
        if (limit != null) {
            effectiveLimit = limit;
        } else {
            effectiveLimit = UNREAD_DEFAULT_LIMIT;
        }
        return Result.success(alertEventService.listUnread(parseUserId(userIdHeader), effectiveLimit));
    }

    /**
     * 标记单条站内已读
     */
    @Operation(summary = "标记已读")
    @OperationLog(module = "告警中心", operation = "标记已读", description = "标记告警事件已读")
    @PostMapping("/read")
    //@AI-GEN:2026-10-27 [MOD] by [GLM] CHB（SYSTEM 事件仅管理员可操作）
    public Result<Void> markRead(@RequestHeader(value = "X-User-Id", required = false) String userIdHeader,
                                 @Valid @RequestBody IdRequest request) {
        alertEventService.markRead(parseUserId(userIdHeader), request.getId());
        return Result.success();
    }

    /**
     * 全部标记站内已读
     */
    @Operation(summary = "全部标记已读")
    @OperationLog(module = "告警中心", operation = "全部已读", description = "标记全部告警事件已读")
    @PostMapping("/read-all")
    //@AI-GEN:2026-10-27 [MOD] by [GLM] CHB（非管理员的全部已读不碰 SYSTEM 事件）
    public Result<Void> markAllRead(@RequestHeader(value = "X-User-Id", required = false) String userIdHeader) {
        alertEventService.markAllRead(parseUserId(userIdHeader));
        return Result.success();
    }

    /**
     * 网关注入的用户身份头转 Long（缺失/非法返回 null，服务层按非管理员处理）
     */
    //@AI-GEN:2026-10-27 [NEW] by [GLM] CHB
    private static Long parseUserId(String userIdHeader) {
        if (userIdHeader == null || userIdHeader.isBlank()) {
            return null;
        }
        try {
            return Long.parseLong(userIdHeader.trim());
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
