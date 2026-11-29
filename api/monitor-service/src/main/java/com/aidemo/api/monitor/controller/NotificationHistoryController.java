//@AI-GEN:2026-11-11 [FIX] by [GLM] CHB 通知历史展示层 PII 脱敏（PRJ-PII-04）：page/detail 两处响应的
//  recipient 统一走 PiiMask（手机号 138****1234、邮箱 z***@example.com，中文姓名/用户名不动）；
//  仅改出参，库内明文不动（NotificationRetryService 重发依赖明文）
//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID：GET /page（ruleId 属 ID 类筛选）与 /detail（id）
// 翻转为 POST + JSON body（api_path /api/monitor/* 裸路径，零种子改动）
//@AI-GEN:2026-11-29 [FIX] by [GLM] CHB ADV-152 Sonar：S2208 显式 import / S1176 方法 Javadoc / S139 注释移独立行 / S103 长行拆分
package com.aidemo.api.monitor.controller;

import com.aidemo.api.monitor.dto.IdRequest;
import com.aidemo.api.monitor.dto.NotificationHistoryPageQuery;
import com.aidemo.api.monitor.entity.MonitorNotificationHistory;
import com.aidemo.api.monitor.service.NotificationHistoryService;
import com.aidemo.api.monitor.support.ButtonPermissionChecker;
import com.aidemo.api.monitor.support.PiiMask;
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
 * 通知历史记录接口
 */
@Slf4j
@Tag(name = "通知历史记录", description = "告警通知发送历史查看")
@RestController
@RequestMapping("/api/monitor/history")
@RequiredArgsConstructor
public class NotificationHistoryController {

    private final NotificationHistoryService notificationHistoryService;

    //@AI-GEN:2026-11-11 [FIX] by [GLM] CHB COD-AUTH 服务内按钮二次校验（fail-closed，与网关 /check 同源快照）
    private final ButtonPermissionChecker buttonPermissionChecker;

    /**
     * 分页查询通知历史（recipient 出参按 PiiMask 掩码）
     *
     * @param operatorId 操作人 ID（按钮二次校验）
     * @param query      分页与过滤条件
     * @return 分页结果（recipient 已脱敏）
     */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR（新增 ruleName 模糊查询，前端规则名称筛选此前不生效）
    //@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID：GET ruleId 等筛选 → POST body NotificationHistoryPageQuery
    @Operation(summary = "分页查询")
    @OperationLog(module = "通知历史", operation = "分页查询", description = "分页查询通知发送历史")
    @PostMapping("/page")
    public Result<PageResult<MonitorNotificationHistory>> page(
            @RequestHeader(value = "X-Operator-Id", required = false) String operatorId,
            @RequestBody NotificationHistoryPageQuery query) {
        //@AI-GEN:2026-11-15 [FIX] by [GLM] CHB（P1读鉴权：page 补按钮二次校验，与 detail 同码，COD-AUTH）
        buttonPermissionChecker.require(operatorId, "monitor:history:view"); // 种子 1271，与 detail 同码

        Long ruleId = query.getRuleId();
        String ruleName = query.getRuleName();
        String channelType = query.getChannelType();
        String sendStatus = query.getSendStatus();
        log.info("[page] 分页查询通知历史，ruleId={}, ruleName={}, channelType={}, status={}",
                ruleId, ruleName, channelType, sendStatus);

        PageResult<MonitorNotificationHistory> result =
                notificationHistoryService.page(ruleId, ruleName, channelType, sendStatus,
                        query.getPageNum(), query.getPageSize());
        //@AI-GEN:2026-11-11 [FIX] by [GLM] CHB PRJ-PII-04：分页出参 recipient 掩码（与 detail 同口径）
        if (result.getRecords() != null) {
            result.getRecords().forEach(h -> h.setRecipient(PiiMask.maskRecipient(h.getRecipient())));
        }
        return Result.success(result);
    }

    /**
     * 根据 ID 获取详情（recipient 含接收人手机号/邮箱，按既有查看码收紧；出参按 PiiMask 脱敏）
     *
     * @param operatorId 操作人 ID（按钮二次校验）
     * @param request    详情请求体（仅 id）
     * @return 历史记录详情（recipient 已脱敏）；不存在时 data 为 null
     */
    //@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID：GET id → POST body IdRequest（既有 DTO 复用）
    @Operation(summary = "获取详情")
    @OperationLog(module = "通知历史", operation = "查询详情", description = "查询通知发送历史详情")
    @PostMapping("/detail")
    public Result<MonitorNotificationHistory> getById(
            @RequestHeader(value = "X-Operator-Id", required = false) String operatorId,
            @Valid @RequestBody IdRequest request) {
        //@AI-GEN:2026-11-11 [FIX] by [GLM] CHB COD-AUTH 服务内按钮二次校验（种子 1271）
        buttonPermissionChecker.require(operatorId, "monitor:history:view");
        Long id = request.getId();
        log.info("[getById] 查询通知历史详情，id={}", id);
        MonitorNotificationHistory history = notificationHistoryService.getById(id);
        //@AI-GEN:2026-11-11 [FIX] by [GLM] CHB PRJ-PII-04：详情出参 recipient 掩码（与 page 同口径）
        if (history != null) {
            history.setRecipient(PiiMask.maskRecipient(history.getRecipient()));
        }
        return Result.success(history);
    }
}