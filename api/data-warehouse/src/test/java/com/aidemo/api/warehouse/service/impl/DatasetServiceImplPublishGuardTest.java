// by [GLM] ZR
package com.aidemo.api.warehouse.service.impl;
import com.aidemo.api.warehouse.client.DataBiClient;
import com.aidemo.api.warehouse.client.MonitorRefClient;
import com.aidemo.api.warehouse.config.DorisConfig;
import com.aidemo.api.warehouse.entity.DwDatasetTable;
import com.aidemo.api.warehouse.entity.DwPublishedApi;
import com.aidemo.api.warehouse.mapper.DwDatasetFieldMapper;
import com.aidemo.api.warehouse.mapper.DwDatasetFieldMetaMapper;
import com.aidemo.api.warehouse.mapper.DwDatasetTableMapper;
import com.aidemo.api.warehouse.mapper.DwDatasourceMapper;
import com.aidemo.api.warehouse.mapper.DwPublishedApiMapper;
import com.aidemo.api.warehouse.provider.ProviderFactory;
import com.aidemo.api.warehouse.service.PublishedApiParamGuard;
import com.aidemo.api.warehouse.service.SqlParamInjector;
import com.aidemo.api.warehouse.util.BiSqlValidator;
import com.aidemo.api.warehouse.vo.DatasetTableRequest;
import com.aidemo.common.exception.BusinessException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
/**
 * 数据集编辑准入：已启用开放接口的数据集不允许新增依赖登录用户上下文的系统注入参数，
 * 历史遗留坏参数（发布校验上线前创建）不阻断改名等无关编辑。
 */
class DatasetServiceImplPublishGuardTest {
    private DwDatasetTableMapper tableMapper;
    private DwDatasourceMapper datasourceMapper;
    private DwPublishedApiMapper publishedApiMapper;
    private DatasetServiceImpl service;
    @BeforeEach
    void setUp() {
        tableMapper = mock(DwDatasetTableMapper.class);
        datasourceMapper = mock(DwDatasourceMapper.class);
        publishedApiMapper = mock(DwPublishedApiMapper.class);
        service = new DatasetServiceImpl(tableMapper, mock(DwDatasetFieldMapper.class), datasourceMapper,
                mock(ProviderFactory.class), new ObjectMapper(), new BiSqlValidator(),
                mock(SqlParamInjector.class), mock(DorisConfig.class), publishedApiMapper,
                new PublishedApiParamGuard(new ObjectMapper()),
                mock(DataBiClient.class), mock(MonitorRefClient.class),
                mock(DwDatasetFieldMetaMapper.class));
    }
    private DwDatasetTable dataset(String info) {
        DwDatasetTable table = new DwDatasetTable();
        table.setId(1L);
        table.setName("资源使用率-自己单位-180天");
        table.setType("sql");
        table.setDatasourceId(100L);
        table.setCreateBy("admin");
        table.setInfo(info);
        return table;
    }
    private DatasetTableRequest request(String info) {
        DatasetTableRequest request = new DatasetTableRequest();
        request.setName("资源使用率-自己单位-180天");
        request.setType("sql");
        request.setDatasourceId(100L);
        request.setInfo(info);
        return request;
    }
    @Test
    @DisplayName("已启用接口：编辑新增 CURRENT_USER_DEPT 参数被拒绝，数据集不落库")
    void blocksAddingUserContextParamWhenApiEnabled() {
        when(tableMapper.selectById(1L)).thenReturn(dataset("{\"params\":[]}"));
        when(publishedApiMapper.selectByDatasetId(1L)).thenReturn(api(1));
        String newInfo = """
                {"params":[{"name":"orgId","type":"numerical","scope":"global","source":"system","systemKey":"CURRENT_USER_DEPT"}]}
                """;
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.update(1L, request(newInfo), "admin"));
        assertEquals(400, ex.getCode());
        assertFalse(ex.getMessage().contains("orgId"));
        verify(tableMapper, never()).updateById(any());
    }
    @Test
    @DisplayName("已启用接口：历史遗留坏参数未变更时允许改名等编辑")
    void allowsUnrelatedEditForLegacyBlockedParam() {
        String legacy = """
                {"params":[{"name":"orgId","type":"numerical","scope":"global","source":"system","systemKey":"CURRENT_USER_DEPT"}]}
                """;
        when(tableMapper.selectById(1L)).thenReturn(dataset(legacy));
        when(publishedApiMapper.selectByDatasetId(1L)).thenReturn(api(1));
        assertDoesNotThrow(() -> service.update(1L, request(legacy), "admin"));
        verify(tableMapper).updateById(any());
    }
    @Test
    @DisplayName("接口已停用：不拦截数据集编辑")
    void allowsEditWhenApiDisabled() {
        when(tableMapper.selectById(1L)).thenReturn(dataset("{\"params\":[]}"));
        when(publishedApiMapper.selectByDatasetId(1L)).thenReturn(api(0));
        String newInfo = """
                {"params":[{"name":"orgId","type":"numerical","scope":"global","source":"system","systemKey":"CURRENT_USER_DEPT"}]}
                """;
        assertDoesNotThrow(() -> service.update(1L, request(newInfo), "admin"));
        verify(tableMapper).updateById(any());
    }
    private DwPublishedApi api(int status) {
        DwPublishedApi api = new DwPublishedApi();
        api.setId(9L);
        api.setDatasetId(1L);
        api.setStatus(status);
        return api;
    }
}
