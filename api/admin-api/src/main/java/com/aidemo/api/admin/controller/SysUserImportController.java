//@AI-GEN:2026-10-13 [NEW] by [GLM] ZR
//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB SEC-005 批量导入属写操作：接入 user:add 按钮级二次校验（与新增用户同码，PRJ-AZL-01 红线3）
//@AI-GEN:2026-11-15 [FIX] by [GLM] CHB 按钮级校验改传 HttpServletRequest（网关签名口径 ServletRequestUtil，COD-AUTH-01），不再解析原始 X-User-Id
package com.aidemo.api.admin.controller;

import com.aidemo.api.admin.service.SysUserImportService;
import com.aidemo.api.admin.support.ButtonPermissionChecker;
import com.aidemo.api.admin.vo.SysUserImportResultVO;
import com.aidemo.common.annotation.OperationLog;
import com.aidemo.common.result.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/**
 * 用户批量导入：Excel 模板下载 + 批量导入。
 */
@Slf4j
@Tag(name = "用户批量导入", description = "Excel 模板下载与批量导入")
@RestController
@RequestMapping("/api/admin/user/import")
@RequiredArgsConstructor
public class SysUserImportController {

    private final SysUserImportService sysUserImportService;
    /** 【SEC-005】按钮级二次校验（与网关 /check 同源权限快照） */
    private final ButtonPermissionChecker buttonPermissionChecker;

    @Operation(summary = "下载导入模板")
    @GetMapping("/template")
    public byte[] template(HttpServletResponse response) {
        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        response.setHeader("Content-Disposition", "attachment;filename=" +
                URLEncoder.encode("用户导入模板.xlsx", StandardCharsets.UTF_8).replace("+", "%20"));
        return sysUserImportService.generateTemplate();
    }

    @Operation(summary = "批量导入用户")
    @OperationLog(module = "用户管理", operation = "批量导入", description = "Excel 批量导入用户")
    @PostMapping
    public Result<SysUserImportResultVO> importUsers(@RequestParam("file") MultipartFile file,
                                                     @RequestHeader(value = "X-Username", required = false) String username,
                                                     HttpServletRequest request) {
        //@AI-GEN:2026-11-15 [FIX] by [GLM] CHB 操作人改走网关签名校验口径（COD-AUTH-01）
        buttonPermissionChecker.require(request, "user:add"); //@AI-GEN:2026-11-11 [NEW] by [GLM] CHB SEC-005（导入=批量新增用户，与 user:add 同码）
        log.info("[importUsers] 用户批量导入, file={}, operator={}", file.getOriginalFilename(), username);
        return Result.success(sysUserImportService.importUsers(file, username));
    }
}
