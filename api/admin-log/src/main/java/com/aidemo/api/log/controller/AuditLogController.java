//@AI-GEN:2026-10-23 [NEW] by [GLM] CHB
//@AI-GEN:2026-11-11 [FIX] by [GLM] CHB - SEC-021/SEC-006：移除 page/verify 查询接口的 @OperationLog（对齐 LogController 既有口径：
// 查日志再产生日志会自反馈刷屏审计流水并放大哈希链争抢；改动只影响操作日志主题，不影响访问审计与哈希链本身）
//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID：page（username/action/page/pageSize）与 verify（无参）
// 均无 ID 类参数，保持 GET（契约豁免清单）
package com.aidemo.api.log.controller;

import com.aidemo.api.log.entity.AdminAuditLog;
import com.aidemo.api.log.service.AuditLogService;
import com.aidemo.common.result.PageResult;
import com.aidemo.common.result.Result;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 审计日志 Controller - 防篡改审计日志查询与校验
 * 等保2.0三级：安全审计记录查询与完整性校验
 *
 * <p>读查询不加 @OperationLog（SEC-021/SEC-006 整改）：与本服务 LogController
 * 类注释第 29 行的既有约定一致——对日志查询接口加审计注解会自反馈。
 * verify 的定期巡检由 {@link com.aidemo.api.log.task.AuditChainVerifyTask} 承担。</p>
 */
@Slf4j
@RestController
@RequestMapping("/api/log/audit-logs")
@RequiredArgsConstructor
public class AuditLogController {

    private final AuditLogService auditLogService;

    /**
     * 分页查询审计日志
     */
    @GetMapping
    public Result<PageResult<AdminAuditLog>> page(
            @RequestParam(required = false) String username,
            @RequestParam(required = false) String action,
            @RequestParam(defaultValue = "1") Integer pageNum,
            @RequestParam(defaultValue = "20") Integer pageSize) {
        log.info("[page] 查询审计日志, username={}, action={}, pageNum={}, pageSize={}",
                username, action, pageNum, pageSize);
        return Result.success(auditLogService.page(username, action, pageNum, pageSize));
    }

    /**
     * 【等保2.0】校验审计日志哈希链完整性
     * 用于定期巡检和安全审计，检测是否存在数据篡改
     */
    @GetMapping("/verify")
    public Result<Map<String, Object>> verify() {
        log.info("开始校验审计日志哈希链完整性");
        Map<String, Object> result = auditLogService.verifyChain();
        boolean valid = (boolean) result.get("valid");
        if (valid) {
            return Result.success("审计日志哈希链完整性校验通过", result);
        } else {
            return Result.error(500, "审计日志哈希链完整性校验失败: " + result.get("message"));
        }
    }
}
