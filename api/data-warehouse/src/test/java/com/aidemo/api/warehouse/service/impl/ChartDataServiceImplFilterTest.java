//@AI-GEN:2026-10-14 [NEW] by [GLM] CHB
package com.aidemo.api.warehouse.service.impl;

import com.aidemo.api.warehouse.config.DorisConfig;
import com.aidemo.api.warehouse.entity.DwDatasetField;
import com.aidemo.api.warehouse.entity.DwDatasetTable;
import com.aidemo.api.warehouse.entity.DwDatasource;
import com.aidemo.api.warehouse.mapper.DwDatasetFieldMapper;
import com.aidemo.api.warehouse.mapper.DwDatasetTableMapper;
import com.aidemo.api.warehouse.mapper.DwDatasourceMapper;
import com.aidemo.api.warehouse.provider.BiProvider;
import com.aidemo.api.warehouse.provider.ProviderFactory;
import com.aidemo.api.warehouse.provider.QueryResult;
import com.aidemo.api.warehouse.util.BiSqlValidator;
import com.aidemo.api.warehouse.vo.ChartDataRequest;
import com.aidemo.common.exception.BusinessException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import com.aidemo.api.warehouse.service.SqlParamInjector;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ChartDataServiceImplFilterTest {

    private static final long DATASET_ID = 342816000000000001L;

    @Mock
    private DwDatasetTableMapper tableMapper;
    @Mock
    private DwDatasourceMapper datasourceMapper;
    @Mock
    private DwDatasetFieldMapper fieldMapper;
    @Mock
    private ProviderFactory providerFactory;
    @Mock
    private BiProvider dorisProvider;
    @Mock
    private BiSqlValidator biSqlValidator;
    @Mock
    private DorisConfig dorisConfig;

    @Mock
    private SqlParamInjector sqlParamInjector;

    private ChartDataServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new ChartDataServiceImpl(sqlParamInjector, tableMapper, datasourceMapper, fieldMapper, providerFactory,
                new ObjectMapper(), biSqlValidator, dorisConfig);
    }

    @Test
    void shouldApplyFrontendFilterAliasesToDorisQueryUsingRawDatasetField() {
        configureDorisDataset();
        when(dorisProvider.executeQuery(anyString(), anyString(), anyList(), anyInt()))
                .thenReturn(new QueryResult(List.of(), List.of(), 0));
        when(providerFactory.getProvider("doris")).thenReturn(dorisProvider);

        ChartDataRequest request = request("""
                [{"field":"create_time","op":">=","value":"2026-10-01 00:00:00"},
                 {"field":"create_time","op":"<","value":"2026-10-02 00:00:00"}]
                """);

        service.getChartData(request);

        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<Object>> args = ArgumentCaptor.forClass(List.class);
        verify(dorisProvider).executeQuery(anyString(), sql.capture(), args.capture(), anyInt());
        // 【等保2.0 B3-7】值不再拼接进 SQL，一律 ? 占位 + 参数绑定
        assertTrue(sql.getValue().contains("create_time >= ?"));
        assertTrue(sql.getValue().contains("create_time < ?"));
        assertEquals(List.of("2026-10-01 00:00:00", "2026-10-02 00:00:00"), args.getValue());
    }

    @Test
    void shouldRejectFilterFieldThatDoesNotBelongToDataset() {
        configureDorisDataset();

        ChartDataRequest request = request("[{\"originName\":\"operator_id\",\"operator\":\"=\",\"value\":1}]");

        assertThrows(BusinessException.class, () -> service.getChartData(request));
        verify(dorisProvider, never()).executeQuery(anyString(), anyString(), anyList(), anyInt());
    }

    private void configureDorisDataset() {
        DwDatasetTable table = new DwDatasetTable();
        table.setId(DATASET_ID);
        table.setDatasourceId(22L);
        table.setType("db");
        table.setDorisSync(1);
        table.setDorisTable("doris_ops_log");
        when(tableMapper.selectById(DATASET_ID)).thenReturn(table);

        DwDatasource datasource = new DwDatasource();
        datasource.setType("mysql");
        datasource.setConfiguration("{}");
        when(datasourceMapper.selectById(22L)).thenReturn(datasource);

        DwDatasetField createTime = new DwDatasetField();
        createTime.setOriginName("create_time");
        createTime.setName("创建时间");
        createTime.setType("datetime");
        createTime.setColumnIndex(0);
        when(fieldMapper.selectByTableId(DATASET_ID)).thenReturn(List.of(createTime));

        when(dorisConfig.getDatabase()).thenReturn("datahub");
    }

    private ChartDataRequest request(String customFilter) {
        ChartDataRequest request = new ChartDataRequest();
        request.setTableId(DATASET_ID);
        request.setType("line");
        request.setXAxis("[]");
        request.setYAxis("[]");
        request.setCustomFilter(customFilter);
        request.setResultCount(50);
        return request;
    }
}
