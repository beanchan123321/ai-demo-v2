// by [GLM] CHB URL去ID：含 ID 类参数的 GET（detail、usages）翻转为 POST + JSON body；
// /list 无参数保持 GET（契约豁免清单）
// by [GLM] CHB COD-AUTH 读路径 IDOR 收口：/usages 补模板创建者归属校验（COD-GEN-11）
package com.aidemo.api.bi.controller;
import com.aidemo.api.bi.service.TemplateService;
import com.aidemo.api.bi.vo.IdSo;
import com.aidemo.api.bi.vo.PanelVO;
import com.aidemo.api.bi.vo.TemplateApplySo;
import com.aidemo.api.bi.vo.TemplateRequest;
import com.aidemo.api.bi.vo.TemplateUsageVO;
import com.aidemo.api.bi.vo.TemplateVO;
import com.aidemo.common.annotation.OperationLog;
import com.aidemo.common.result.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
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
import org.springframework.web.multipart.MultipartFile;
import java.util.List;
import java.util.Map;
/**
 * TemplateController：REST 控制器。
 */
@Slf4j
@Tag(name = "大屏模板", description = "模板管理与应用")
@RestController
@RequestMapping("/api/bi/template")
@RequiredArgsConstructor
public class TemplateController {
    // by [GLM] CHB Sonar S109：HTTP 状态码字面量提取常量
    private static final int HTTP_BAD_REQUEST = 400;

    private final TemplateService templateService;
    /** 模板列表。豁免：无参数，保持 GET（契约豁免清单） // by [GLM] CHB URL去ID */
    /**
    * 对目标数据 执行列出 操作。
     *
    * @return 结果。
     */
    @Operation(summary = "模板列表")
    @OperationLog(module = "大屏模板", operation = "查询", description = "查询模板列表")
    @GetMapping("/list")
    public Result<List<TemplateVO>> list() {
        log.info("[TemplateController#list] GET /api/bi/template/list");
        return Result.success(templateService.list());
    }
    /** 模板详情。// by [GLM] CHB URL去ID：GET id → POST body IdSo */
    /**
    * 对按ID 执行获取 操作。
     *
    * @return 结果。
     */
    @Operation(summary = "模板详情")
    @OperationLog(module = "大屏模板", operation = "查询", description = "查询模板详情")
    @PostMapping("/detail")
    public Result<TemplateVO> getById(@Valid @RequestBody IdSo so) {
        log.info("[TemplateController#getById] POST /api/bi/template/detail, id={}", so.getId());
        return Result.success(templateService.getById(so.getId()));
    }
    @Operation(summary = "保存模板")
    @OperationLog(module = "大屏模板", operation = "保存", description = "保存大屏模板")
    // by [GLM] CHB 等保遗留 #6：更新分支校验模板归属、新增分支从
    // sourcePanelId 复制前校验源大屏写权限；操作人取网关注入头（X-Operator-Name 兜底 X-Username）。
    /**
    * 对目标数据 执行保存 操作。
     *
    * @param request 参数。
    * @param operatorName 参数。
    * @return 结果。
     */
    @PostMapping("/save")
    public Result<TemplateVO> save(@RequestBody TemplateRequest request,
                                   @RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
                                   @RequestHeader(value = "X-Username", required = false) String username) {
        log.info("[TemplateController#save] POST /api/bi/template/save, name={}", request.getName());
        return Result.success(templateService.save(request, operator(operatorName, username)));
    }
    @Operation(summary = "导入模板压缩包")
    @OperationLog(module = "大屏模板", operation = "导入", description = "导入模板 zip 压缩包")
    @PostMapping("/import")
    // by [GLM] ZR
    /**
    * 对模板 执行导入 操作。
     *
    * @param file 参数。
    * @param category 参数。
    * @return 结果。
     */
    public Result<TemplateVO> importTemplate(@RequestParam("file") MultipartFile file,
            @RequestParam(value = "category", required = false) String category,
            @RequestHeader(value = "X-Operator-Name", required = false) String operatorName) {
        String originalName = null;
        if (file != null) {
            originalName = file.getOriginalFilename();
        }
        log.info("[TemplateController#import] POST /api/bi/template/import, file={}, category={}",
                originalName, category);
        return Result.success(templateService.importFromZip(file, operatorName, category));
    }
    @Operation(summary = "使用模板新建大屏")
    @OperationLog(module = "大屏模板", operation = "使用模板", description = "使用模板创建新大屏并记录使用人")
    @PostMapping("/use")
    // by [GLM] ZR
    /**
    * 处理use模板。
     *
    * @param String 参数。
    * @param body 参数。
    * @param userId 参数。
    * @param username 参数。
    * @return 结果。
     */
    public Result<PanelVO> useTemplate(@RequestBody(required = false) Map<String, String> body,
            @RequestHeader(value = "X-User-Id", required = false) String userId,
            @RequestHeader(value = "X-Username", required = false) String username,
            @RequestHeader(value = "X-Operator-Name", required = false) String operatorName) {
        String templateIdValue = null;
        if (body != null) {
            templateIdValue = body.get("templateId");
        }
        if (templateIdValue == null || templateIdValue.isBlank()) {
            throw new com.aidemo.common.exception.BusinessException(HTTP_BAD_REQUEST, "缺少模板ID");
        }
        Long templateId = Long.parseLong(templateIdValue);
        String panelName = null;
        if (body != null) {
            panelName = body.get("panelName");
        }
        String realName = null;
        if (body != null) {
            realName = body.get("realName");
        }
        log.info("[TemplateController#use] POST /api/bi/template/use, templateId={}, panelName={}",
                templateId, panelName);
        Long callerId = null;
        if (userId != null && !userId.isBlank()) {
            callerId = Long.parseLong(userId);
        }
        String useOperator;
        if (realName != null) {
            useOperator = realName;
        } else {
            useOperator = operatorName;
        }
        return Result.success(templateService.useTemplate(templateId, callerId, username, useOperator, panelName));
    }
    /** 查询模板使用用户。// by [GLM] CHB URL去ID：GET id → POST body IdSo（api_path /api/bi/template/{星}/usages 裸路径 Ant 覆盖） */
    @Operation(summary = "查询模板使用用户")
    @OperationLog(module = "大屏模板", operation = "查询", description = "查询模板的使用用户列表")
    // by [GLM] CHB COD-AUTH（COD-GEN-11）：使用清单暴露由模板生成的面板名，
    // 仅模板创建者（admin/历史无主同写口径）可查，operator 取网关注入头，服务层 403 拒绝其余人。
    @PostMapping("/usages")
    // by [GLM] ZR
    /**
    * 对Usages 执行列出 操作。
     *
    * @param so 参数。
    * @param operatorName 参数。
    * @return 结果。
     */
    public Result<List<TemplateUsageVO>> listUsages(@Valid @RequestBody IdSo so,
            @RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
            @RequestHeader(value = "X-Username", required = false) String username) {
        log.info("[TemplateController#usages] POST /api/bi/template/usages, id={}", so.getId());
        return Result.success(templateService.listUsages(so.getId(), operator(operatorName, username)));
    }
    @Operation(summary = "删除模板")
    @OperationLog(module = "大屏模板", operation = "删除", description = "删除大屏模板")
    // by [GLM] CHB P0-4 IDOR：服务层校验仅创建者本人（或 admin）可删。
    /**
    * 对目标数据 执行删除 操作。
     *
    * @param request 参数。
    * @param operatorName 参数。
    * @return 结果。
     */
    @PostMapping("/delete")
    public Result<Void> delete(@Valid @RequestBody IdSo request,
                               @RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
                               @RequestHeader(value = "X-Username", required = false) String username) {
        log.info("[TemplateController#delete] POST /api/bi/template/delete, id={}", request.getId());
        templateService.delete(request.getId(), operator(operatorName, username));
        return Result.success();
    }
    /** 取网关注入的操作人名（X-Operator-Name 兜底 X-Username），用于模板删除归属校验 // by [GLM] CHB */
    private static String operator(String operatorName, String username) {
        if (operatorName != null && !operatorName.isBlank()) {
            return operatorName;
        }
        return username;
    }
    @Operation(summary = "应用模板到大屏")
    @OperationLog(module = "大屏模板", operation = "应用", description = "应用模板到大屏")
    // by [GLM] CHB P0-4 IDOR（COD-GEN-11）：应用模板会覆写大屏画布，
    // 服务层先校验目标大屏写权限（创建者本人或 admin）。
    /**
    * 对目标数据 执行应用 操作。
     *
    * @param request 参数。
    * @param operatorName 参数。
    * @return 结果。
     */
    @PostMapping("/apply")
    public Result<Void> apply(@RequestBody TemplateApplySo request,
                              @RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
                              @RequestHeader(value = "X-Username", required = false) String username) {
        log.info("[TemplateController#apply] POST /api/bi/template/apply, templateId={}, panelId={}",
                request.getTemplateId(), request.getPanelId());
        templateService.applyToPanel(request.getTemplateId(), request.getPanelId(), operator(operatorName, username));
        return Result.success();
    }
}
