//@AI-GEN:2026-11-18 [NEW] by [GLM] ZR 发布准入回归：含需用户上下文的系统注入参数时禁止创建开放接口
package com.aidemo.api.warehouse.service.impl;

import com.aidemo.api.warehouse.entity.DwDatasetTable;
import com.aidemo.api.warehouse.entity.DwPublishedApi;
import com.aidemo.api.warehouse.mapper.DwDatasetTableMapper;
import com.aidemo.api.warehouse.mapper.DwPublishedApiMapper;
import com.aidemo.api.warehouse.service.DatasetService;
import com.aidemo.api.warehouse.service.PublishedApiParamGuard;
import com.aidemo.api.warehouse.vo.PublishedApiRequest;
import com.aidemo.common.exception.BusinessException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PublishedApiServiceImplPublishGuardTest {

    @Mock
    private DwPublishedApiMapper publishedApiMapper;
    @Mock
    private DwDatasetTableMapper datasetMapper;
    @Mock
    private DatasetService datasetService;
    @Mock
    private StringRedisTemplate redisTemplate;

    private PublishedApiServiceImpl service;

    @BeforeEach
    void setUp() {
        // 静态雪花 ID 依赖在纯单测里需手动注入（与 ExcelImportServiceTest 同法）
        new com.aidemo.common.util.IdUtil().setIdGenerator(new com.aidemo.common.id.SnowflakeIdGenerator(1, 1));
        service = new PublishedApiServiceImpl(publishedApiMapper, datasetMapper, datasetService, redisTemplate,
                new PublishedApiParamGuard(new ObjectMapper()));
    }

    private DwDatasetTable dataset(Long id, String info) {
        DwDatasetTable dataset = new DwDatasetTable();
        dataset.setId(id);
        dataset.setType("sql");
        dataset.setInfo(info);
        return dataset;
    }

    private PublishedApiRequest request(Long datasetId) {
        PublishedApiRequest request = new PublishedApiRequest();
        request.setDatasetId(datasetId);
        request.setName("测试接口");
        return request;
    }

    @Test
    @DisplayName("含 CURRENT_USER_DEPT 的 orgId 参数：拒绝发布并给出处理建议")
    void rejectsUserContextSystemParam() {
        String info = """
                {"params":[
                  {"name":"orgId","type":"numerical","scope":"global","source":"system","systemKey":"CURRENT_USER_DEPT"},
                  {"name":"days","type":"numerical","scope":"global","source":"fixed","fixedValue":"30"}
                ]}
                """;
        when(datasetMapper.selectById(1L)).thenReturn(dataset(1L, info));
        when(publishedApiMapper.selectByDatasetId(1L)).thenReturn(null);

        BusinessException ex = assertThrows(BusinessException.class, () -> service.publish(request(1L), "admin"));

        assertEquals(400, ex.getCode());
        assertTrue(ex.getMessage().contains("依赖登录用户上下文"), ex.getMessage());
        assertFalse(ex.getMessage().contains("orgId"), "响应不得回显参数名: " + ex.getMessage());
        assertFalse(ex.getMessage().contains("CURRENT_USER_DEPT"), "响应不得回显系统键: " + ex.getMessage());
        assertTrue(ex.getMessage().contains("固定值"), ex.getMessage());
        assertFalse(ex.getMessage().contains("/api/warehouse"), "响应不得回显内部接口地址: " + ex.getMessage());
        verify(publishedApiMapper, never()).insert(any());
    }

    @Test
    @DisplayName("本单位及下级单位（多值展开）同样按需用户上下文拦截")
    void rejectsDeptAndChildrenParam() {
        String info = """
                {"params":[{"name":"orgScope","type":"numerical","scope":"global","source":"system","systemKey":"CURRENT_DEPT_AND_CHILDREN"}]}
                """;
        when(datasetMapper.selectById(2L)).thenReturn(dataset(2L, info));
        when(publishedApiMapper.selectByDatasetId(2L)).thenReturn(null);

        BusinessException ex = assertThrows(BusinessException.class, () -> service.publish(request(2L), "admin"));

        assertTrue(ex.getMessage().contains("依赖登录用户上下文"), ex.getMessage());
        assertFalse(ex.getMessage().contains("orgScope"), "响应不得回显参数名: " + ex.getMessage());
        assertFalse(ex.getMessage().contains("CURRENT_DEPT_AND_CHILDREN"), "响应不得回显系统键: " + ex.getMessage());
    }

    @Test
    @DisplayName("固定值 / NOW / editor 作用域参数不依赖用户上下文，允许发布")
    void allowsParamsResolvableWithoutUser() {
        String info = """
                {"params":[
                  {"name":"days","type":"numerical","scope":"global","source":"fixed","fixedValue":"30"},
                  {"name":"today","type":"time","scope":"global","source":"system","systemKey":"TODAY"},
                  {"name":"kw","type":"text","scope":"editor","source":"fixed"}
                ]}
                """;
        when(datasetMapper.selectById(3L)).thenReturn(dataset(3L, info));
        when(publishedApiMapper.selectByDatasetId(3L)).thenReturn(null);
        when(publishedApiMapper.selectByCode(anyString())).thenReturn(null);
        when(publishedApiMapper.insert(any())).thenReturn(1);

        DwPublishedApi result = service.publish(request(3L), "admin");

        assertNotNull(result.getApiCode());
        assertNotNull(result.getPlaintextToken(), "发布响应必须带一次性明文令牌");
        assertNull(result.getTokenHash(), "响应不得泄露摘要");
        assertNull(result.getTokenSalt(), "响应不得泄露盐");
        verify(publishedApiMapper).insert(any());
    }

    @Test
    @DisplayName("无参数字段（info 为 null / 普通配置）不拦截")
    void allowsDatasetWithoutParams() {
        when(datasetMapper.selectById(4L)).thenReturn(dataset(4L, "{\"tableName\":\"t_order\"}"));
        when(publishedApiMapper.selectByDatasetId(4L)).thenReturn(null);
        when(publishedApiMapper.selectByCode(anyString())).thenReturn(null);
        when(publishedApiMapper.insert(any())).thenReturn(1);

        DwPublishedApi result = service.publish(request(4L), "admin");

        assertNotNull(result.getPlaintextToken());
    }

    @Test
    @DisplayName("停用→启用：数据集含依赖登录人的系统参数时拒绝启用")
    void rejectsReEnableWhenDatasetHasUserContextParam() {
        DwPublishedApi api = new DwPublishedApi();
        api.setId(5L);
        api.setDatasetId(5L);
        api.setStatus(0);
        when(publishedApiMapper.selectById(5L)).thenReturn(api);
        when(datasetMapper.selectById(5L)).thenReturn(dataset(5L, """
                {"params":[{"name":"orgId","type":"numerical","scope":"global","source":"system","systemKey":"CURRENT_USER_DEPT"}]}
                """));

        PublishedApiRequest enable = new PublishedApiRequest();
        enable.setStatus(1);
        BusinessException ex = assertThrows(BusinessException.class, () -> service.update(5L, enable));

        assertEquals(400, ex.getCode());
        verify(publishedApiMapper, never()).updateById(any());
    }

    @Test
    @DisplayName("停用→启用：数据集参数可免登录解析时允许启用")
    void allowsReEnableWhenDatasetResolvable() {
        DwPublishedApi api = new DwPublishedApi();
        api.setId(6L);
        api.setDatasetId(6L);
        api.setStatus(0);
        when(publishedApiMapper.selectById(6L)).thenReturn(api);
        when(datasetMapper.selectById(6L)).thenReturn(dataset(6L, """
                {"params":[{"name":"days","type":"numerical","scope":"global","source":"fixed","fixedValue":"30"}]}
                """));

        PublishedApiRequest enable = new PublishedApiRequest();
        enable.setStatus(1);

        assertNotNull(service.update(6L, enable));
        verify(publishedApiMapper).updateById(any());
    }
}