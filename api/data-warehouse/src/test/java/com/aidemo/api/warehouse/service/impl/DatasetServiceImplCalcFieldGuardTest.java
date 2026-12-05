// by [GLM] CHB - SEC-010 计算字段 AST 校验接入与试算 SQL 包裹回归测试
package com.aidemo.api.warehouse.service.impl;
import com.aidemo.api.warehouse.client.DataBiClient;
import com.aidemo.api.warehouse.client.MonitorRefClient;
import com.aidemo.api.warehouse.config.DorisConfig;
import com.aidemo.api.warehouse.entity.DwDatasetField;
import com.aidemo.api.warehouse.entity.DwDatasetTable;
import com.aidemo.api.warehouse.entity.DwDatasource;
import com.aidemo.api.warehouse.mapper.DwDatasetFieldMapper;
import com.aidemo.api.warehouse.mapper.DwDatasetFieldMetaMapper;
import com.aidemo.api.warehouse.mapper.DwDatasetTableMapper;
import com.aidemo.api.warehouse.mapper.DwDatasourceMapper;
import com.aidemo.api.warehouse.mapper.DwPublishedApiMapper;
import com.aidemo.api.warehouse.provider.BiProvider;
import com.aidemo.api.warehouse.provider.ProviderFactory;
import com.aidemo.api.warehouse.provider.QueryResult;
import com.aidemo.api.warehouse.service.PublishedApiParamGuard;
import com.aidemo.api.warehouse.service.SqlParamInjector;
import com.aidemo.api.warehouse.util.BiSqlValidator;
import com.aidemo.api.warehouse.vo.DatasetCalcFieldRequest;
import com.aidemo.common.exception.BusinessException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import java.util.List;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
/**
 * SEC-010：计算字段表达式校验由 contains 黑名单改为 BiSqlValidator AST 白名单；
 * 试算 SQL 改为「SELECT (表达式) FROM ( 原SQL先过校验器 ) t LIMIT 1」。本集固定两处回归。
 */
class DatasetServiceImplCalcFieldGuardTest {
    private DwDatasetTableMapper tableMapper;
    private DwDatasetFieldMapper fieldMapper;
    private DwDatasourceMapper datasourceMapper;
    private ProviderFactory providerFactory;
    private DatasetServiceImpl service;
    @BeforeEach
    void setUp() {
        tableMapper = mock(DwDatasetTableMapper.class);
        fieldMapper = mock(DwDatasetFieldMapper.class);
        datasourceMapper = mock(DwDatasourceMapper.class);
        providerFactory = mock(ProviderFactory.class);
        service = new DatasetServiceImpl(tableMapper, fieldMapper, datasourceMapper, providerFactory,
                new ObjectMapper(), new BiSqlValidator(), mock(SqlParamInjector.class),
                mock(DorisConfig.class), mock(DwPublishedApiMapper.class),
                new PublishedApiParamGuard(new ObjectMapper()),
                mock(DataBiClient.class), mock(MonitorRefClient.class),
                mock(DwDatasetFieldMetaMapper.class));
    }
    private DatasetCalcFieldRequest request(Long tableId, String expression) {
        DatasetCalcFieldRequest request = new DatasetCalcFieldRequest();
        request.setTableId(tableId);
        request.setName("calc_x");
        request.setExpression(expression);
        return request;
    }
    private DwDatasetTable table(String type, String info) {
        DwDatasetTable table = new DwDatasetTable();
        table.setId(9L);
        table.setType(type);
        table.setInfo(info);
        table.setDatasourceId(100L);
        return table;
    }
    @Test
    @DisplayName("SEC-010 原黑名单绕过样本 \"( select\\n 1)\" 在保存入口即被 AST 校验拒绝")
    void saveCalcFieldRejectsBypassSample() {
        when(tableMapper.selectById(9L)).thenReturn(table("db", "{\"table\":\"dw_user\"}"));
        assertThrows(BusinessException.class,
                () -> service.saveCalcField(request(9L, "( select\n 1)")));
        verifyNoInteractions(fieldMapper);
    }
    @Test
    @DisplayName("SEC-010 试算入口拒绝 SLEEP 等白名单外函数")
    void validateCalcFieldRejectsDangerousFunction() {
        when(tableMapper.selectById(9L)).thenReturn(table("db", "{\"table\":\"dw_user\"}"));
        assertThrows(BusinessException.class,
                () -> service.validateCalcField(request(9L, "SLEEP(1)")));
    }
    @Test
    @DisplayName("SEC-010 SQL 数据集试算：原 SQL 先过校验器再包裹为派生表，外层 LIMIT 1")
    void trialSqlDatasetWrapsValidatedSourceSql() {
        when(tableMapper.selectById(9L)).thenReturn(
                table("sql", "{\"sql\":\"SELECT id FROM dw_user\"}"));
        DwDatasource ds = new DwDatasource();
        ds.setType("mysql");
        ds.setConfiguration("{}");
        when(datasourceMapper.selectById(100L)).thenReturn(ds);
        BiProvider provider = mock(BiProvider.class);
        when(providerFactory.getProvider("mysql")).thenReturn(provider);
        when(provider.executeQuery(anyString(), anyString(), eq(1)))
                .thenReturn(new QueryResult(List.of(), List.of(Map.of("calc_result", 2)), 1L));
        // 走更新分支（request.id 非空）避开 IdUtil 静态雪花依赖
        DatasetCalcFieldRequest updateRequest = request(9L, "1+1");
        updateRequest.setId(77L);
        DwDatasetField existing = new DwDatasetField();
        existing.setId(77L);
        existing.setTableId(9L);
        existing.setExtField(1);
        when(fieldMapper.selectById(77L)).thenReturn(existing);
        service.saveCalcField(updateRequest);
        ArgumentCaptor<String> sqlCaptor = ArgumentCaptor.forClass(String.class);
        verify(provider).executeQuery(anyString(), sqlCaptor.capture(), eq(1));
        String executedSql = sqlCaptor.getValue();
        assertEquals("SELECT (1+1) AS calc_result FROM (SELECT id FROM dw_user) t LIMIT 1",
                executedSql);
    }
    @Test
    @DisplayName("SEC-010 SQL 数据集原 SQL 含系统库时试算被校验器拒绝，不落库")
    void trialRejectsSystemSchemaSourceSql() {
        when(tableMapper.selectById(9L)).thenReturn(
                table("sql", "{\"sql\":\"SELECT * FROM information_schema.tables\"}"));
        assertThrows(BusinessException.class,
                () -> service.saveCalcField(request(9L, "1+1")));
        verify(fieldMapper, never()).batchInsert(any());
    }
    @Test
    @DisplayName("SEC-010 Doris 表名标识符白名单：非法物化表名拒绝")
    void trialRejectsIllegalDorisTableName() {
        DwDatasetTable evil = table("db", "{\"table\":\"dw_user\"}");
        evil.setDorisTable("mat`t--");
        when(tableMapper.selectById(9L)).thenReturn(evil);
        assertThrows(BusinessException.class,
                () -> service.saveCalcField(request(9L, "1+1")));
        verify(fieldMapper, never()).batchInsert(any());
    }
}
