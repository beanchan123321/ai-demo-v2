//@AI-GEN:2026-11-13 [MOD] by [GLM] CHB 审计操作名规范化：@OperationLog.operation 去英文裸名，统一中文业务描述
//@AI-GEN:2026-10-25 [MOD] by [GLM] CHB（补齐等保操作审计注解）
//@AI-GEN:2026-10-23 [MOD] by [GLM] CHB
//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID：含 ID 的 GET（operation/{id}、exception/{id}、access/{id}）
// 路径变量一并消除，翻转为 POST .../detail + JSON body IdSo（契约 .deploy26/CONTRACT-URL-DEID.md；
// api_path /api/log 为裸路径条目，方法无关，零种子改动）；
// page/export 查询对象无 ID 类字段保持 GET（契约豁免）
package com.aidemo.api.log.controller;

import com.aidemo.api.log.entity.AccessAuditLog;
import com.aidemo.api.log.entity.OperationExceptionLog;
import com.aidemo.api.log.entity.UserOperationLog;
import com.aidemo.api.log.service.AccessAuditLogService;
import com.aidemo.api.log.service.OperationExceptionLogService;
import com.aidemo.api.log.service.UserOperationLogService;
import com.aidemo.api.log.vo.AccessAuditLogPageQuery;
import com.aidemo.api.log.vo.ExceptionLogPageQuery;
import com.aidemo.api.log.vo.IdSo;
import com.aidemo.api.log.vo.OperationLogPageQuery;
import com.aidemo.common.result.PageResult;
import com.aidemo.common.result.Result;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import com.aidemo.common.annotation.OperationLog;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.IOException;

/**
 * 日志查询 Controller
 * 提供操作日志、异常日志、访问审计日志的分页查询接口
 * 读查询不加 @OperationLog：查日志产生日志会形成自反馈，刷屏审计流水
 */
@Slf4j
@RestController
@RequestMapping("/api/log")
@RequiredArgsConstructor
public class LogController {

    private final UserOperationLogService userOperationLogService;
    private final OperationExceptionLogService operationExceptionLogService;
    private final AccessAuditLogService accessAuditLogService;

    /** 分页查询操作日志。豁免：查询对象 OperationLogPageQuery 无 ID 类字段，保持 GET（契约豁免清单） //@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID */
    @GetMapping("/operation/page")
    //@AI-GEN:2026-11-06 [FIX] by [GLM] CHB - 移除查询接口的 @OperationLog（压测实证自反馈：每次查询都产生审计写入，放大哈希链争抢；与类注释第29行的既有约定一致）
    public Result<PageResult<UserOperationLog>> operationPage(OperationLogPageQuery query) {
        log.debug("[operationPage] 查询操作日志, pageNum={}, pageSize={}, module={}, operatorName={}",
                query.getPageNum(), query.getPageSize(), query.getModule(), query.getOperatorName());
        return Result.success(userOperationLogService.page(query));
    }

    /**
     * 操作日志详情（含 request_params/error_msg 大字段，供详情弹窗）
     * //@AI-GEN:2026-11-07 [NEW] by [GLM] CHB 列表页已去 TEXT 大列，详情按 id 单行取全列
     * //@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID：GET /operation/{id} → POST /operation/detail body {"id":…}
     */
    @PostMapping("/operation/detail")
    public Result<UserOperationLog> operationDetail(@Valid @RequestBody IdSo so) {
        return Result.success(userOperationLogService.getById(so.getId()));
    }

    /**
     * 导出操作日志 Excel（按当前查询条件，单次上限 5 万条）
     * 豁免：查询对象无 ID 类字段，保持 GET（契约豁免清单）
     * //@AI-GEN:2026-10-30 [NEW] by [GLM] ZR
     */
    @GetMapping("/operation/export")
    @OperationLog(module = "日志管理", operation = "导出操作日志", description = "导出操作日志Excel")
    public void operationExport(OperationLogPageQuery query, HttpServletResponse response) throws IOException {
        log.info("[operationExport] 导出操作日志, module={}, operatorName={}, status={}, keyword={}",
                query.getModule(), query.getOperatorName(), query.getStatus(), query.getKeyword());
        userOperationLogService.export(query, response);
    }

    /** 分页查询异常日志。豁免：查询对象 ExceptionLogPageQuery 无 ID 类字段，保持 GET（契约豁免清单） //@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID */
    @GetMapping("/exception/page")
    public Result<PageResult<OperationExceptionLog>> exceptionPage(ExceptionLogPageQuery query) {
        log.debug("[exceptionPage] 查询异常日志, pageNum={}, pageSize={}, module={}, exceptionType={}",
                query.getPageNum(), query.getPageSize(), query.getModule(), query.getExceptionType());
        return Result.success(operationExceptionLogService.page(query));
    }

    /**
     * 异常日志详情（含 stack_trace 等大字段，供详情弹窗）
     * //@AI-GEN:2026-11-07 [NEW] by [GLM] CHB 列表页已去 TEXT/LONGTEXT 大列
     * //@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID：GET /exception/{id} → POST /exception/detail body {"id":…}
     */
    @PostMapping("/exception/detail")
    public Result<OperationExceptionLog> exceptionDetail(@Valid @RequestBody IdSo so) {
        return Result.success(operationExceptionLogService.getById(so.getId()));
    }

    /**
     * 访问审计详情（预留，前端暂无详情弹窗）
     * //@AI-GEN:2026-11-07 [NEW] by [GLM] CHB
     * //@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID：GET /access/{id} → POST /access/detail body {"id":…}
     */
    @PostMapping("/access/detail")
    public Result<AccessAuditLog> accessDetail(@Valid @RequestBody IdSo so) {
        return Result.success(accessAuditLogService.getById(so.getId()));
    }

    /** 分页查询访问审计日志。豁免：查询对象 AccessAuditLogPageQuery 无 ID 类字段，保持 GET（契约豁免清单） //@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID */
    @GetMapping("/access/page")
    public Result<PageResult<AccessAuditLog>> accessPage(AccessAuditLogPageQuery query) {
        log.debug("[accessPage] 查询访问审计日志, pageNum={}, pageSize={}, username={}, accessUri={}",
                query.getPageNum(), query.getPageSize(), query.getUsername(), query.getAccessUri());
        return Result.success(accessAuditLogService.page(query));
    }
}
