// by [GLM] CHB - Sonar S3776/S9358/S1192：exportChart 拆分 writeChartExcel、writeChartExcel 再拆表头/数据行，条件入 get、键名常量化（输出内容不变）
// by [GLM] CHB COD-AUTH 读路径 IDOR 收口：detail/list/export 补草稿读私有校验
//（assureDraftReadAccess：published 按既有发布范围口径、草稿仅创建者），operator 取网关注入头
// by [GLM] CHB URL去ID：含 ID 类参数的 GET（detail、list）翻转为 POST + JSON body（契约 .deploy26/CONTRACT-URL-DEID.md）
package com.aidemo.api.bi.controller;
import com.aidemo.api.bi.client.DataWarehouseClient;
import com.aidemo.api.bi.service.ChartService;
import com.aidemo.api.bi.service.PanelService;
import com.aidemo.api.bi.vo.ChartBatchSaveRequest;
import com.aidemo.api.bi.vo.ChartSaveRequest;
import com.aidemo.api.bi.vo.ChartVO;
import com.aidemo.api.bi.vo.IdSo;
import com.aidemo.api.bi.vo.PanelIdSo;
import com.aidemo.common.annotation.OperationLog;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.result.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.IndexedColors;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
/**
 * ChartController：REST 控制器。
 */
@Slf4j
@Tag(name = "图表管理", description = "图表CRUD与数据查询")
@RestController
@RequestMapping("/api/bi/chart")
@RequiredArgsConstructor
public class ChartController {
    // by [GLM] CHB Sonar S1192：重复字面量提取常量（键名约定，与前端请求体一致）
    private static final String KEY_CHART_ID = "chartId";
    private static final String KEY_PANEL_ID = "panelId";
    private static final String KEY_TABLE_ID = "tableId";
    private static final String KEY_DATASET_ID = "datasetId";
    // by [GLM] CHB Sonar S109：HTTP 状态码字面量提取常量（与异常响应码一一对应）
    private static final int HTTP_BAD_REQUEST = 400;
    private static final int HTTP_FORBIDDEN = 403;
    private static final int HTTP_UNAUTHORIZED = 401;

    private final ChartService chartService;
    private final PanelService panelService;
    private final DataWarehouseClient dataWarehouseClient;

    @org.springframework.beans.factory.annotation.Autowired(required = false)
    private com.aidemo.api.bi.service.SemanticChartRefreshHelper semanticChartRefreshHelper;
    @Operation(summary = "保存图表")
    @OperationLog(module = "数据分析", operation = "保存", description = "保存图表")
    // by [GLM] CHB P0-4 IDOR（COD-GEN-11，渗透用例 406）：保存/改写图表前
    // 校验目标大屏写权限（服务层同时校验被更新图表实际所属大屏），防把图表挂到任意看板。
    /**
    * 对目标数据 执行保存 操作。
     *
    * @param request 参数。
    * @param operatorName 参数。
    * @return 结果。
     */
    @PostMapping("/save")
    public Result<Long> save(@RequestBody ChartSaveRequest request,
                             @RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
                             @RequestHeader(value = "X-Username", required = false) String username) {
        log.info("[ChartController#save] POST /api/bi/chart/save, panelId={}, name={}",
                request.getPanelId(), request.getName());
        Long chartId = chartService.saveChart(request.getPanelId(), request, operator(operatorName, username));
        return Result.success(chartId);
    }
    /**
     * 【 // by [GLM] ZR】批量保存图表（编辑器保存批量化）：
     * 一个请求+一个事务+一条操作日志替代 N 次串行 chart/save；返回按入参顺序的 ID 列表。
     * // by [GLM] CHB P0-4：deletedIds 事务内删除前逐张做所属大屏所有权校验；
     * charts/deletedIds 上限 200（@Valid + @Size），防超大批量请求打爆事务。
     */
    @Operation(summary = "批量保存图表")
    @OperationLog(module = "数据分析", operation = "保存", description = "批量保存图表")
    @PostMapping("/batch-save")
    public Result<List<String>> batchSave(@Valid @RequestBody ChartBatchSaveRequest request,
            @RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
            @RequestHeader(value = "X-Username", required = false) String username) {
        List<ChartSaveRequest> chartsForLog = request.getCharts();
        int chartCount = 0;
        if (chartsForLog != null) {
            chartCount = chartsForLog.size();
        }
        log.info("[ChartController#batchSave] POST /api/bi/chart/batch-save, panelId={}, count={}",
                request.getPanelId(), chartCount);
        List<String> ids = chartService.batchSaveCharts(request.getPanelId(), request.getCharts(),
                request.getDeletedIds(), operator(operatorName, username));
        return Result.success(ids);
    }
    /** 取网关注入的操作人名（X-Operator-Name 兜底 X-Username），用于大屏衍生资源所有权校验 // by [GLM] CHB */
    private static String operator(String operatorName, String username) {
        if (operatorName != null && !operatorName.isBlank()) {
            return operatorName;
        }
        return username;
    }
    /** 图表详情。// by [GLM] CHB URL去ID：GET id → POST body IdSo */
    @Operation(summary = "图表详情")
    @OperationLog(module = "数据分析", operation = "查询", description = "查询图表详情")
    // by [GLM] CHB COD-AUTH：先反查图表所属大屏并做草稿读私有校验
    //（图表挂在 panel 下，草稿仅创建者可读；published 继续走 ensurePanelReadAccess 发布范围口径）
    /**
    * 对按ID 执行获取 操作。
     *
    * @param so 参数。
    * @param userId 参数。
    * @param operatorName 参数。
    * @return 结果。
     */
    @PostMapping("/detail")
    public Result<ChartVO> getById(@Valid @RequestBody IdSo so,
                                   @RequestHeader(value = "X-User-Id", required = false) String userId,
                                   @RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
                                   @RequestHeader(value = "X-Username", required = false) String username) {
        log.info("[ChartController#getById] POST /api/bi/chart/detail, id={}", so.getId());
        Long authenticatedUserId = requireAuthenticatedUserId(userId);
        ChartVO chart = chartService.getById(so.getId());
        panelService.assureDraftReadAccess(chart.getPanelId(), operator(operatorName, username));
        panelService.ensurePanelReadAccess(chart.getPanelId(), authenticatedUserId);
        return Result.success(chart);
    }
    /** 大屏下图表列表。// by [GLM] CHB URL去ID：GET panelId → POST body PanelIdSo */
    @Operation(summary = "大屏下图表列表")
    @OperationLog(module = "数据分析", operation = "查询", description = "查询大屏下图表列表")
    // by [GLM] CHB COD-AUTH：草稿大屏的图表清单仅创建者可读（published 走既有口径）
    /**
    * 对按大屏ID 执行列出 操作。
     *
    * @param so 参数。
    * @param userId 参数。
    * @param operatorName 参数。
    * @return 结果。
     */
    @PostMapping("/list")
    public Result<List<ChartVO>> listByPanelId(@Valid @RequestBody PanelIdSo so,
            @RequestHeader(value = "X-User-Id", required = false) String userId,
            @RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
            @RequestHeader(value = "X-Username", required = false) String username) {
        log.info("[ChartController#listByPanelId] POST /api/bi/chart/list, panelId={}", so.getPanelId());
        panelService.assureDraftReadAccess(so.getPanelId(), operator(operatorName, username));
        panelService.ensurePanelReadAccess(so.getPanelId(), requireAuthenticatedUserId(userId));
        return Result.success(chartService.listByPanelId(so.getPanelId()));
    }
    @Operation(summary = "删除图表")
    @OperationLog(module = "数据分析", operation = "删除", description = "删除图表")
    // by [GLM] CHB P0-4 IDOR：删除前在服务层反查图表所属大屏并做所有权校验。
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
        log.info("[ChartController#delete] POST /api/bi/chart/delete, id={}", request.getId());
        chartService.delete(request.getId(), operator(operatorName, username));
        return Result.success();
    }
    /**
    * 对图表Data 执行获取 操作。
     *
    * @param String 参数。
    * @param request 参数。
     */
    @Operation(summary = "获取图表数据")
    @OperationLog(module = "数据分析", operation = "查询", description = "获取图表数据")
    @PostMapping("/data")
    public Result<Map<String, Object>> getChartData(
            @RequestBody Map<String, Object> request,
            @RequestHeader(value = "X-User-Id", required = false) String userId) {
        Long authenticatedUserId = requireAuthenticatedUserId(userId);
        Long panelId = requirePanelId(request);
        Long chartId = optionalLong(request.get(KEY_CHART_ID));
        ChartVO chart = chartId != null ? chartService.getById(chartId) : null;
        if (semanticChartRefreshHelper != null && semanticChartRefreshHelper.isSemanticMql(chart, request)) {
            if (chartId == null) {
                panelService.assureDraftReadAccess(panelId, exchangeOperatorName());
            }
            Long effectiveDatasetId = optionalLong(request.getOrDefault(KEY_TABLE_ID, request.get(KEY_DATASET_ID)));
            if (effectiveDatasetId == null && chart != null) {
                effectiveDatasetId = chart.getTableId();
            }
            if (effectiveDatasetId != null) {
                panelService.ensurePublishedChartDataAccess(panelId, chartId, effectiveDatasetId, authenticatedUserId);
            } else {
                panelService.ensurePanelReadAccess(panelId, authenticatedUserId);
            }
            return Result.success(semanticChartRefreshHelper.refreshChartData(
                    chart, request, authenticatedUserId, exchangeOperatorName()));
        }
        Long datasetId = requireDatasetId(request);
        panelService.ensurePublishedChartDataAccess(panelId, chartId, datasetId, authenticatedUserId);
        log.info("[ChartController#getChartData] POST /api/bi/chart/data, panelId={}, chartId={}, datasetId={}",
                panelId, chartId, datasetId);
        request.remove(KEY_PANEL_ID);
        request.remove(KEY_CHART_ID);
        String operatorName = exchangeOperatorName();
        String userIdForCall = null;
        if (authenticatedUserId != null) {
            userIdForCall = String.valueOf(authenticatedUserId);
        }
        return Result.success(dataWarehouseClient.getChartData(request, userIdForCall, operatorName));
    }
    /**
    * 对DrillData 执行获取 操作。
     *
    * @param String 参数。
    * @param request 参数。
     */
    @Operation(summary = "下钻查询", description = "根据下钻维度获取图表数据")
    @OperationLog(module = "数据分析", operation = "查询", description = "下钻查询图表数据")
    @PostMapping("/drill")
    public Result<Map<String, Object>> getDrillData(
            @RequestBody Map<String, Object> request,
            @RequestHeader(value = "X-User-Id", required = false) String userId) {
        Long authenticatedUserId = requireAuthenticatedUserId(userId);
        Long panelId = requirePanelId(request);
        Long chartId = optionalLong(request.get(KEY_CHART_ID));
        ChartVO chart = chartId != null ? chartService.getById(chartId) : null;
        if (semanticChartRefreshHelper != null && semanticChartRefreshHelper.isSemanticMql(chart, request)) {
            if (chartId == null) {
                panelService.assureDraftReadAccess(panelId, exchangeOperatorName());
            }
            Long effectiveDatasetId = optionalLong(request.getOrDefault(KEY_TABLE_ID, request.get(KEY_DATASET_ID)));
            if (effectiveDatasetId == null && chart != null) {
                effectiveDatasetId = chart.getTableId();
            }
            if (effectiveDatasetId != null) {
                panelService.ensurePublishedChartDataAccess(panelId, chartId, effectiveDatasetId, authenticatedUserId);
            } else {
                panelService.ensurePanelReadAccess(panelId, authenticatedUserId);
            }
            return Result.success(semanticChartRefreshHelper.drillChartData(
                    chart, request, authenticatedUserId, exchangeOperatorName()));
        }
        Long datasetId = requireDatasetId(request);
        panelService.ensurePublishedChartDataAccess(panelId, chartId, datasetId, authenticatedUserId);
        log.info("[ChartController#getDrillData] POST /api/bi/chart/drill, panelId={}, chartId={}, datasetId={}",
                panelId, chartId, datasetId);
        // 下钻查询复用图表数据查询，前端在 request 中注入替换后的维度字段
        request.remove(KEY_PANEL_ID);
        request.remove(KEY_CHART_ID);
        String operatorName = exchangeOperatorName();
        String userIdForCall = null;
        if (authenticatedUserId != null) {
            userIdForCall = String.valueOf(authenticatedUserId);
        }
        return Result.success(dataWarehouseClient.getChartData(request, userIdForCall, operatorName));
    }
    /**
    * 对图表 执行导出 操作。
     *
    * @param String 参数。
    * @param queryRequest 参数。
    * @param userId 参数。
    * @param operatorName 参数。
    * @param username 参数。
     */
    @SuppressWarnings("unchecked")
    @Operation(summary = "导出图表数据为Excel")
    @OperationLog(module = "数据分析", operation = "导出", description = "导出图表数据为Excel")
    @PostMapping("/export")
    public void exportChart(@RequestBody Map<String, Object> queryRequest,
                            @RequestHeader(value = "X-User-Id", required = false) String userId,
                            @RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
                            @RequestHeader(value = "X-Username", required = false) String username,
                            HttpServletResponse response) throws IOException {
        Object chartIdValue = queryRequest.remove(KEY_CHART_ID);
        if (chartIdValue == null) {
            throw new BusinessException(HTTP_BAD_REQUEST, "导出缺少图表ID");
        }
        Long chartId = parseLong(chartIdValue);
        log.info("[ChartController#exportChart] POST /api/bi/chart/export, chartId={}", chartId);
        Long authenticatedUserId = requireAuthenticatedUserId(userId);
        // 编辑器导出走草稿实时行（导出的是当前编辑中的图表数据，非发布冻结版）
        ChartVO chart = chartService.getById(chartId);
        // // by [GLM] CHB COD-AUTH：导出走草稿实时行，同样补草稿读私有校验
        panelService.assureDraftReadAccess(chart.getPanelId(), operator(operatorName, username));
        panelService.ensurePanelReadAccess(chart.getPanelId(), authenticatedUserId);
        // by [GLM] CHB Sonar S9358：条件表达式移入 get() 内（语义不变）
        String tableIdKey;
        if (queryRequest.containsKey(KEY_TABLE_ID)) {
            tableIdKey = KEY_TABLE_ID;
        } else {
            tableIdKey = KEY_DATASET_ID;
        }
        Object requestedTableId = queryRequest.get(tableIdKey);
        if (requestedTableId != null && !Objects.equals(chart.getTableId(), parseLong(requestedTableId))) {
            throw new BusinessException(HTTP_FORBIDDEN, "导出数据集与图表不匹配");
        }
        queryRequest.remove(KEY_DATASET_ID);
        queryRequest.put(KEY_TABLE_ID, chart.getTableId());
        // 查询数据仅允许使用该图表绑定的数据集；若为 SEMANTIC_MQL 图表则走语义刷新后转换 Excel
        Map<String, Object> chartData;
        if (semanticChartRefreshHelper != null && semanticChartRefreshHelper.isSemanticMql(chart, queryRequest)) {
            queryRequest.put("_exportMode", Boolean.TRUE);
            Map<String, Object> semResp = semanticChartRefreshHelper.refreshChartData(
                    chart, queryRequest, authenticatedUserId, operator(operatorName, username));
            chartData = semanticChartRefreshHelper.toExportPayload(semResp);
        } else {
            chartData = dataWarehouseClient.getChartData(queryRequest);
        }
        // 解析字段和数据
        List<Map<String, Object>> fields =
                (List<Map<String, Object>>) chartData.getOrDefault("fields", Collections.emptyList());
        List<List<Object>> data = (List<List<Object>>) chartData.getOrDefault("data", Collections.emptyList());
        // by [GLM] CHB Sonar S3776：Excel 生成提取为 writeChartExcel（样式/列宽/输出语义不变）
        writeChartExcel(response, chart, fields, data);
    }
    /** 生成图表数据 Excel 并写出响应（表头 label/name 兜底 + 数字/文本单元格分流 + 自适应列宽） */
    private static void writeChartExcel(HttpServletResponse response, ChartVO chart,
                                 List<Map<String, Object>> fields, List<List<Object>> data) throws IOException {
        // 生成 Excel
        try (Workbook wb = new XSSFWorkbook()) {
            Sheet sheet = wb.createSheet("图表数据");
            // 表头样式
            CellStyle headerStyle = wb.createCellStyle();
            Font headerFont = wb.createFont();
            headerFont.setBold(true);
            headerStyle.setFont(headerFont);
            headerStyle.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
            headerStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            // 写表头
            writeHeaderRow(sheet, fields, headerStyle);
            // 写数据行
            fillDataRows(sheet, data);
            // 自适应列宽
            for (int i = 0; i < fields.size(); i++) {
                sheet.autoSizeColumn(i);
            }
            // 输出
            String titleForFile;
            if (chart.getTitle() != null) {
                titleForFile = chart.getTitle();
            } else {
                titleForFile = chart.getName();
            }
            String fileName = URLEncoder.encode(titleForFile, StandardCharsets.UTF_8);
            response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
            response.setHeader("Content-Disposition", "attachment;filename=" + fileName + ".xlsx");
            wb.write(response.getOutputStream());
        }
    }
    /** 表头行：label 非空取 label，否则按 name → originName 兜底 */
    private static void writeHeaderRow(Sheet sheet, List<Map<String, Object>> fields, CellStyle headerStyle) {
        Row headerRow = sheet.createRow(0);
        for (int i = 0; i < fields.size(); i++) {
            Cell cell = headerRow.createCell(i);
            Object label = fields.get(i).get("label");
            String name;
            if (label != null && !label.toString().isBlank()) {
                name = label.toString();
            } else {
                name = fields.get(i).getOrDefault("name", fields.get(i).getOrDefault("originName", "")).toString();
            }
            cell.setCellValue(name);
            cell.setCellStyle(headerStyle);
        }
    }
    /** 数据行：数字按数值单元格写入，其余按文本（null 为空串） */
    private static void fillDataRows(Sheet sheet, List<List<Object>> data) {
        for (int r = 0; r < data.size(); r++) {
            Row row = sheet.createRow(r + 1);
            List<Object> rowData = data.get(r);
            for (int c = 0; c < rowData.size(); c++) {
                Cell cell = row.createCell(c);
                Object val = rowData.get(c);
                setCellValueOrBlank(cell, val);
            }
        }
    }
    /** S1541 拆分辅助：数字按数值写入，null/其余按文本空串写入。 // by [GLM] CHB */
    private static void setCellValueOrBlank(Cell cell, Object val) {
        if (val instanceof Number) {
            cell.setCellValue(((Number) val).doubleValue());
        } else {
            setBlankOrText(cell, val);
        }
    }
    /** S1541 拆分辅助：null 写空串，其余写文本。 // by [GLM] CHB */
    private static void setBlankOrText(Cell cell, Object val) {
        if (val != null) {
            cell.setCellValue(val.toString());
        } else {
            cell.setCellValue("");
        }
    }
    /** 读取当前请求的 X-Operator-Name（用于向 data-warehouse 透传用户上下文） */
    // by [GLM] ZR
    private static String exchangeOperatorName() {
        Object attrsObj = org.springframework.web.context.request.RequestContextHolder.getRequestAttributes();
        jakarta.servlet.http.HttpServletRequest req =
                ((org.springframework.web.context.request.ServletRequestAttributes) attrsObj).getRequest();
        return req.getHeader("X-Operator-Name");
    }
    private static Long requirePanelId(Map<String, Object> request) {
        Object panelId = request.get(KEY_PANEL_ID);
        if (panelId == null) {
            throw new BusinessException(HTTP_BAD_REQUEST, "图表查询缺少看板上下文");
        }
        Long parsed = parseLong(panelId);
        if (parsed <= 0) {
            throw new BusinessException(HTTP_BAD_REQUEST, "看板ID无效");
        }
        return parsed;
    }
    private static Long requireDatasetId(Map<String, Object> request) {
        // by [GLM] CHB Sonar S9358：条件表达式移入 get() 内（语义不变）
        String tableIdKey;
        if (request.containsKey(KEY_TABLE_ID)) {
            tableIdKey = KEY_TABLE_ID;
        } else {
            tableIdKey = KEY_DATASET_ID;
        }
        Object datasetId = request.get(tableIdKey);
        if (datasetId == null) {
            throw new BusinessException(HTTP_BAD_REQUEST, "图表查询缺少数据集ID");
        }
        return parseLong(datasetId);
    }
    private static Long optionalLong(Object value) {
        if (value == null) {
            return null;
        }
        return parseLong(value);
    }
    private static Long requireAuthenticatedUserId(String userId) {
        if (userId == null || userId.isBlank()) {
            throw new BusinessException(HTTP_UNAUTHORIZED, "未登录或缺少用户身份");
        }
        Long parsed = parseLong(userId);
        if (parsed <= 0) {
            throw new BusinessException(HTTP_UNAUTHORIZED, "用户身份无效");
        }
        return parsed;
    }
    private static Long parseLong(Object value) {
        try {
            if (value instanceof Number number) {
                return number.longValue();
            }
            return Long.parseLong(String.valueOf(value));
        } catch (RuntimeException e) {
            throw new BusinessException(HTTP_BAD_REQUEST, "ID格式无效");
        }
    }
}
