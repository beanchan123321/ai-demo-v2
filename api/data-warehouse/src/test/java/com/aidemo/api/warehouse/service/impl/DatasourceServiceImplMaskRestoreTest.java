//@AI-GEN:2026-11-11 [NEW] by [GLM] CHB - N4 闭环单测：update 带 apiDefinitions[].auth/headers 掩码值时，
// mergeMaskedConfiguration 用库中真值回填，真实凭据不被 "******" 覆盖
package com.aidemo.api.warehouse.service.impl;

import com.aidemo.api.warehouse.entity.DwDatasource;
import com.aidemo.api.warehouse.mapper.DwDatasetTableMapper;
import com.aidemo.api.warehouse.mapper.DwDatasourceMapper;
import com.aidemo.api.warehouse.provider.BiProvider;
import com.aidemo.api.warehouse.provider.CheckResult;
import com.aidemo.api.warehouse.provider.ProviderFactory;
import com.aidemo.api.warehouse.provider.SshTunnelManager;
import com.aidemo.api.warehouse.support.DatasourceAccessGuard;
import com.aidemo.api.warehouse.vo.DatasourceRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@DisplayName("DatasourceServiceImpl - 掩码配置合并还原（N4 auth 闭环）")
class DatasourceServiceImplMaskRestoreTest {

    private static final long DS_ID = 700000000000000002L;
    private static final String MASK = "******";

    /** 库中真实配置（auth 凭据 + 敏感 header） */
    private static final String DB_CONFIG = """
            {"apiDefinitions":[{"name":"接口A","url":"http://example.internal/api",
              "headers":{"Authorization":"Bearer real-token","Accept":"application/json"},
              "auth":{"type":"oauth2","keyValue":"real-kv","clientSecret":"real-cs","grantType":"client_credentials"}}]}
            """;

    /** 前端编辑回传：凭据为掩码，Accept 有正常修改 */
    private static final String REQUEST_CONFIG = """
            {"apiDefinitions":[{"name":"接口A","url":"http://example.internal/api",
              "headers":{"Authorization":"%s","Accept":"application/xml"},
              "auth":{"type":"oauth2","keyValue":"%s","clientSecret":"%s","grantType":"client_credentials"}}]}
            """.formatted(MASK, MASK, MASK);

    @Mock
    private DwDatasourceMapper datasourceMapper;
    @Mock
    private DwDatasetTableMapper datasetTableMapper;
    @Mock
    private ProviderFactory providerFactory;
    @Mock
    private SshTunnelManager sshTunnelManager;
    @Mock
    private BiProvider biProvider;
    @Mock
    private DatasourceAccessGuard accessGuard;

    private DatasourceServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new DatasourceServiceImpl(datasourceMapper, datasetTableMapper, providerFactory,
                sshTunnelManager, accessGuard);
    }

    @Test
    @DisplayName("update：headers.Authorization 与 auth.keyValue/clientSecret 的掩码值还原为库中真值，其余修改保留")
    void updateRestoresMaskedAuthAndHeaders() {
        DwDatasource existing = new DwDatasource();
        existing.setId(DS_ID);
        existing.setName("旧名");
        existing.setType("api");
        existing.setConfiguration(DB_CONFIG);
        existing.setCreateBy("alice");
        when(datasourceMapper.selectById(DS_ID)).thenReturn(existing);
        doNothing().when(accessGuard).assureWriteAccess("alice", "42", "alice");
        when(datasourceMapper.selectByNameAndType(anyString(), anyString())).thenReturn(null);
        when(providerFactory.getProvider("api")).thenReturn(biProvider);
        when(biProvider.checkStatus(anyString())).thenReturn(CheckResult.ok("1.0"));

        DatasourceRequest request = new DatasourceRequest();
        request.setId(DS_ID);
        request.setName("接口数据源-改");
        request.setType("api");
        request.setConfiguration(REQUEST_CONFIG);

        service.update(DS_ID, request, "42", "alice");

        ArgumentCaptor<DwDatasource> captor = ArgumentCaptor.forClass(DwDatasource.class);
        verify(datasourceMapper).updateById(captor.capture());
        String merged = captor.getValue().getConfiguration();

        // 掩码值还原为库中真值（连接测试与落库均用真值）
        assertTrue(merged.contains("Bearer real-token"), "Authorization 掩码应还原: " + merged);
        assertTrue(merged.contains("real-kv"), "auth.keyValue 掩码应还原: " + merged);
        assertTrue(merged.contains("real-cs"), "auth.clientSecret 掩码应还原: " + merged);
        assertFalse(merged.contains(MASK), "合并后不应残留掩码哨兵: " + merged);
        // 非敏感修改保留
        assertTrue(merged.contains("application/xml"), "用户的正常修改应保留: " + merged);
        // 连接测试使用还原后的真实配置
        verify(biProvider).checkStatus(anyString());
    }

    @Test
    @DisplayName("update：掩码字段在库中不存在时保持掩码原样（不产生 NPE/回填错位）")
    void updateKeepsMaskWhenDbFieldAbsent() {
        DwDatasource existing = new DwDatasource();
        existing.setId(DS_ID);
        existing.setName("旧名");
        existing.setType("api");
        existing.setConfiguration("{\"apiDefinitions\":[{\"name\":\"A\",\"auth\":{\"type\":\"none\"}}]}");
        existing.setCreateBy("alice");
        when(datasourceMapper.selectById(DS_ID)).thenReturn(existing);
        doNothing().when(accessGuard).assureWriteAccess("alice", "42", "alice");
        when(datasourceMapper.selectByNameAndType(anyString(), anyString())).thenReturn(null);
        when(providerFactory.getProvider("api")).thenReturn(biProvider);
        when(biProvider.checkStatus(anyString())).thenReturn(CheckResult.ok("1.0"));

        DatasourceRequest request = new DatasourceRequest();
        request.setId(DS_ID);
        request.setName("接口数据源-改");
        request.setType("api");
        request.setConfiguration("{\"apiDefinitions\":[{\"name\":\"A\",\"auth\":{\"type\":\"none\",\"keyValue\":\"" + MASK + "\"}}]}");

        assertDoesNotThrow(() -> service.update(DS_ID, request, "42", "alice"));

        ArgumentCaptor<DwDatasource> captor = ArgumentCaptor.forClass(DwDatasource.class);
        verify(datasourceMapper).updateById(captor.capture());
        assertTrue(captor.getValue().getConfiguration().contains(MASK));
    }
}
