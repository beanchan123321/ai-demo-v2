// by [GLM] CHB - Sonar S5850：清洗正则 ^_|_$ 显式分组为 (^_)|(_$) 明确优先级
// by [GLM] CHB - SEC-022/COD-GEN-01/10.3 三连修复：①拆两阶段（阶段A小事务落元数据，
// 阶段B提交后执行 Doris DDL 与分批 Stream Load，失败反向清理/标记未同步，全程不再包 @Transactional 长事务）；
// ②doReadSync 全量入堆改分批监听器（每批≤1000行，总行数上限 aidemo.doris.streamload.max-rows 默认50000，超限拒绝）；
// ③Stream Load 凭据改配置注入（aidemo.doris.streamload.username/password，替换原硬编码 root 空口令 Basic 认证头），
// HttpClient 显式 connect/read 超时；④e.getMessage 直出改固定友好文案+log（COD-GEN 异常外传红线）
// by [GLM] CHB - Sonar S8688/S6353/S1192/S3776：.now() 显式时区、\W 简写字符类、excel_ 前缀提常量、类型推断按列提取方法
package com.aidemo.api.warehouse.service.impl;
import com.aidemo.api.warehouse.config.DorisConfig;
import com.aidemo.common.util.TimeZones;
import com.aidemo.api.warehouse.config.DorisStreamLoadProperties;
import com.aidemo.api.warehouse.entity.DwDatasetField;
import com.aidemo.api.warehouse.entity.DwDatasetTable;
import com.aidemo.api.warehouse.mapper.DwDatasetFieldMapper;
import com.aidemo.api.warehouse.mapper.DwDatasetTableMapper;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.util.IdUtil;
import com.alibaba.excel.EasyExcel;
import com.alibaba.excel.context.AnalysisContext;
import com.alibaba.excel.event.AnalysisEventListener;
import com.alibaba.excel.exception.ExcelAnalysisException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Base64;
import java.util.Map;
import java.util.Set;
/**
 * Excel/CSV 文件导入服务
 * 两阶段导入：阶段A（小事务）分批解析 + 校验 + 落数据集元数据；阶段B（事务提交后）执行 Doris 建表 DDL
 * 与分批 Stream Load 写入。阶段B失败不影响已提交的元数据（反向清理或标记未同步 + 对账日志）。
 */
@Slf4j
@Service
public class ExcelImportService {
    private final DwDatasetTableMapper tableMapper;
    private final DwDatasetFieldMapper fieldMapper;
    private final DorisSchemaServiceImpl dorisSchemaService;
    private final DorisConfig dorisConfig;
    private final ObjectMapper objectMapper;
    private final DorisStreamLoadProperties streamLoadProps;
    private final TransactionTemplate transactionTemplate;
    /** Doris Stream Load HTTP client（connect 超时取配置值，实例级复用） */
    private final HttpClient httpClient;
    public ExcelImportService(DwDatasetTableMapper tableMapper,
                              DwDatasetFieldMapper fieldMapper,
                              DorisSchemaServiceImpl dorisSchemaService,
                              DorisConfig dorisConfig,
                              ObjectMapper objectMapper,
                              DorisStreamLoadProperties streamLoadProps,
                              TransactionTemplate transactionTemplate) {
        this.tableMapper = tableMapper;
        this.fieldMapper = fieldMapper;
        this.dorisSchemaService = dorisSchemaService;
        this.dorisConfig = dorisConfig;
        this.objectMapper = objectMapper;
        this.streamLoadProps = streamLoadProps;
        this.transactionTemplate = transactionTemplate;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(streamLoadProps.getConnectTimeoutMs()))
                .build();
    }
    /**
     * 导入结果
     */
    public record ExcelImportResult(String tableName, int rowCount, int fieldCount) {}
    /** 上传文件大小上限：20MB // by [GLM] ZR */
    private static final long MAX_IMPORT_BYTES = 20L * 1024 * 1024;
    /** 解析/写入手动分批大小：每批 ≤1000 行（SEC-022 防全量驻留堆内） */
    private static final int BATCH_SIZE = 1000;
    /**
     * 生成 Excel 导入模板：Sheet1 示例数据（首行=字段名），Sheet2 填写说明。
     * // by [GLM] ZR 数据源 Excel 导入模板下载
     */
    public byte[] generateTemplate() {
        try (java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream()) {
            com.alibaba.excel.EasyExcel.write(out)
                    .sheet("数据导入模板")
                    .head(java.util.List.of(
                            java.util.List.of("日期"), java.util.List.of("产品名称"), java.util.List.of("类别"),
                            java.util.List.of("数量"), java.util.List.of("单价(元)"), java.util.List.of("金额(元)"),
                            java.util.List.of("备注")))
                    .doWrite(java.util.List.of(
                            java.util.List.of("2026-01-01", "示例产品A", "分类一", 120, 9.90, 1188.00, "示例数据，导入前请删除本行及说明页"),
                            java.util.List.of("2026-01-02", "示例产品B", "分类二", 80, 19.90, 1592.00, "文本/数字/日期自动识别"),
                            java.util.List.of("2026-01-03", "示例产品C", "分类一", 45, 5.50, 247.50, "日期建议 yyyy-MM-dd 格式")));
            com.alibaba.excel.EasyExcel.write(out)
                    .sheet("填写说明")
                    .head(java.util.List.of(java.util.List.of("项目"), java.util.List.of("说明")))
                    .doWrite(java.util.List.of(
                            java.util.List.of("首行", "第一行为字段名（导入后成为数据集字段），不能为空、不能重复"),
                            java.util.List.of("字段名", "建议使用中文/字母/数字/下划线，长度≤50 字符"),
                            java.util.List.of("数据行", "第二行起为数据；系统自动推断列类型（文本/整数/小数/日期）"),
                            java.util.List.of("格式", "支持 .xlsx / .xls / .csv，大小≤20MB，建议单文件≤10 万行"),
                            java.util.List.of("导入方式", "在本页选择文件并填写数据集名称后点导入；数据将存入 Doris 生成新数据集"),
                            java.util.List.of("注意", "导入前请删除模板中的示例数据行与本说明页")));
            return out.toByteArray();
        } catch (Exception e) {
            log.error("模板生成失败", e);
            throw new BusinessException("模板生成失败，请稍后重试");
        }
    }
    /** 解析产物：表头 + 数据行（行数受 maxRows 上限约束，堆占用有界） */
    private record ParsedExcel(List<String> headers, List<Map<Integer, String>> dataRows) {}
    /** 阶段A落库的元数据（含已插入 id 列表，供阶段B失败时反向清理与对账） */
    private record ImportMetadata(long tableId, String dorisTableName, String datasetName,
                                  List<Long> fieldIds, int fieldCount, int rowCount) {}
    /**
     * 导入 Excel/CSV 文件（两阶段，无方法级长事务）
     *
     * @param file        上传的文件
     * @param datasetName 数据集名称
     * @param groupId     分组 ID（可为 null）
     * @param operatorId  操作人 ID
     * @return 导入结果
     */
    public ExcelImportResult importFile(MultipartFile file, String datasetName, Long groupId, String operatorId) {
        String filename = validateImportFile(file, datasetName);
        // 3. 【SEC-022 fail-fast】Stream Load 凭据未配置时直接拒绝，不产生任何元数据脏数据
        ensureStreamLoadCredentials();
        // ── 阶段A-1：分批解析（每批≤1000行经监听器回调，总行数上限可配置，无 doReadSync 全量入堆）──
        ParsedExcel parsed = parseFile(file);
        if (parsed.dataRows().isEmpty()) {
            throw new BusinessException("文件至少需要包含表头和一行数据");
        }
        // 4. 推断字段类型
        List<String> inferredTypes = inferFieldTypes(parsed.headers(), parsed.dataRows());
        // ── 阶段A-2：小事务落元数据（表 + 字段），记录已插入 id 列表 ──
        String dorisTableName = generateDorisTableName(datasetName);
        List<DwDatasetField> fields = buildFields(parsed.headers(), inferredTypes);
        ImportMetadata meta = transactionTemplate.execute(status ->
                persistMetadata(datasetName, groupId, filename, dorisTableName, fields, parsed.dataRows().size(), operatorId));
        // ── 阶段B-1（事务已提交）：执行 Doris 建表 DDL；失败反向清理元数据 ──
        createDorisTableOrCleanup(meta, dorisTableName);
        // ── 阶段B-2（事务外）：分批 Stream Load 写入；失败不回滚元数据，标记未同步 + 对账日志 ──
        streamLoadInBatches(meta, dorisTableName, fields, parsed);
        // 5. 更新 dorisSync 标记（导入成功）
        DwDatasetTable table = tableMapper.selectById(meta.tableId());
        if (table != null) {
            table.setDorisSync(1);
            table.setUpdateTime(LocalDateTime.now(TimeZones.CN));
            tableMapper.updateById(table);
        }
        return new ExcelImportResult(dorisTableName, parsed.dataRows().size(), fields.size());
    }

    /**
     * 【S1541 降复杂度】导入文件基础校验：空文件、扩展名、大小限制与数据集名称唯一性，返回原始文件名。
     */
    private String validateImportFile(MultipartFile file, String datasetName) {
        // 1. 校验文件
        if (file == null || file.isEmpty()) {
            throw new BusinessException("上传文件不能为空");
        }
        String filename = file.getOriginalFilename();
        log.info("开始导入 Excel/CSV 文件: {}, 数据集名称: {}", filename, datasetName);
        // 【等保/健壮性】文件基础校验 // by [GLM] ZR
        String lower = filename == null ? "" : filename.toLowerCase();
        if (!lower.endsWith(".xlsx") && !lower.endsWith(".xls") && !lower.endsWith(".csv")) {
            throw new BusinessException("仅支持 .xlsx / .xls / .csv 格式文件");
        }
        if (file.getSize() > MAX_IMPORT_BYTES) {
            throw new BusinessException("文件超过大小限制（最大 20MB）");
        }
        // 2. 检查数据集名称唯一性
        if (tableMapper.selectByName(datasetName) != null) {
            throw new BusinessException("数据集名称已存在：" + datasetName);
        }
        return filename;
    }

    /**
     * 【S1541 降复杂度】阶段B-1：执行 Doris 建表 DDL；失败反向清理导入元数据并抛出友好异常。
     */
    private void createDorisTableOrCleanup(ImportMetadata meta, String dorisTableName) {
        try {
            dorisSchemaService.createDorisTable(meta.tableId());
            log.info("Doris 表创建成功: {}", dorisTableName);
        } catch (Exception e) {
            log.error("Doris 表创建失败, 反向清理导入元数据: tableId={}, dorisTable={}", meta.tableId(), dorisTableName, e);
            cleanupMetadata(meta);
            log.warn("Doris 建表失败: {}", e.getMessage());
            throw new BusinessException("Doris 建表失败，请确认 Doris 服务可用后重试");
        }
    }

    /**
     * 【S1541 降复杂度】阶段B-2：分批 Stream Load 写入 Doris；失败不回滚元数据，
     * 输出对账日志（loadedBatches/totalBatches 计数原样保留）并抛出友好异常。
     */
    private void streamLoadInBatches(ImportMetadata meta, String dorisTableName,
                                     List<DwDatasetField> fields, ParsedExcel parsed) {
        int totalBatches = (parsed.dataRows().size() + BATCH_SIZE - 1) / BATCH_SIZE;
        int loadedBatches = 0;
        try {
            for (int from = 0; from < parsed.dataRows().size(); from += BATCH_SIZE) {
                List<Map<Integer, String>> batch =
                        parsed.dataRows().subList(from, Math.min(from + BATCH_SIZE, parsed.dataRows().size()));
                String jsonData = buildJsonData(fields, batch);
                streamLoadToDoris(dorisTableName, jsonData, batch.size());
                loadedBatches++;
            }
            log.info("Stream Load 完成: table={}, rows={}, batches={}", dorisTableName, parsed.dataRows().size(), totalBatches);
        } catch (BusinessException e) {
            log.error("【对账】Excel 导入 Stream Load 失败：元数据保留、数据集标记未同步(doris_sync=0)，"
                            + "tableId={}, dorisTable={}, 字段ids={}, 已成功批次={}/{}, 原因={}",
                    meta.tableId(), dorisTableName, meta.fieldIds(), loadedBatches, totalBatches, e.getMessage());
            log.warn("数据写入 Doris 失败: {}", e.getMessage());
            throw new BusinessException("数据写入 Doris 失败，导入已中止；数据集已保留并标记为未同步，请稍后重试或联系管理员");
        } catch (Exception e) {
            log.error("【对账】Excel 导入 Stream Load 失败：元数据保留、数据集标记未同步(doris_sync=0)，"
                            + "tableId={}, dorisTable={}, 字段ids={}, 已成功批次={}/{}, 原因={}",
                    meta.tableId(), dorisTableName, meta.fieldIds(), loadedBatches, totalBatches, e.getMessage(), e);
            log.warn("数据写入 Doris 失败: {}", e.getMessage());
            throw new BusinessException("数据写入 Doris 失败，导入已中止；数据集已保留并标记为未同步，请稍后重试或联系管理员");
        }
    }

    /**
     * 【SEC-022】Stream Load 凭据 fail-fast：username/password 任一为空即拒绝导入。
     * 友好提示不泄露缺失项与取值细节（运维侧按配置键排查）。
     */
    private void ensureStreamLoadCredentials() {
        String username = streamLoadProps.getUsername();
        String password = streamLoadProps.getPassword();
        if (username == null || username.isBlank() || password == null || password.isBlank()) {
            log.error("Doris Stream Load 凭据未配置（aidemo.doris.streamload.username / password），拒绝执行 Excel 导入");
            throw new BusinessException("数据导入服务未完成部署配置（Doris 凭据缺失），请联系管理员");
        }
    }
    /**
     * 分批解析 Excel/CSV：EasyExcel 逐行回调（headRowNumber=0，首行即表头），
     * 首行做表头校验，数据行受 maxRows 上限约束（超限立即拒绝，未落任何元数据）。
     */
    private ParsedExcel parseFile(MultipartFile file) {
        List<Map<Integer, String>> dataRows = new ArrayList<>();
        final Map<Integer, String>[] headerHolder = new Map[1];
        final int maxRows = streamLoadProps.getMaxRows();
        try (InputStream in = file.getInputStream()) {
            EasyExcel.read(in, new AnalysisEventListener<Map<Integer, String>>() {
                private int rowIndex = 0;
                @Override
                public void invoke(Map<Integer, String> row, AnalysisContext context) {
                    if (rowIndex++ == 0) {
                        headerHolder[0] = row;
                        return;
                    }
                    if (dataRows.size() >= maxRows) {
                        throw new BusinessException("数据行数超过上限（" + maxRows + " 行），请拆分文件后分批导入");
                    }
                    dataRows.add(row);
                }
                @Override
                public void doAfterAllAnalysed(AnalysisContext context) {
                    // 分批读取结束，无需处理
                }
            }).sheet().headRowNumber(0).doRead();
        } catch (ExcelAnalysisException e) {
            // EasyExcel 会把监听器抛出的异常包装为 ExcelAnalysisException，还原业务语义
            Throwable cause = e.getCause() != null ? e.getCause() : e;
            if (cause instanceof BusinessException be) {
                throw be;
            }
            log.warn("Excel/CSV 解析失败: {}", e.getMessage());
            throw new BusinessException("文件解析失败，请确认为有效的 Excel/CSV 文件");
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            log.warn("Excel/CSV 解析失败: {}", e.getMessage());
            throw new BusinessException("文件解析失败，请确认为有效的 Excel/CSV 文件");
        }
        if (headerHolder[0] == null) {
            throw new BusinessException("文件为空，请参照导入模板填写");
        }
        List<String> headers = validateHeader(headerHolder[0]);
        return new ParsedExcel(headers, dataRows);
    }
    /** 表头校验：非空、≤50 字符、不重复（首行为字段名） // by [GLM] ZR */
    private List<String> validateHeader(Map<Integer, String> headerRow) {
        int columnCount = headerRow.size();
        if (columnCount == 0) {
            throw new BusinessException("首行（表头）为空，请参照导入模板填写");
        }
        List<String> headers = new ArrayList<>(columnCount);
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < columnCount; i++) {
            String header = headerRow.get(i);
            String h = header != null ? header.trim() : "";
            if (h.isEmpty()) {
                throw new BusinessException("第 " + (i + 1) + " 列表头为空，请填写字段名（首行为字段名）");
            }
            if (h.length() > 50) {
                throw new BusinessException("第 " + (i + 1) + " 列表头过长（>50 字符）: " + h.substring(0, 20) + "…");
            }
            if (!seen.add(h.toLowerCase())) {
                throw new BusinessException("表头存在重复字段名: " + h);
            }
            headers.add(h);
        }
        return headers;
    }
    /**
     * 阶段A：小事务持久化元数据（数据集表 + 字段），返回已插入 id 列表供对账/反向清理
     */
    private ImportMetadata persistMetadata(String datasetName, Long groupId, String filename,
                                           String dorisTableName, List<DwDatasetField> fields,
                                           int rowCount, String operatorId) {
        long tableId = IdUtil.nextId();
        DwDatasetTable table = new DwDatasetTable();
        table.setId(tableId);
        table.setName(datasetName);
        table.setGroupId(groupId != null ? groupId : 0L);
        table.setDatasourceId(null);
        table.setType("excel");
        table.setInfo("{\"filename\":\"" + escapeJson(filename != null ? filename : "unknown") + "\"}");
        table.setDorisSync(0);
        table.setDorisTable(dorisTableName);
        table.setCreateBy(operatorId);
        table.setCreateTime(LocalDateTime.now(TimeZones.CN));
        table.setUpdateTime(LocalDateTime.now(TimeZones.CN));
        table.setDeleted(0);
        tableMapper.insert(table);
        List<Long> fieldIds = new ArrayList<>(fields.size());
        for (DwDatasetField field : fields) {
            field.setTableId(tableId);
            fieldIds.add(field.getId());
        }
        fieldMapper.batchInsert(fields);
        log.info("导入元数据已落库: tableId={}, name={}, dorisTable={}, fieldCount={}, rowCount={}",
                tableId, datasetName, dorisTableName, fields.size(), rowCount);
        return new ImportMetadata(tableId, dorisTableName, datasetName, fieldIds, fields.size(), rowCount);
    }
    /** 依据表头 + 类型推断结果构建字段元数据（清洗列名） */
    private List<DwDatasetField> buildFields(List<String> headers, List<String> inferredTypes) {
        List<DwDatasetField> fields = new ArrayList<>(headers.size());
        for (int i = 0; i < headers.size(); i++) {
            String originName = headers.get(i);
            String safeName = sanitizeColumnName(originName, i);
            String sqlType = inferredTypes.get(i);
            int deType = inferDeType(sqlType);
            DwDatasetField field = new DwDatasetField();
            field.setId(IdUtil.nextId());
            field.setOriginName(originName);
            field.setName(safeName);
            field.setGroupType("d");
            field.setType(sqlType);
            field.setComment(originName);
            field.setDeType(deType);
            field.setChecked(1);
            field.setColumnIndex(i);
            fields.add(field);
        }
        return fields;
    }
    /**
     * 【SEC-022 对账】阶段B建表失败时反向清理已写入的元数据（独立小事务，按 tableId 批量删除）。
     * 元数据均归属本导入批次（字段以 tableId 关联），单条集合删除等价于"按已插入 id 列表批量删"，
     * 并把 id 列表写入对账日志；清理失败不掩盖原始异常，留人工核查线索。
     */
    private void cleanupMetadata(ImportMetadata meta) {
        try {
            transactionTemplate.executeWithoutResult(status -> {
                fieldMapper.deleteByTableId(meta.tableId());
                tableMapper.deleteById(meta.tableId());
            });
            log.warn("【对账】已反向清理导入元数据: tableId={}, dorisTable={}, fieldIds={}",
                    meta.tableId(), meta.dorisTableName(), meta.fieldIds());
        } catch (Exception e) {
            log.error("【对账】反向清理导入元数据失败，请人工核查: tableId={}, fieldIds={}, 原因={}",
                    meta.tableId(), meta.fieldIds(), e.getMessage(), e);
        }
    }
    /** Excel 导入 label/表名前缀（S1192） */
    private static final String EXCEL_LABEL_PREFIX = "excel_";
    /**
     * 生成 Doris 表名
     * Doris 表名 regex: ^[a-zA-Z][a-zA-Z0-9-_]*$
     * 不支持中文，非 ASCII 数据集名使用 dw_excel_timestamp 格式
     */
    private String generateDorisTableName(String datasetName) {
        String safe = datasetName.replaceAll("\\W", "")
                .replaceAll("_+", "_")
                .replaceAll("(^_)|(_$)", "");
        if (safe.isEmpty()) {
            // 非 ASCII 名称（如中文），使用 dw_excel_timestamp
            safe = EXCEL_LABEL_PREFIX + System.currentTimeMillis();
        }
        return "dw_" + safe.toLowerCase();
    }
    /**
     * 通过采样数据行推断每个字段的 SQL 类型
     */
    private List<String> inferFieldTypes(List<String> headers, List<Map<Integer, String>> dataRows) {
        int columnCount = headers.size();
        List<String> types = new ArrayList<>(columnCount);
        for (int col = 0; col < columnCount; col++) {
            types.add(inferColumnType(dataRows, col));
        }
        return types;
    }
    /** 按列采样推断类型：全整数→INT、全小数→DOUBLE、其余（含全空）→STRING // by [GLM] CHB S3776 整块提取 */
    private String inferColumnType(List<Map<Integer, String>> dataRows, int col) {
        ColumnFlags flags = sampleColumnFlags(dataRows, col);
        if (!flags.anyNonEmpty()) {
            return "STRING";
        }
        if (flags.allInt()) {
            return "INT";
        }
        return flags.allDouble() ? "DOUBLE" : "STRING";
    }
    /** S1541 拆分辅助：列采样标记（全整数/全小数/非空样本存在）。 // by [GLM] CHB */
    private ColumnFlags sampleColumnFlags(List<Map<Integer, String>> dataRows, int col) {
        boolean allInt = true;
        boolean allDouble = true;
        boolean anyNonEmpty = false;
        for (Map<Integer, String> row : dataRows) {
            String val = row.get(col);
            if (val == null || val.trim().isEmpty()) {
                continue;
            }
            anyNonEmpty = true;
            String trimmed = val.trim();
            if (allInt && !isIntLiteral(trimmed)) {
                allInt = false;
            }
            if (allDouble && !isDoubleLiteral(trimmed)) {
                allDouble = false;
            }
        }
        return new ColumnFlags(allInt, allDouble, anyNonEmpty);
    }
    /** 列采样标记（S1541 参数打包） // by [GLM] CHB */
    private record ColumnFlags(boolean allInt, boolean allDouble, boolean anyNonEmpty) {}
    /** 采样值是否为整数常量 */
    private static boolean isIntLiteral(String value) {
        try {
            Integer.parseInt(value);
            return true;
        } catch (NumberFormatException e) {
            return false;
        }
    }
    /** 采样值是否为浮点常量 */
    private static boolean isDoubleLiteral(String value) {
        try {
            Double.parseDouble(value);
            return true;
        } catch (NumberFormatException e) {
            return false;
        }
    }
    /**
     * SQL 类型 → deType（0=文本, 1=日期, 2=整数, 3=浮点）
     */
    private int inferDeType(String sqlType) {
        if (sqlType == null) {
            return 0;
        }
        return switch (sqlType.toUpperCase()) {
            case "INT", "BIGINT", "SMALLINT", "TINYINT" -> 2;
            case "DOUBLE", "FLOAT", "DECIMAL" -> 3;
            case "DATETIME", "DATE" -> 1;
            default -> 0;
        };
    }
    /**
     * 清洗列名使其符合 Doris SQL 标识符规范
     * Doris 列名 regex: ^[_a-zA-Z@0-9\s/][.a-zA-Z0-9_+-/?@#$%^&*"\s,:]{0,255}$
     * 不支持中文等非 ASCII 字符，非 ASCII 列名统一映射为 col_N
     */
    private String sanitizeColumnName(String name, int index) {
        if (name == null || name.isBlank()) {
            return "col_" + index;
        }
        // 仅保留 ASCII 字母、数字、下划线
        String safe = name.replaceAll("\\W", "_")
                .replaceAll("_+", "_")
                .replaceAll("(^_)|(_$)", "")
                .toLowerCase();
        // 如果清洗后为空或首字符非字母，使用 col_N
        if (safe.isEmpty() || Character.isDigit(safe.charAt(0))) {
            safe = "col_" + index;
        }
        // 检查是否含有非 ASCII 字符（如中文），如果有则整个映射为 col_N
        for (char c : name.toCharArray()) {
            if (c > 127) {
                safe = "col_" + index;
                break;
            }
        }
        return safe;
    }
    /**
     * 将数据行构建为 JSON 数组字符串（用于 Doris Stream Load，单批 ≤1000 行）
     */
    private String buildJsonData(List<DwDatasetField> fields, List<Map<Integer, String>> dataRows) {
        try {
            List<Map<String, Object>> jsonRows = new ArrayList<>(dataRows.size());
            for (Map<Integer, String> row : dataRows) {
                Map<String, Object> jsonRow = new LinkedHashMap<>();
                for (int i = 0; i < fields.size(); i++) {
                    String fieldName = fields.get(i).getName();
                    String rawValue = row.get(i);
                    jsonRow.put(fieldName, rawValue != null ? rawValue.trim() : null);
                }
                jsonRows.add(jsonRow);
            }
            return objectMapper.writeValueAsString(jsonRows);
        } catch (Exception e) {
            log.warn("JSON 数据构建失败: {}", e.getMessage());
            throw new BusinessException("数据转换失败，请检查文件内容格式");
        }
    }
    /**
     * 【SEC-022】Basic 认证头：Base64(username:password)，凭据来自配置注入（替换原硬编码 root 空口令 Basic 头）。
     * 调用前 ensureStreamLoadCredentials 已 fail-fast，此处兜底校验。
     */
    private String basicAuthHeader() {
        String username = streamLoadProps.getUsername();
        String password = streamLoadProps.getPassword();
        if (username == null || username.isBlank() || password == null || password.isBlank()) {
            throw new BusinessException("数据导入服务未完成部署配置（Doris 凭据缺失），请联系管理员");
        }
        String token = username + ":" + password;
        return "Basic " + Base64.getEncoder().encodeToString(token.getBytes(StandardCharsets.UTF_8));
    }
    /**
     * Doris Stream Load 写入（使用 Java HttpClient，connect/read 超时取配置值，支持 307 重定向）。
     * 包级可见仅为单元测试 spy 桩化（真实 HTTP 不在单测内执行）。
     */
    void streamLoadToDoris(String targetTable, String jsonData, long rowCount) throws Exception {
        String authHeader = basicAuthHeader();
        String url = "http://doris-fe:8030/api/" + dorisConfig.getDatabase() + "/" + targetTable + "/_stream_load";
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .timeout(Duration.ofMillis(streamLoadProps.getReadTimeoutMs()))
                .header("Authorization", authHeader)
                .header("label", EXCEL_LABEL_PREFIX + targetTable + "_" + System.currentTimeMillis())
                .header("format", "json")
                .header("strip_outer_array", "true")
                .header("read_json_by_line", "true")
                // Doris Stream Load does not support Expect header, Java 25 HttpClient rejects it
                // .header("Expect", "100-continue")
                .PUT(HttpRequest.BodyPublishers.ofString(jsonData, StandardCharsets.UTF_8))
                .build();
        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
        int statusCode = response.statusCode();
        String body = response.body();
        // Doris FE 返回 307 重定向到 BE 节点
        if (statusCode == 307) {
            String location = response.headers().firstValue("Location").orElse(null);
            if (location == null) {
                throw new BusinessException("Doris Stream Load 重定向响应异常");
            }
            log.debug("Stream Load 307 重定向: {} → {}", url, location);
            HttpRequest redirectRequest = HttpRequest.newBuilder()
                    .uri(URI.create(location))
                    .timeout(Duration.ofMillis(streamLoadProps.getReadTimeoutMs()))
                    .header("Authorization", authHeader)
                    .header("label", EXCEL_LABEL_PREFIX + targetTable + "_" + System.currentTimeMillis())
                    .header("format", "json")
                    .header("strip_outer_array", "true")
                    .header("read_json_by_line", "true")
                    .PUT(HttpRequest.BodyPublishers.ofString(jsonData, StandardCharsets.UTF_8))
                    .build();
            response = httpClient.send(redirectRequest, HttpResponse.BodyHandlers.ofString());
            statusCode = response.statusCode();
            body = response.body();
        }
        if (statusCode != 200) {
            throw new BusinessException("Doris Stream Load 响应异常: HTTP " + statusCode);
        }
        JsonNode result = objectMapper.readTree(body);
        String status = result.has("Status") ? result.get("Status").asText() : "";
        if (!"Success".equalsIgnoreCase(status) && !"Publish Timeout".equalsIgnoreCase(status)) {
            throw new BusinessException("Doris Stream Load 状态异常: " + status);
        }
        log.info("Stream Load 批次完成: table={}, rows={}", targetTable, rowCount);
    }
    /**
     * JSON 字符串值转义
     */
    private String escapeJson(String value) {
        if (value == null) {
            return "";
        }
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}

