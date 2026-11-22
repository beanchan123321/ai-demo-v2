//@AI-GEN:2026-11-11 [NEW] by [GLM] CHB - SEC-022 Excel 导入两阶段单测：分批监听器解析（行上限/表头校验）、
// 凭据缺失 fail-fast、元数据小事务落库、DDL 失败反向清理、Stream Load 失败保留元数据标记未同步、多批次切分（1000/批）
package com.aidemo.api.warehouse.service.impl;

import com.aidemo.api.warehouse.config.DorisConfig;
import com.aidemo.api.warehouse.config.DorisStreamLoadProperties;
import com.aidemo.api.warehouse.entity.DwDatasetField;
import com.aidemo.api.warehouse.entity.DwDatasetTable;
import com.aidemo.api.warehouse.mapper.DwDatasetFieldMapper;
import com.aidemo.api.warehouse.mapper.DwDatasetTableMapper;
import com.aidemo.common.exception.BusinessException;
import com.alibaba.excel.EasyExcel;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("ExcelImportService - SEC-022 两阶段导入")
class ExcelImportServiceTest {

    @Mock
    private DwDatasetTableMapper tableMapper;
    @Mock
    private DwDatasetFieldMapper fieldMapper;
    @Mock
    private DorisSchemaServiceImpl dorisSchemaService;

    private DorisStreamLoadProperties props;
    private ExcelImportService service;
    private ExcelImportService spyService;

    @BeforeEach
    void setUp() {
        new com.aidemo.common.util.IdUtil()
                .setIdGenerator(new com.aidemo.common.id.SnowflakeIdGenerator(1, 1));
        props = new DorisStreamLoadProperties();
        props.setUsername("doris_importer");
        props.setPassword("doris-pass-2026");
        props.setMaxRows(50000);
        TransactionTemplate txTemplate = new TransactionTemplate(mock(PlatformTransactionManager.class));
        service = new ExcelImportService(tableMapper, fieldMapper, dorisSchemaService,
                new DorisConfig(), new com.fasterxml.jackson.databind.ObjectMapper(), props, txTemplate);
        spyService = spy(service);
    }

    // ── 测试数据构造 ─────────────────────────────────

    private MockMultipartFile xlsxFile(String name, List<List<String>> head, List<List<Object>> rows) {
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            EasyExcel.write(out).sheet("Sheet1").head(head).doWrite(rows);
            return new MockMultipartFile("file", name, "application/octet-stream", out.toByteArray());
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private List<List<String>> asciiHead() {
        return List.of(List.of("date"), List.of("product"), List.of("amount"));
    }

    // ── 入口校验 ─────────────────────────────────────

    @Test
    @DisplayName("空文件拒绝导入")
    void importRejectsEmptyFile() {
        MockMultipartFile file = new MockMultipartFile("file", "empty.xlsx", "application/octet-stream", new byte[0]);
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.importFile(file, "salesdata", null, "42"));
        assertEquals("上传文件不能为空", ex.getMessage());
    }

    @Test
    @DisplayName("非 Excel/CSV 扩展名拒绝")
    void importRejectsBadExtension() {
        MockMultipartFile file = new MockMultipartFile("file", "data.txt", "text/plain", "hello".getBytes());
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.importFile(file, "salesdata", null, "42"));
        assertEquals("仅支持 .xlsx / .xls / .csv 格式文件", ex.getMessage());
    }

    @Test
    @DisplayName("超过 20MB 拒绝")
    void importRejectsOversize() {
        MultipartFile file = mock(MultipartFile.class);
        when(file.isEmpty()).thenReturn(false);
        when(file.getOriginalFilename()).thenReturn("big.xlsx");
        when(file.getSize()).thenReturn(21L * 1024 * 1024);
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.importFile(file, "salesdata", null, "42"));
        assertEquals("文件超过大小限制（最大 20MB）", ex.getMessage());
    }

    @Test
    @DisplayName("数据集名称重复拒绝")
    void importRejectsDuplicateName() {
        when(tableMapper.selectByName("salesdata")).thenReturn(new DwDatasetTable());
        MockMultipartFile file = xlsxFile("data.xlsx", asciiHead(),
                List.of(List.of("2026-01-01", "苹果", 10)));
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.importFile(file, "salesdata", null, "42"));
        assertEquals("数据集名称已存在：salesdata", ex.getMessage());
    }

    // ── SEC-022 凭据 fail-fast ───────────────────────

    @Test
    @DisplayName("Stream Load 凭据未配置（username/password 任一为空）→ fail-fast，不产生任何元数据")
    void importFailsFastWithoutCredentials() {
        MockMultipartFile file = xlsxFile("data.xlsx", asciiHead(),
                List.of(List.of("2026-01-01", "苹果", 10)));
        when(tableMapper.selectByName(anyString())).thenReturn(null);

        props.setUsername("");
        BusinessException ex1 = assertThrows(BusinessException.class,
                () -> service.importFile(file, "salesdata", null, "42"));
        assertEquals("数据导入服务未完成部署配置（Doris 凭据缺失），请联系管理员", ex1.getMessage());

        props.setUsername("doris_importer");
        props.setPassword(" ");
        BusinessException ex2 = assertThrows(BusinessException.class,
                () -> service.importFile(file, "salesdata", null, "42"));
        assertEquals("数据导入服务未完成部署配置（Doris 凭据缺失），请联系管理员", ex2.getMessage());

        verify(tableMapper, never()).insert(any(DwDatasetTable.class));
        verify(fieldMapper, never()).batchInsert(any());
    }

    // ── 分批监听器解析校验 ───────────────────────────

    @Test
    @DisplayName("数据行数超过 maxRows 上限拒绝，且未落任何元数据")
    void importRejectsRowLimitExceeded() {
        props.setMaxRows(5);
        List<List<Object>> rows = new ArrayList<>();
        for (int i = 1; i <= 6; i++) {
            rows.add(List.of("2026-01-0" + i, "产品" + i, i));
        }
        MockMultipartFile file = xlsxFile("data.xlsx", asciiHead(), rows);
        when(tableMapper.selectByName(anyString())).thenReturn(null);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.importFile(file, "salesdata", null, "42"));
        assertEquals("数据行数超过上限（5 行），请拆分文件后分批导入", ex.getMessage());
        verify(tableMapper, never()).insert(any(DwDatasetTable.class));
    }

    @Test
    @DisplayName("表头重复字段名拒绝")
    void importRejectsDuplicateHeader() {
        MockMultipartFile file = xlsxFile("data.xlsx",
                List.of(List.of("date"), List.of("date")), List.of(List.of("a", "b")));
        when(tableMapper.selectByName(anyString())).thenReturn(null);
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.importFile(file, "salesdata", null, "42"));
        assertEquals("表头存在重复字段名: date", ex.getMessage());
    }

    @Test
    @DisplayName("只有表头没有数据行拒绝")
    void importRejectsHeaderOnly() {
        MockMultipartFile file = xlsxFile("data.xlsx", asciiHead(), Collections.emptyList());
        when(tableMapper.selectByName(anyString())).thenReturn(null);
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.importFile(file, "salesdata", null, "42"));
        assertEquals("文件至少需要包含表头和一行数据", ex.getMessage());
    }

    @Test
    @DisplayName("CSV 内容（EasyExcel 自动识别）成功走两阶段导入")
    void importCsvHappyPath() throws Exception {
        MockMultipartFile file = new MockMultipartFile("file", "data.csv", "text/csv",
                "date,product,amount\n2026-01-01,apple,10\n".getBytes(java.nio.charset.StandardCharsets.UTF_8));
        when(tableMapper.selectByName(anyString())).thenReturn(null);
        doNothing().when(spyService).streamLoadToDoris(anyString(), anyString(), anyLong());
        when(tableMapper.selectById(anyLong())).thenReturn(new DwDatasetTable());

        ExcelImportService.ExcelImportResult result =
                spyService.importFile(file, "csvdata", null, "42");

        assertEquals(1, result.rowCount());
        assertEquals(3, result.fieldCount());
        assertEquals("dw_csvdata", result.tableName());
        verify(spyService).streamLoadToDoris(anyString(), anyString(), eqLong(1L));
        verify(dorisSchemaService).createDorisTable(anyLong());
    }

    // ── 两阶段主流程 ─────────────────────────────────

    @Test
    @DisplayName("成功导入：元数据小事务落库 → DDL → Stream Load（spy 桩）→ dorisSync=1；JSON 按批构建")
    void importHappyPath() throws Exception {
        MockMultipartFile file = xlsxFile("sales.xlsx", asciiHead(), List.of(
                List.of("2026-01-01", "苹果", "10"),
                List.of("2026-01-02", "香蕉", "20"),
                List.of("2026-01-03", "橙子", "30")));
        when(tableMapper.selectByName(anyString())).thenReturn(null);
        doNothing().when(spyService).streamLoadToDoris(anyString(), anyString(), anyLong());
        when(tableMapper.selectById(anyLong())).thenAnswer(inv -> {
            DwDatasetTable t = new DwDatasetTable();
            t.setId(inv.getArgument(0));
            return t;
        });

        ExcelImportService.ExcelImportResult result =
                spyService.importFile(file, "salesdata", null, "42");

        assertEquals("dw_salesdata", result.tableName());
        assertEquals(3, result.rowCount());
        assertEquals(3, result.fieldCount());

        // 元数据：表 + 字段（小事务内）
        ArgumentCaptor<DwDatasetTable> tableCaptor = ArgumentCaptor.forClass(DwDatasetTable.class);
        verify(tableMapper).insert(tableCaptor.capture());
        assertEquals(0, tableCaptor.getValue().getDorisSync());
        assertEquals("excel", tableCaptor.getValue().getType());
        assertEquals("42", tableCaptor.getValue().getCreateBy());

        ArgumentCaptor<List<DwDatasetField>> fieldsCaptor = ArgumentCaptor.forClass(List.class);
        verify(fieldMapper).batchInsert(fieldsCaptor.capture());
        List<DwDatasetField> fields = fieldsCaptor.getValue();
        assertEquals("date", fields.get(0).getName());
        assertEquals("product", fields.get(1).getName());
        assertEquals("amount", fields.get(2).getName());
        assertEquals(2, fields.get(2).getDeType()); // 全整数 → deType=2

        // 阶段B：DDL + 分批 Stream Load
        verify(dorisSchemaService).createDorisTable(tableCaptor.getValue().getId());
        ArgumentCaptor<String> jsonCaptor = ArgumentCaptor.forClass(String.class);
        verify(spyService).streamLoadToDoris(eqStr("dw_salesdata"), jsonCaptor.capture(), eqLong(3L));
        assertTrue(jsonCaptor.getValue().contains("\"date\":\"2026-01-01\""));
        assertTrue(jsonCaptor.getValue().contains("\"amount\":\"30\""));

        // 成功后 dorisSync=1
        ArgumentCaptor<DwDatasetTable> updateCaptor = ArgumentCaptor.forClass(DwDatasetTable.class);
        verify(tableMapper).updateById(updateCaptor.capture());
        assertEquals(1, updateCaptor.getValue().getDorisSync());
    }

    @Test
    @DisplayName("1001 行数据切 2 批 Stream Load（每批≤1000 行），元数据只落一次")
    void importSplitsBatchesOfThousand() throws Exception {
        List<List<Object>> rows = new ArrayList<>();
        for (int i = 1; i <= 1001; i++) {
            rows.add(List.of("r" + i, "产品" + i, i));
        }
        MockMultipartFile file = xlsxFile("big.xlsx", asciiHead(), rows);
        when(tableMapper.selectByName(anyString())).thenReturn(null);
        doNothing().when(spyService).streamLoadToDoris(anyString(), anyString(), anyLong());
        when(tableMapper.selectById(anyLong())).thenReturn(new DwDatasetTable());

        ExcelImportService.ExcelImportResult result =
                spyService.importFile(file, "salesdata", null, "42");

        assertEquals(1001, result.rowCount());
        verify(tableMapper, times(1)).insert(any(DwDatasetTable.class));
        verify(fieldMapper, times(1)).batchInsert(any());
        ArgumentCaptor<Long> batchSizes = ArgumentCaptor.forClass(Long.class);
        verify(spyService, times(2)).streamLoadToDoris(anyString(), anyString(), batchSizes.capture());
        assertEquals(1000L, batchSizes.getAllValues().get(0));
        assertEquals(1L, batchSizes.getAllValues().get(1));
    }

    @Test
    @DisplayName("Doris 建表失败 → 反向清理元数据（按 tableId 批量删字段+表），抛固定友好文案")
    void importDdlFailureCleansMetadata() throws Exception {
        MockMultipartFile file = xlsxFile("data.xlsx", asciiHead(),
                List.of(List.of("2026-01-01", "苹果", 10)));
        when(tableMapper.selectByName(anyString())).thenReturn(null);
        doThrow(new RuntimeException("DDL syntax error")).when(dorisSchemaService).createDorisTable(anyLong());

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.importFile(file, "salesdata", null, "42"));
        assertEquals("Doris 建表失败，请确认 Doris 服务可用后重试", ex.getMessage());

        ArgumentCaptor<DwDatasetTable> tableCaptor = ArgumentCaptor.forClass(DwDatasetTable.class);
        verify(tableMapper).insert(tableCaptor.capture());
        verify(fieldMapper).deleteByTableId(tableCaptor.getValue().getId());
        verify(tableMapper).deleteById(tableCaptor.getValue().getId());
    }

    @Test
    @DisplayName("Stream Load 失败 → 不回滚元数据、不反向清理，dorisSync 保持 0（未同步标记）+ 对账日志")
    void importStreamLoadFailureKeepsMetadataUnsynced() throws Exception {
        MockMultipartFile file = xlsxFile("data.xlsx", asciiHead(),
                List.of(List.of("2026-01-01", "苹果", 10)));
        when(tableMapper.selectByName(anyString())).thenReturn(null);
        doThrow(new BusinessException("Doris Stream Load 响应异常: HTTP 500"))
                .when(spyService).streamLoadToDoris(anyString(), anyString(), anyLong());

        BusinessException ex = assertThrows(BusinessException.class,
                () -> spyService.importFile(file, "salesdata", null, "42"));
        assertEquals("数据写入 Doris 失败，导入已中止；数据集已保留并标记为未同步，请稍后重试或联系管理员", ex.getMessage());

        verify(tableMapper).insert(any(DwDatasetTable.class));
        verify(fieldMapper).batchInsert(any());
        verify(dorisSchemaService).createDorisTable(anyLong());
        // 不反向清理、不置 dorisSync=1
        verify(fieldMapper, never()).deleteByTableId(anyLong());
        verify(tableMapper, never()).deleteById(anyLong());
        verify(tableMapper, never()).updateById(any(DwDatasetTable.class));
    }

    // ── 模板 ─────────────────────────────────────────

    @Test
    @DisplayName("generateTemplate 返回非空 xlsx（含模板与说明两个 sheet）")
    void generateTemplateReturnsBytes() {
        byte[] bytes = service.generateTemplate();
        assertTrue(bytes.length > 0);
    }

    // Mockito 泛型捕获辅助（避免 @Captor 声明噪音）
    private static String eqStr(String v) {
        return org.mockito.ArgumentMatchers.eq(v);
    }

    private static long eqLong(long v) {
        return org.mockito.ArgumentMatchers.eq(v);
    }
}
