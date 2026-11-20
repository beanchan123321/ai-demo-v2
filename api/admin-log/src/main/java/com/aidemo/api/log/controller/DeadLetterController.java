//@AI-GEN:2026-11-13 [MOD] by [GLM] CHB 审计操作名规范化：@OperationLog.operation 去英文裸名，统一中文业务描述
//@AI-GEN:2026-11-09 [NEW] by [GLM] CHB（日志死信重放接口：把 log_dead_letter 中"重试耗尽"死信按消费组白名单重投原主题，补录丢失的日志流水；安全依据 COD-GEN-02：重放目标为固定白名单映射，不接受任意 topic 入参）
//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB - N19/SEC：replay 高危操作接入服务内二次校验 DeadLetterReplayPermissionGuard（权限编码或运维白名单，fail-closed 403）
package com.aidemo.api.log.controller;

import com.aidemo.api.log.service.DeadLetterLogService;
import com.aidemo.api.log.support.DeadLetterReplayPermissionGuard;
import com.aidemo.api.log.vo.DeadLetterReplayRequest;
import com.aidemo.api.log.vo.DeadLetterReplayResult;
import com.aidemo.common.annotation.OperationLog;
import com.aidemo.common.result.Result;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 日志死信 Controller
 * 故障恢复后的流水补录入口：把死信表待重放记录重投回原业务主题，
 * 由正常消费链路完成入库（messageId 唯一键幂等，哈希链照常续写）
 */
@Slf4j
@RestController
@RequestMapping("/api/log/dead-letter")
@RequiredArgsConstructor
public class DeadLetterController {

    private final DeadLetterLogService deadLetterLogService;
    private final DeadLetterReplayPermissionGuard replayPermissionGuard;

    /**
     * 重放待重放死信（单次默认 500 条，分批调用直至 returned 条数不足）
     * body 可省略：不传 = 全部待重放（排除 poison）
     *
     * <p>N19 二次校验：重放属高危批量写操作，网关 api_path 放行后再按
     * 权限编码（aidemo.audit.deadletter-replay-perm）或运维白名单
     * （aidemo.audit.deadletter-operators）复核操作人，不满足即 403。</p>
     */
    @PostMapping("/replay")
    @OperationLog(module = "日志管理", operation = "死信重放", description = "重放日志死信补录流水")
    public Result<DeadLetterReplayResult> replay(
            @RequestBody(required = false) DeadLetterReplayRequest request,
            @RequestHeader(value = "X-Operator-Id", required = false) String operatorId,
            @RequestHeader(value = "X-Operator-Name", required = false) String operatorName) {
        replayPermissionGuard.requireReplayAllowed(operatorId, operatorName);
        log.info("[deadLetterReplay] 触发死信重放: operatorId={}, operatorName={}, consumerGroup={}, startTime={}, limit={}",
                operatorId, operatorName,
                request == null ? null : request.getConsumerGroup(),
                request == null ? null : request.getStartTime(),
                request == null ? null : request.getLimit());
        return Result.success(deadLetterLogService.replayPending(request));
    }
}
