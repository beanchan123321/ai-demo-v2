// by [GLM] CHB
// by [GLM] CHB URL去ID：含 ID 类参数的 GET（list/detail/listByGroup/refs/fields）
// 翻转为 POST + JSON body（路径不变，字段名不变，契约 .deploy26/CONTRACT-URL-DEID.md）
// by [GLM] CHB - Sonar S3776/S3358：导出 Excel 表头/翻页写出提取私有方法、显示列名嵌套三元提取
package com.aidemo.api.warehouse.controller;
import com.aidemo.api.warehouse.provider.QueryResult;
import com.aidemo.api.warehouse.service.DatasetService;
import com.aidemo.api.warehouse.service.DorisSchemaService;
import com.aidemo.api.warehouse.vo.DatasetCalcFieldRequest;
import com.aidemo.api.warehouse.vo.DatasetFieldBatchEditRequest;
import com.aidemo.api.warehouse.vo.DatasetFieldCopyRequest;
import com.aidemo.api.warehouse.vo.DatasetFieldVO;
import com.aidemo.api.warehouse.vo.DatasetPageQuery;
import com.aidemo.api.warehouse.vo.DatasetPreviewRequest;
import com.aidemo.api.warehouse.vo.DatasetTableRequest;
import com.aidemo.api.warehouse.vo.DatasetTableVO;
import com.aidemo.api.warehouse.vo.GroupIdSo;
import com.aidemo.api.warehouse.vo.IdSo;
import com.aidemo.api.warehouse.vo.TableIdSo;
import com.aidemo.common.annotation.OperationLog;
import com.aidemo.common.result.PageResult;
import com.aidemo.common.result.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import jakarta.servlet.http.HttpServletResponse;
import com.alibaba.excel.EasyExcel;
import com.alibaba.excel.ExcelWriter;
import com.alibaba.excel.write.metadata.WriteSheet;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
@Slf4j
@Tag(name = "数据集管理", description = "数据集 CRUD / 字段管理 / 数据预览")
@RestController
@RequestMapping("/api/warehouse/dataset")
@RequiredArgsConstructor
public class DatasetController {
    private final DatasetService datasetService;
    private final DorisSchemaService dorisSchemaService;
    /**
     * 【等保2.0】取网关注入的操作人名（X-Operator-Name，兜底 X-Username），
     * 用于数据集写操作的所有权校验与 create_by 记录。头由网关剥离重写，客户端无法伪造。
     */
    private String operator(@org.springframework.web.bind.annotation.RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
            @org.springframework.web.bind.annotation.RequestHeader(value = "X-Username", required = false) String username) {
        return operatorName != null && !operatorName.isBlank() ? operatorName : username;
    }
    // ── 数据集 CRUD ──────────────────────────────────
    /**
     * 分页查询数据集。// by [GLM] CHB URL去ID：原 GET + groupId query 参数
     * 翻转为 POST + body（DatasetPageQuery，字段名不变）；无 ID 类参数的查询端点不在翻转之列。
     */
    @Operation(summary = "分页查询数据集")
    @OperationLog(module = "数据集", operation = "查询", description = "分页查询数据集")
    @PostMapping("/list")
    public Result<PageResult<DatasetTableVO>> list(@RequestBody DatasetPageQuery query) {
        // by [GLM] ZR 等保加固：分页参数钳制（pageSize≤200，pageNum≥1，防无界查询）
        int pageNum = Math.max(query.getPageNum(), 1);
        int pageSize = Math.min(Math.max(query.getPageSize(), 1), 200);
        log.info("[list] 分页查询数据集, groupId={}, keyword={}, page={}/{}", query.getGroupId(), query.getKeyword(), pageNum, pageSize);
        return Result.success(datasetService.page(query.getGroupId(), query.getKeyword(), pageNum, pageSize));
    }
    /** 数据集详情。// by [GLM] CHB URL去ID：GET id → POST body IdSo */
    @Operation(summary = "数据集详情")
    @OperationLog(module = "数据集", operation = "查询", description = "查询数据集详情")
    @PostMapping("/detail")
    public Result<DatasetTableVO> getById(@Valid @RequestBody IdSo so) {
        log.info("[getById] 查询数据集详情, id={}", so.getId());
        return Result.success(datasetService.getById(so.getId()));
    }
    /** 分组下数据集列表。// by [GLM] CHB URL去ID：GET groupId → POST body GroupIdSo */
    @Operation(summary = "分组下数据集列表")
    @OperationLog(module = "数据集", operation = "查询", description = "查询分组下数据集列表")
    @PostMapping("/listByGroup")
    public Result<List<DatasetTableVO>> listByGroupId(@Valid @RequestBody GroupIdSo so) {
        log.info("[listByGroupId] 查询分组下数据集, groupId={}", so.getGroupId());
        return Result.success(datasetService.listByGroupId(so.getGroupId()));
    }
    @Operation(summary = "创建数据集")
    @OperationLog(module = "数据集", operation = "新增", description = "创建数据集并自动提取字段")
    @PostMapping("/save")
    public Result<Void> create(@Valid @RequestBody DatasetTableRequest request,
            @org.springframework.web.bind.annotation.RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
            @org.springframework.web.bind.annotation.RequestHeader(value = "X-Username", required = false) String username) {
        log.info("[create] 创建数据集, name={}, type={}", request.getName(), request.getType());
        datasetService.create(request, operator(operatorName, username));
        return Result.success();
    }
    @Operation(summary = "编辑数据集")
    @OperationLog(module = "数据集", operation = "编辑", description = "编辑数据集")
    @PostMapping("/update")
    public Result<Void> update(@Valid @RequestBody DatasetTableRequest request,
            @org.springframework.web.bind.annotation.RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
            @org.springframework.web.bind.annotation.RequestHeader(value = "X-Username", required = false) String username) {
        if (request.getId() == null) {
            throw new com.aidemo.common.exception.BusinessException(400, "数据集ID不能为空");
        }
        log.info("[update] 编辑数据集, id={}, name={}", request.getId(), request.getName());
        datasetService.update(request.getId(), request, operator(operatorName, username));
        return Result.success();
    }
    @Operation(summary = "字段复制", description = "复制字段为引用字段（extField=2），查询时解引用跟随源字段")
    // by [GLM] ZR
    // by [GLM] CHB 契约改造：tableId/fieldId 由 @RequestParam 改为 @RequestBody（DatasetFieldCopyRequest），URL 不再携带 id 类参数
    @OperationLog(module = "数据集", operation = "复制字段", description = "复制数据集字段")
    @PostMapping("/fields/copy")
    public Result<DatasetFieldVO> copyField(@Valid @RequestBody DatasetFieldCopyRequest request,
            @org.springframework.web.bind.annotation.RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
            @org.springframework.web.bind.annotation.RequestHeader(value = "X-Username", required = false) String username) {
        log.info("[copyField] 字段复制, tableId={}, fieldId={}", request.getTableId(), request.getFieldId());
        datasetService.assureWriteAccess(request.getTableId(), operator(operatorName, username));
        return Result.success(datasetService.copyField(request.getTableId(), request.getFieldId()));
    }
        @Operation(summary = "数据集引用关系", description = "panels=引用大屏（图表+过滤组件），publishedApi=已发布开放接口")
    // by [GLM] ZR
    // by [GLM] ZR（返回结构扩展为 {panels, publishedApi}）
    // by [GLM] CHB URL去ID：GET id → POST body IdSo
    @PostMapping("/refs")
    public Result<java.util.Map<String, Object>> refPanels(@Valid @RequestBody IdSo so) {
        log.info("[refPanels] 数据集引用关系, id={}", so.getId());
        return Result.success(datasetService.getRefPanels(so.getId()));
    }
    @Operation(summary = "删除数据集")
    @OperationLog(module = "数据集", operation = "删除", description = "删除数据集及字段")
    @PostMapping("/delete")
    public Result<Void> delete(@Valid @RequestBody IdSo so,
            @org.springframework.web.bind.annotation.RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
            @org.springframework.web.bind.annotation.RequestHeader(value = "X-Username", required = false) String username) {
        log.info("[delete] 删除数据集, id={}", so.getId());
        datasetService.delete(so.getId(), operator(operatorName, username));
        return Result.success();
    }
    // ── 数据预览 ─────────────────────────────────────
    @Operation(summary = "数据预览")
    @OperationLog(module = "数据集", operation = "预览", description = "数据集数据预览")
    @PostMapping("/preview")
    public Result<QueryResult> preview(@Valid @RequestBody DatasetPreviewRequest request,
            @org.springframework.web.bind.annotation.RequestHeader(value = "X-User-Id", required = false) String userId) {
        log.info("[preview] 数据预览, datasourceId={}, type={}", request.getDatasourceId(), request.getType());
        Long uid = null;
        try { uid = userId == null || userId.isBlank() ? null : Long.parseLong(userId); } catch (NumberFormatException ignored) { /* 身份头 userId 非数字：按匿名处理（下游再判权限） */ }
        return Result.success(datasetService.preview(request, uid));
    }
    @Operation(summary = "导出数据集预览为 Excel")
    @OperationLog(module = "数据集", operation = "导出", description = "导出数据集全部预览数据为 Excel")
    @PostMapping("/export")
    public void exportPreviewExcel(@Valid @RequestBody DatasetPreviewRequest request,
            @org.springframework.web.bind.annotation.RequestHeader(value = "X-User-Id", required = false) String userId,
            HttpServletResponse response) throws java.io.IOException {
        Long parsedUserId = null;
        try { parsedUserId = userId == null || userId.isBlank() ? null : Long.parseLong(userId); } catch (NumberFormatException ignored) { /* 身份头 userId 非数字：按匿名处理（下游再判权限） */ }
        final Long uid = parsedUserId;
        final int pageSize = 500;
        request.setPageNum(1);
        request.setPageSize(pageSize);
        QueryResult firstPage = datasetService.preview(request, uid);
        ExportHeader header = buildExportHeader(firstPage);
        List<String> fieldNames = header.fieldNames();
        long total = Math.max(0, firstPage.getTotal());
        long maxRows = 1_048_575L;
        if (total > maxRows) {
            throw new IllegalArgumentException("数据行数超过单个 Excel 工作表上限（1,048,575 行）");
        }
        String filename = "dataset-preview.xlsx";
        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setHeader("Content-Disposition", "attachment; filename*=UTF-8''" + URLEncoder.encode(filename, StandardCharsets.UTF_8).replace("+", "%20"));
        ExcelWriter writer = EasyExcel.write(response.getOutputStream()).head(header.head()).autoCloseStream(false).build();
        try {
            writeExportPages(writer, request, uid, fieldNames, firstPage, total, pageSize);
        } finally {
            writer.finish();
        }
    }
    /** 导出表头元数据：显示名列 + 字段名清单 */
    private record ExportHeader(List<List<String>> head, List<String> fieldNames) {}
    /** 表头构建：注释（显示名）优先，空注释回退物理列名（ // by [GLM] CHB S3358 三元提取） */
    private static ExportHeader buildExportHeader(QueryResult firstPage) {
        if (firstPage.getFields() == null) {
            return new ExportHeader(List.of(), List.of());
        }
        List<List<String>> head = firstPage.getFields().stream()
                .map(field -> List.of(resolveDisplayComment(field)))
                .toList();
        List<String> fieldNames = firstPage.getFields().stream()
                .map(com.aidemo.api.warehouse.provider.FieldInfo::getName).toList();
        return new ExportHeader(head, fieldNames);
    }
    /** 显示列名：comment 为空时回退字段名 */
    private static String resolveDisplayComment(com.aidemo.api.warehouse.provider.FieldInfo field) {
        return field.getComment() == null || field.getComment().isBlank() ? field.getName() : field.getComment();
    }
    /** 分页拉取并写出全部数据页（ // by [GLM] CHB S3776 整块提取） */
    private void writeExportPages(ExcelWriter writer, DatasetPreviewRequest request, Long uid,
                                  List<String> fieldNames, QueryResult firstPage, long total, int pageSize) {
        WriteSheet sheet = EasyExcel.writerSheet("数据预览").build();
        int pageCount = (int) Math.ceil((double) total / pageSize);
        for (int page = 1; page <= pageCount; page++) {
            QueryResult result = page == 1 ? firstPage : loadExportPage(request, page, uid);
            List<List<Object>> rows = buildExportRows(result, fieldNames);
            if (!rows.isEmpty()) {
                writer.write(rows, sheet);
            }
        }
    }
    /** 按字段名清单把结果行映射为写出行 */
    private static List<List<Object>> buildExportRows(QueryResult result, List<String> fieldNames) {
        List<List<Object>> rows = new ArrayList<>();
        if (result.getRows() == null) {
            return rows;
        }
        for (Map<String, Object> row : result.getRows()) {
            List<Object> values = new ArrayList<>(fieldNames.size());
            for (String fieldName : fieldNames) {
                values.add(row.get(fieldName));
            }
            rows.add(values);
        }
        return rows;
    }
    private QueryResult loadExportPage(DatasetPreviewRequest request, int page, Long userId) {
        request.setPageNum(page);
        return datasetService.preview(request, userId);
    }
    // ── 字段管理 ─────────────────────────────────────
    @Operation(summary = "保存计算字段")
    @OperationLog(module = "数据集字段", operation = "保存计算字段", description = "保存计算字段（含表达式试算）")
    @PostMapping("/fields/calc/save")
    // by [GLM] ZR
    public Result<DatasetFieldVO> saveCalcField(@Valid @RequestBody DatasetCalcFieldRequest request,
            @org.springframework.web.bind.annotation.RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
            @org.springframework.web.bind.annotation.RequestHeader(value = "X-Username", required = false) String username) {
        log.info("[saveCalcField] 保存计算字段, tableId={}, name={}", request.getTableId(), request.getName());
        datasetService.assureWriteAccess(request.getTableId(), operator(operatorName, username));
        return Result.success(datasetService.saveCalcField(request));
    }
    @Operation(summary = "试算计算字段表达式")
    @OperationLog(module = "数据集字段", operation = "试算表达式", description = "试算计算字段表达式")
    @PostMapping("/fields/calc/validate")
    // by [GLM] ZR
    public Result<Map<String, Object>> validateCalcField(@Valid @RequestBody DatasetCalcFieldRequest request) {
        return Result.success(datasetService.validateCalcField(request));
    }
    /** 获取数据集字段列表。// by [GLM] CHB URL去ID：GET tableId → POST body TableIdSo */
    @Operation(summary = "获取数据集字段列表")
    @OperationLog(module = "数据集", operation = "查询", description = "获取数据集字段列表")
    @PostMapping("/fields")
    public Result<List<DatasetFieldVO>> getFields(@Valid @RequestBody TableIdSo so) {
        log.info("[getFields] 获取字段列表, tableId={}", so.getTableId());
        return Result.success(datasetService.getFields(so.getTableId()));
    }
    @Operation(summary = "批量编辑字段(维度/度量/启用)")
    @OperationLog(module = "数据集字段", operation = "批量编辑", description = "批量编辑字段属性")
    @PostMapping("/fields/batchEdit")
    public Result<Void> batchEditFields(@Valid @RequestBody DatasetFieldBatchEditRequest request,
            @org.springframework.web.bind.annotation.RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
            @org.springframework.web.bind.annotation.RequestHeader(value = "X-Username", required = false) String username) {
        log.info("[batchEditFields] 批量编辑字段, count={}", request.getFields() != null ? request.getFields().size() : 0);
        // 【等保2.0】逐字段校验所属数据集所有权
        String operator = operator(operatorName, username);
        if (request.getFields() != null) {
            request.getFields().forEach(item -> datasetService.assureFieldWriteAccess(item.getId(), operator));
        }
        datasetService.batchEditFields(request);
        return Result.success();
    }
    @Operation(summary = "删除字段")
    @OperationLog(module = "数据集", operation = "删除", description = "删除数据集字段")
    @PostMapping("/fields/delete")
    public Result<Void> deleteField(@Valid @RequestBody IdSo so,
            @org.springframework.web.bind.annotation.RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
            @org.springframework.web.bind.annotation.RequestHeader(value = "X-Username", required = false) String username) {
        log.info("[deleteField] 删除字段, id={}", so.getId());
        datasetService.assureFieldWriteAccess(so.getId(), operator(operatorName, username));
        datasetService.deleteField(so.getId());
        return Result.success();
    }
    // ── Doris 同步 ────────────────────────────────────
    @Operation(summary = "同步数据集到 Doris", description = "自动在 Doris 中创建对应表，为后续 CDC 同步铺路")
    @OperationLog(module = "数据集", operation = "Doris 同步", description = "创建 Doris 表结构")
    @PostMapping("/syncToDoris")
    public Result<Void> syncToDoris(@Valid @RequestBody IdSo so,
            @org.springframework.web.bind.annotation.RequestHeader(value = "X-Operator-Name", required = false) String operatorName,
            @org.springframework.web.bind.annotation.RequestHeader(value = "X-Username", required = false) String username) {
        log.info("[syncToDoris] 触发 Doris 表创建, datasetId={}", so.getId());
        datasetService.assureWriteAccess(so.getId(), operator(operatorName, username));
        dorisSchemaService.createDorisTable(so.getId());
        return Result.success();
    }
}
