//@AI-GEN:2026-11-11 [NEW] by [GLM] CHB SEC-005/SEC-005c 数据源写操作归属校验单测：
// update/delete 经 DatasourceAccessGuard 校验（创建者本人 或 权限快照含管理权限码）；
// 校验通过放行、校验拒绝 403 且无任何副作用、数据源不存在报业务异常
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
import com.aidemo.common.exception.BusinessException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * DatasourceServiceImpl 归属校验（SEC-005c）单元测试。
 *
 * <p>覆盖：update/delete 委托 DatasourceAccessGuard 校验——创建者本人放行、
 * 持管理权限码（warehouse:datasource:manage，如超管/业务员角色）放行、
 * 校验拒绝时 403 且不触发连接测试/更新/删除等任何副作用、数据源不存在报业务异常。</p>
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("DatasourceServiceImpl - 数据源写操作归属校验（SEC-005c）")
class DatasourceServiceImplOwnershipTest {

    private static final long DS_ID = 700000000000000001L;
    private static final String OWNER = "alice";
    private static final String OTHER = "bob";
    private static final String OPERATOR_ID = "42";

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

    private DwDatasource datasource(String createBy) {
        DwDatasource ds = new DwDatasource();
        ds.setId(DS_ID);
        ds.setName("测试数据源");
        ds.setType("api");
        ds.setConfiguration("{\"url\":\"http://example.internal\"}");
        ds.setCreateBy(createBy);
        return ds;
    }

    private DatasourceRequest request() {
        DatasourceRequest request = new DatasourceRequest();
        request.setId(DS_ID);
        request.setName("测试数据源-改");
        request.setType("api");
        request.setConfiguration("{\"url\":\"http://example.internal\"}");
        return request;
    }

    /** 放行路径公共桩：guard 放行 + 名称唯一性检查通过 + 连接测试成功 */
    private void stubHappyPath(DwDatasource ds, String operatorName) {
        when(datasourceMapper.selectById(DS_ID)).thenReturn(ds);
        doNothing().when(accessGuard).assureWriteAccess(eq(ds.getCreateBy()), eq(OPERATOR_ID), eq(operatorName));
        when(datasourceMapper.selectByNameAndType(anyString(), anyString())).thenReturn(null);
        when(providerFactory.getProvider("api")).thenReturn(biProvider);
        when(biProvider.checkStatus(anyString())).thenReturn(CheckResult.ok("1.0"));
    }

    // ── update ───────────────────────────────────────

    @Test
    @DisplayName("update：创建者本人（guard 放行）可编辑")
    void updateByOwnerAllowed() {
        stubHappyPath(datasource(OWNER), OWNER);
        service.update(DS_ID, request(), OPERATOR_ID, OWNER);
        verify(accessGuard).assureWriteAccess(OWNER, OPERATOR_ID, OWNER);
        verify(datasourceMapper).updateById(any(DwDatasource.class));
    }

    @Test
    @DisplayName("update：非创建者但持管理权限码（guard 放行，超管/业务员路径）可编辑")
    void updateWithAdminPermAllowed() {
        stubHappyPath(datasource(OWNER), OTHER);
        service.update(DS_ID, request(), OPERATOR_ID, OTHER);
        verify(accessGuard).assureWriteAccess(OWNER, OPERATOR_ID, OTHER);
        verify(datasourceMapper).updateById(any(DwDatasource.class));
    }

    @Test
    @DisplayName("update：guard 403 拦截（非创建者且无管理码），且不触发连接测试/更新等任何副作用")
    void updateBlockedByGuard() {
        when(datasourceMapper.selectById(DS_ID)).thenReturn(datasource(OWNER));
        doThrow(new BusinessException(403, "仅数据源创建者或数据源管理员可执行该操作"))
                .when(accessGuard).assureWriteAccess(OWNER, OPERATOR_ID, OTHER);
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.update(DS_ID, request(), OPERATOR_ID, OTHER));
        assertEquals(403, ex.getCode());
        verify(providerFactory, never()).getProvider(anyString());
        verify(datasourceMapper, never()).updateById(any(DwDatasource.class));
    }

    @Test
    @DisplayName("update：数据源不存在报业务异常（先于归属校验）")
    void updateMissingDatasource() {
        when(datasourceMapper.selectById(DS_ID)).thenReturn(null);
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.update(DS_ID, request(), OPERATOR_ID, OWNER));
        assertEquals("数据源不存在", ex.getMessage());
    }

    // ── delete ───────────────────────────────────────

    @Test
    @DisplayName("delete：创建者本人（guard 放行）可删除")
    void deleteByOwnerAllowed() {
        DwDatasource ds = datasource(OWNER);
        when(datasourceMapper.selectById(DS_ID)).thenReturn(ds);
        doNothing().when(accessGuard).assureWriteAccess(OWNER, OPERATOR_ID, OWNER);
        when(datasetTableMapper.selectNamesByDatasourceId(DS_ID)).thenReturn(List.of());
        service.delete(DS_ID, OPERATOR_ID, OWNER);
        verify(accessGuard).assureWriteAccess(OWNER, OPERATOR_ID, OWNER);
        verify(datasourceMapper).deleteById(DS_ID);
    }

    @Test
    @DisplayName("delete：guard 403 拦截（非创建者且无管理码），不执行删除与依赖检查")
    void deleteBlockedByGuard() {
        when(datasourceMapper.selectById(DS_ID)).thenReturn(datasource(OWNER));
        doThrow(new BusinessException(403, "仅数据源创建者或数据源管理员可执行该操作"))
                .when(accessGuard).assureWriteAccess(OWNER, OPERATOR_ID, OTHER);
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.delete(DS_ID, OPERATOR_ID, OTHER));
        assertEquals(403, ex.getCode());
        verify(datasourceMapper, never()).deleteById(any(Long.class));
        verify(datasetTableMapper, never()).selectNamesByDatasourceId(any(Long.class));
    }

    @Test
    @DisplayName("delete：数据源不存在报业务异常（先于归属校验）")
    void deleteMissingDatasource() {
        when(datasourceMapper.selectById(DS_ID)).thenReturn(null);
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.delete(DS_ID, OPERATOR_ID, OWNER));
        assertEquals("数据源不存在", ex.getMessage());
    }
}
