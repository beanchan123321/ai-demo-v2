//@AI-GEN:2026-11-13 [MOD] by [GLM] CHB 审计操作名规范化：@OperationLog.operation 去英文裸名，统一中文业务描述
//@AI-GEN:2026-10-23 [MOD] by [GLM] CHB
//@AI-GEN:2026-11-11 [FIX] by [GLM] CHB update 契约改造：id 由 @RequestParam 改为请求体 DatasourceRequest.id 携带；
// add/copy/delete/update 透传网关操作人（X-Operator-Id/X-Operator-Name）用于数据源归属校验与 create_by 记录（SEC-005/SEC-005c）
//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID：含 ID 类参数的 GET（base/detail/validate/tables/tableFields）
// 翻转为 POST + JSON body；GET /validate 与既有 POST /validate 同路径冲突，翻转端点改子路径 /validate/saved
// （裸路径 api_path 前缀匹配覆盖，零种子改动）。/list、/import-template、/types 无 ID 类参数保持 GET（契约豁免）。
package com.aidemo.api.warehouse.controller;

import com.aidemo.api.warehouse.service.impl.ExcelImportService;
import com.aidemo.api.warehouse.service.impl.ExcelImportService.ExcelImportResult;
import com.aidemo.api.warehouse.provider.CheckResult;
import com.aidemo.api.warehouse.provider.FieldInfo;
import com.aidemo.api.warehouse.provider.TableInfo;
import com.aidemo.api.warehouse.service.DatasourceService;
import com.aidemo.api.warehouse.vo.DatasourceRequest;
import com.aidemo.api.warehouse.vo.DatasourceTableFieldSo;
import com.aidemo.api.warehouse.vo.DatasourceVO;
import com.aidemo.api.warehouse.vo.IdSo;
import com.aidemo.common.annotation.OperationLog;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.result.PageResult;
import com.aidemo.common.result.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Slf4j
@Tag(name = "数据源管理", description = "数据源增删改查、连接测试、表/字段浏览")
@RestController
@RequestMapping("/api/warehouse/datasource")
@RequiredArgsConstructor
public class DatasourceController {

    private final DatasourceService datasourceService;
    private final com.aidemo.api.warehouse.provider.ApiProvider apiProvider;
    private final ExcelImportService excelImportService;
    private final com.aidemo.api.warehouse.service.impl.ApiSourceRefreshScheduler apiSourceRefreshScheduler;

    /**
     * 【等保2.0 SEC-005】取网关注入的操作人名（X-Operator-Name，兜底 X-Username），
     * 用于数据源写操作的归属校验与 create_by 记录。头由网关剥离重写，客户端无法伪造。
     * （与 DatasetController#operator 同模式）
     */
    private String operator(@org.springframework.web.bind.annotation.RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
            @org.springframework.web.bind.annotation.RequestHeader(value = "X-Username", required = false) String username) {
        return operatorName != null && !operatorName.isBlank() ? operatorName : username;
    }

    /** 分页查询数据源。豁免：type/keyword/pageNum/pageSize 均非 ID 类参数，保持 GET（契约豁免清单） //@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID */
    @Operation(summary = "分页查询数据源")
    @OperationLog(module = "数据源", operation = "查询", description = "分页查询数据源")
    @GetMapping("/list")
    public Result<PageResult<DatasourceVO>> list(
            @RequestParam(required = false) String type,
            @RequestParam(required = false) String keyword,
            @RequestParam(defaultValue = "1") int pageNum,
            @RequestParam(defaultValue = "10") int pageSize) {
        log.info("[list] 分页查询数据源, type={}, keyword={}, page={}/{}", type, keyword, pageNum, pageSize);
        return Result.success(datasourceService.page(type, keyword, pageNum, pageSize));
    }

    /** 数据源基础详情。//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID：GET id → POST body IdSo */
    @Operation(summary = "数据源详情")
    @OperationLog(module = "数据源", operation = "查询", description = "查询数据源详情")
    @PostMapping("/base")
    public Result<DatasourceVO> getById(@Valid @RequestBody IdSo so) {
        log.info("[getById] 查询数据源详情, id={}", so.getId());
        return Result.success(datasourceService.getById(so.getId()));
    }

    /** 数据源详情（元信息 + 引用数据集清单）。//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID：GET id → POST body IdSo */
    @Operation(summary = "数据源详情", description = "元信息 + 引用数据集清单")
    //@AI-GEN:2026-10-16 [NEW] by [GLM] ZR
    @PostMapping("/detail")
    public Result<java.util.Map<String, Object>> detail(@Valid @RequestBody IdSo so) {
        log.info("[DatasourceController#detail] POST /api/warehouse/datasource/detail, id={}", so.getId());
        return Result.success(datasourceService.getDetail(so.getId()));
    }

    @Operation(summary = "复制数据源")
    @OperationLog(module = "数据源", operation = "复制", description = "复制数据源配置生成副本")
    @PostMapping("/copy")
    //@AI-GEN:2026-10-15 [NEW] by [GLM] ZR
    //@AI-GEN:2026-11-11 [MOD] by [GLM] CHB 副本记录真实操作人（原固定 system），归属校验可追责
    public Result<Long> copy(@Valid @RequestBody IdSo so,
            @org.springframework.web.bind.annotation.RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
            @org.springframework.web.bind.annotation.RequestHeader(value = "X-Username", required = false) String username) {
        log.info("[copy] 复制数据源, id={}", so.getId());
        return Result.success(datasourceService.copy(so.getId(), operator(operatorName, username)));
    }

    @Operation(summary = "新增数据源")
    @OperationLog(module = "数据源", operation = "新增", description = "新增数据源")
    @PostMapping("/add")
    //@AI-GEN:2026-11-11 [MOD] by [GLM] CHB 记录真实操作人（原固定 system），作为后续写操作归属校验凭据
    public Result<Void> create(@Valid @RequestBody DatasourceRequest request,
            @org.springframework.web.bind.annotation.RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
            @org.springframework.web.bind.annotation.RequestHeader(value = "X-Username", required = false) String username) {
        log.info("[create] 新增数据源, name={}, type={}", request.getName(), request.getType());
        datasourceService.create(request, operator(operatorName, username));
        return Result.success();
    }

    @Operation(summary = "编辑数据源")
    @OperationLog(module = "数据源", operation = "编辑", description = "编辑数据源")
    @PostMapping("/update")
    //@AI-GEN:2026-11-11 [FIX] by [GLM] CHB 契约改造：id 由 @RequestParam 改为请求体携带（JSON 字段名 id，DatasourceRequest 既有字段）；
    // 归属校验 DatasourceAccessGuard（创建者本人 或 权限快照含 warehouse:datasource:manage）
    public Result<Void> update(@Valid @RequestBody DatasourceRequest request,
            @org.springframework.web.bind.annotation.RequestHeader(value = "X-Operator-Id", required = false) String operatorId,
            @org.springframework.web.bind.annotation.RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
            @org.springframework.web.bind.annotation.RequestHeader(value = "X-Username", required = false) String username) {
        if (request.getId() == null) {
            throw new BusinessException(400, "数据源ID不能为空");
        }
        log.info("[update] 编辑数据源, id={}, name={}", request.getId(), request.getName());
        datasourceService.update(request.getId(), request, operatorId, operator(operatorName, username));
        return Result.success();
    }

    @Operation(summary = "删除数据源")
    @OperationLog(module = "数据源", operation = "删除", description = "删除数据源")
    @PostMapping("/delete")
    public Result<Void> delete(@Valid @RequestBody IdSo so,
            @org.springframework.web.bind.annotation.RequestHeader(value = "X-Operator-Id", required = false) String operatorId,
            @org.springframework.web.bind.annotation.RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
            @org.springframework.web.bind.annotation.RequestHeader(value = "X-Username", required = false) String username) {
        log.info("[delete] 删除数据源, id={}", so.getId());
        datasourceService.delete(so.getId(), operatorId, operator(operatorName, username));
        return Result.success();
    }

    /** 批量连通性测试：遍历 API 数据源下全部数据表（AI-GEN:2026-10-20 [NEW] by [GLM] ZR） */
    @OperationLog(module = "数据源管理", operation = "批量测试API数据源", description = "API 数据源批量测试链接")
    @Operation(summary = "API 批量测试链接")
    @PostMapping("/api-test-all")
    public Result<java.util.List<java.util.Map<String, Object>>> apiTestAll(@Valid @RequestBody IdSo so) {
        String config = datasourceService.getConfigurationById(so.getId());
        return Result.success(apiProvider.batchTestAll(config));
    }

    /** JsonPath 数据结构查看（原始 JSON 树，AI-GEN:2026-10-20 [NEW] by [GLM] ZR） */
    @Operation(summary = "API 数据结构查看")
    @OperationLog(module = "数据源", operation = "获取API结构", description = "获取 API 数据源结构")
    @PostMapping("/api-structure")
    public Result<String> apiStructure(@RequestBody(required = false) java.util.Map<String, Object> body) throws com.fasterxml.jackson.core.JsonProcessingException {
        if (body == null || body.get("id") == null) {
            throw new com.aidemo.common.exception.BusinessException(400, "数据源ID不能为空");
        }
        Long id = Long.parseLong(String.valueOf(body.get("id")));
        String config = datasourceService.getConfigurationById(id);
        int index = 0;
        if (body.get("apiIndex") != null) {
            index = Integer.parseInt(String.valueOf(body.get("apiIndex")));
        }
        com.fasterxml.jackson.databind.JsonNode cfg = new com.fasterxml.jackson.databind.ObjectMapper().readTree(config);
        com.fasterxml.jackson.databind.JsonNode apiDefs = cfg.get("apiDefinitions");
        if (apiDefs == null || !apiDefs.isArray() || index >= apiDefs.size()) {
            throw new com.aidemo.common.exception.BusinessException("API 定义不存在");
        }
        return Result.success(apiProvider.fetchRawJson(apiDefs.get(index), cfg));
    }

    /** 手动立即刷新：逐表全量拉取并物化 Doris（AI-GEN:2026-10-20 [NEW] by [GLM] ZR） */
    @OperationLog(module = "数据源管理", operation = "刷新API数据源", description = "API 数据源手动刷新（全量物化 Doris）")
    @Operation(summary = "API 数据源立即刷新")
    @PostMapping("/api-refresh")
    public Result<Map<String, Object>> apiRefresh(@Valid @RequestBody IdSo so) {
        return Result.success(apiSourceRefreshScheduler.refreshNow(so.getId()));
    }

    @Operation(summary = "测试连接(表单)")
    @OperationLog(module = "数据源", operation = "测试", description = "测试数据源连接")
    @PostMapping("/validate")
    public Result<CheckResult> validate(@Valid @RequestBody DatasourceRequest request) {
        log.info("[validate] 测试数据源连接, type={}", request.getType());
        return Result.success(datasourceService.validate(request));
    }

    /**
     * 测试已保存数据源连接。//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID：原 GET /validate?id=
     * 翻转为 POST body；因既有 POST /validate（表单测试）占用同路径，改子路径 /validate/saved，
     * 裸路径 api_path 前缀匹配覆盖、零种子改动。
     */
    @Operation(summary = "测试连接(已保存)")
    @OperationLog(module = "数据源", operation = "测试", description = "测试已保存数据源连接")
    @PostMapping("/validate/saved")
    public Result<CheckResult> validateById(@Valid @RequestBody IdSo so) {
        log.info("[validateById] 测试已保存数据源连接, id={}", so.getId());
        return Result.success(datasourceService.validateById(so.getId()));
    }

    /** 获取数据源下的表列表。//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID：GET id → POST body IdSo */
    @Operation(summary = "获取数据源下的表列表")
    @OperationLog(module = "数据源", operation = "查询", description = "获取数据源下的表列表")
    @PostMapping("/tables")
    public Result<List<TableInfo>> getTables(@Valid @RequestBody IdSo so) {
        log.info("[getTables] 获取数据源表列表, id={}", so.getId());
        return Result.success(datasourceService.getTables(so.getId()));
    }

    /** 获取表字段列表。//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID：GET id+tableName → POST body DatasourceTableFieldSo */
    @Operation(summary = "获取表字段列表")
    @OperationLog(module = "数据源", operation = "查询", description = "获取表字段列表")
    @PostMapping("/tableFields")
    public Result<List<FieldInfo>> getTableFields(@Valid @RequestBody DatasourceTableFieldSo so) {
        log.info("[getTableFields] 获取表字段, datasourceId={}, table={}", so.getId(), so.getTableName());
        return Result.success(datasourceService.getTableFields(so.getId(), so.getTableName()));
    }

    /**
     * 下载 Excel 导入模板。豁免：无任何 ID 类参数（纯文件流下载），保持 GET（契约豁免清单）
     * //@AI-GEN:2026-10-28 [NEW] by [GLM] ZR 数据源 Excel 导入模板下载
     */
    @Operation(summary = "下载 Excel 导入模板")
    @OperationLog(module = "数据源", operation = "下载模板", description = "下载 Excel 导入模板")
    @GetMapping("/import-template")
    public byte[] importTemplate(jakarta.servlet.http.HttpServletResponse response) {
        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        response.setHeader("Content-Disposition", "attachment;filename=" +
                java.net.URLEncoder.encode("数据导入模板.xlsx", java.nio.charset.StandardCharsets.UTF_8).replace("+", "%20"));
        return excelImportService.generateTemplate();
    }

    @Operation(summary = "导入 Excel/CSV 文件")
    @OperationLog(module = "数据源", operation = "导入", description = "导入 Excel/CSV 文件作为数据源")
    @PostMapping("/import-excel")
    public Result<Map<String, Object>> importExcel(
            @RequestParam("file") MultipartFile file,
            @RequestParam("name") String name,
            @RequestParam(value = "groupId", required = false) Long groupId,
            HttpServletRequest request) {
        log.info("[importExcel] 导入Excel/CSV文件, name={}, groupId={}", name, groupId);
        Long operator = com.aidemo.common.util.ServletRequestUtil.getOperatorId(request);
        String operatorId = operator == null ? null : String.valueOf(operator);
        ExcelImportResult result = excelImportService.importFile(file, name, groupId, operatorId);
        Map<String, Object> resultMap = new HashMap<>();
        resultMap.put("tableName", result.tableName());
        resultMap.put("rowCount", result.rowCount());
        resultMap.put("fieldCount", result.fieldCount());
        return Result.success(resultMap);
    }

    /** 支持的数据源类型。豁免：无参数、无 ID 类参数，保持 GET（契约豁免清单） //@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID */
    @Operation(summary = "支持的数据源类型")
    @OperationLog(module = "数据源", operation = "查询", description = "查询支持的数据源类型")
    @GetMapping("/types")
    public Result<List<String>> types() {
        log.info("[types] 查询支持的数据源类型");
        return Result.success(List.of("mysql", "postgresql", "opengauss", "doris", "api", "excel"));
    }
}
