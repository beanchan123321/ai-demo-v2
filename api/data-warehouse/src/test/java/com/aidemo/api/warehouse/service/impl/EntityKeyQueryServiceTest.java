package com.aidemo.api.warehouse.service.impl;

import com.aidemo.api.warehouse.config.DorisReadOnlyJdbcClient;
import com.aidemo.api.warehouse.entity.DwDatasetField;
import com.aidemo.api.warehouse.entity.DwDatasetTable;
import com.aidemo.api.warehouse.mapper.DwDatasetFieldMapper;
import com.aidemo.api.warehouse.mapper.DwDatasetTableMapper;
import com.aidemo.api.warehouse.service.AiDataQueryService;
import com.aidemo.api.warehouse.vo.EntityQueryDtos;
import com.aidemo.common.exception.BusinessException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EntityKeyQueryServiceTest {

    @Mock
    private DwDatasetTableMapper tableMapper;
    @Mock
    private DwDatasetFieldMapper fieldMapper;
    @Mock
    private DorisReadOnlyJdbcClient dorisClient;
    @Mock
    private JdbcTemplate jdbcTemplate;
    @Mock
    private AiDataQueryService aiDataQueryService;

    private EntityKeyQueryService service;

    @BeforeEach
    void setUp() {
        service = new EntityKeyQueryService(tableMapper, fieldMapper, dorisClient, aiDataQueryService);
    }

    private void mockDorisDataset(long datasetId, String dorisTable, String... cols) {
        DwDatasetTable table = new DwDatasetTable();
        table.setId(datasetId);
        table.setDorisTable(dorisTable);
        when(tableMapper.selectById(datasetId)).thenReturn(table);

        List<DwDatasetField> fields = new ArrayList<>();
        for (String col : cols) {
            DwDatasetField f = new DwDatasetField();
            f.setOriginName(col);
            f.setName(col);
            fields.add(f);
        }
        when(fieldMapper.selectByTableId(datasetId)).thenReturn(fields);
    }

    @Test
    void queryOver500IdsShouldSplitIntoBatchesAndUseParameterizedSql() {
        mockDorisDataset(10L, "ads.sku_inventory", "sku_id", "stock", "dept_id");
        when(dorisClient.getJdbcTemplate()).thenReturn(jdbcTemplate);
        when(jdbcTemplate.queryForList(anyString(), any(Object[].class)))
                .thenReturn(List.of(Map.of("sku_id", "SKU-1", "stock", 42)));

        List<String> ids = IntStream.rangeClosed(1, 1200).mapToObj(i -> "SKU-" + i).toList();
        EntityQueryDtos.EntityQueryReq req = new EntityQueryDtos.EntityQueryReq(
                "ds:10", "sku_id", ids, List.of("sku_id", "stock"),
                new EntityQueryDtos.RowScope("dept_id", List.of("100", "200"), true), 2);

        EntityQueryDtos.EntityQueryResult res = service.query(req);

        assertEquals(3, res.batches());
        assertEquals(1200, res.requestedIds());
        assertEquals(1, res.matchedIds());
        assertEquals(1199, res.missingIds());
        assertEquals(3, res.totalRows());
        assertEquals(2, res.topRows().size());
        assertTrue(res.parameterized());

        ArgumentCaptor<String> sqlCap = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<Object[]> argsCap = ArgumentCaptor.forClass(Object[].class);
        verify(jdbcTemplate, times(3)).queryForList(sqlCap.capture(), argsCap.capture());

        List<String> sqls = sqlCap.getAllValues();
        List<Object[]> allArgs = argsCap.getAllValues();
        assertTrue(sqls.get(0).contains("WHERE `sku_id` IN ("));
        assertTrue(sqls.get(0).contains("AND (`dept_id` IN (?,?) OR `dept_id` IS NULL)"));
        assertFalse(sqls.get(0).contains("SKU-1"), "主键值严禁拼接到 SQL 字符串中");
        assertEquals(502, allArgs.get(0).length); // 500 ids + 2 scope values
        assertEquals(502, allArgs.get(1).length);
        assertEquals(202, allArgs.get(2).length); // 200 ids + 2 scope values
    }

    @Test
    void illegalPkColumnShouldBeRejected() {
        mockDorisDataset(10L, "ads.sku_inventory", "sku_id", "stock");
        EntityQueryDtos.EntityQueryReq req = new EntityQueryDtos.EntityQueryReq(
                "ds:10", "sku_id; DROP TABLE x", List.of("SKU-1"), null, null, null);
        assertThrows(BusinessException.class, () -> service.query(req));
    }

    @Test
    void invalidDatasetFormatShouldBeRejected() {
        EntityQueryDtos.EntityQueryReq req = new EntityQueryDtos.EntityQueryReq(
                "10", "sku_id", List.of("SKU-1"), null, null, null);
        assertThrows(BusinessException.class, () -> service.query(req));
    }

    @Test
    void allBlankIdsShouldBeRejected() {
        mockDorisDataset(10L, "ads.sku_inventory", "sku_id", "stock");
        EntityQueryDtos.EntityQueryReq req = new EntityQueryDtos.EntityQueryReq(
                "ds:10", "sku_id", List.of("  ", ""), null, null, null);
        assertThrows(BusinessException.class, () -> service.query(req));
    }
}
