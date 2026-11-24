// 微应用注册中心服务行为测试：分页/校验/唯一性/编辑忽略 appCode/逻辑删除/启停
package com.aidemo.api.admin.service;

import com.aidemo.api.admin.entity.SysMicroApp;
import com.aidemo.api.admin.mapper.SysMicroAppMapper;
import com.aidemo.api.admin.service.impl.MicroAppServiceImpl;
import com.aidemo.api.admin.vo.MicroAppQuery;
import com.aidemo.api.admin.vo.MicroAppRequest;
import com.aidemo.api.admin.vo.MicroAppVO;
import com.aidemo.api.admin.vo.OverviewVO;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.id.SnowflakeIdGenerator;
import com.aidemo.common.result.PageResult;
import com.aidemo.common.util.IdUtil;
import org.apache.ibatis.binding.MapperMethod;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.mapping.MappedStatement;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.InputStream;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class MicroAppServiceTest {

    @Mock
    private SysMicroAppMapper sysMicroAppMapper;

    @InjectMocks
    private MicroAppServiceImpl service;

    @BeforeAll
    static void initIdGenerator() {
        new IdUtil().setIdGenerator(new SnowflakeIdGenerator(1L, 1L));
    }

    @Test
    @DisplayName("分页：keyword 通配符转义、status=1 生效、返回 VO 与总数")
    void pageEscapesKeywordAndFiltersStatus() {
        SysMicroApp entity = sample(1L, "data-bi", "数据分析");
        when(sysMicroAppMapper.selectPage("50\\%", 1, 0, 10)).thenReturn(List.of(entity));
        when(sysMicroAppMapper.countPage("50\\%", 1)).thenReturn(1L);

        MicroAppQuery query = new MicroAppQuery();
        query.setKeyword("50%");
        query.setStatus("1");

        PageResult<MicroAppVO> result = service.page(query);

        assertEquals(1L, result.getTotal());
        assertEquals(1, result.getPageNum());
        assertEquals(10, result.getPageSize());
        assertEquals("data-bi", result.getRecords().get(0).getAppCode());
        verify(sysMicroAppMapper).selectPage("50\\%", 1, 0, 10);
    }

    @Test
    @DisplayName("分页：status 空串与空白 keyword 均忽略筛选")
    void pageIgnoresBlankStatusAndKeyword() {
        when(sysMicroAppMapper.selectPage(null, null, 0, 10)).thenReturn(List.of());
        when(sysMicroAppMapper.countPage(null, null)).thenReturn(0L);

        MicroAppQuery query = new MicroAppQuery();
        query.setStatus("");
        query.setKeyword("   ");

        PageResult<MicroAppVO> result = service.page(query);

        assertEquals(0L, result.getTotal());
        assertTrue(result.getRecords().isEmpty());
        verify(sysMicroAppMapper).selectPage(null, null, 0, 10);
    }

    @Test
    @DisplayName("新增：合法参数写入默认 deleted=0/status=1 并返回雪花 id")
    void saveValidRequest() {
        when(sysMicroAppMapper.selectByAppCode("data-bi")).thenReturn(null);
        when(sysMicroAppMapper.insert(any(SysMicroApp.class))).thenReturn(1);

        Long id = service.save(validRequest("data-bi"));

        assertNotNull(id);
        assertTrue(id > 0);
        ArgumentCaptor<SysMicroApp> captor = ArgumentCaptor.forClass(SysMicroApp.class);
        verify(sysMicroAppMapper).insert(captor.capture());
        SysMicroApp saved = captor.getValue();
        assertEquals("data-bi", saved.getAppCode());
        assertEquals(0, saved.getDeleted());
        assertEquals(1, saved.getStatus());
        assertEquals(3, saved.getSortOrder());
    }

    @Test
    @DisplayName("新增：appCode 重复返回 500 与「appCode 已存在」")
    void saveDuplicateAppCode() {
        when(sysMicroAppMapper.selectByAppCode("data-bi")).thenReturn(sample(9L, "data-bi", "数据分析"));

        BusinessException ex = assertThrows(BusinessException.class, () -> service.save(validRequest("data-bi")));

        assertEquals(500, ex.getCode());
        assertEquals("appCode 已存在", ex.getMessage());
        verify(sysMicroAppMapper, never()).insert(any(SysMicroApp.class));
    }

    @Test
    @DisplayName("新增：appCode 格式非法被拒绝")
    void saveInvalidAppCode() {
        BusinessException ex = assertThrows(BusinessException.class, () -> service.save(validRequest("Data_BI")));
        assertTrue(ex.getMessage().contains("appCode"));
    }

    @Test
    @DisplayName("新增：entryUrl 不符合 /micro/<code>/remoteEntry.js 被拒绝")
    void saveInvalidEntryUrl() {
        MicroAppRequest request = validRequest("data-bi");
        request.setEntryUrl("http://evil.example.com/remoteEntry.js");
        when(sysMicroAppMapper.selectByAppCode("data-bi")).thenReturn(null);

        BusinessException ex = assertThrows(BusinessException.class, () -> service.save(request));
        assertTrue(ex.getMessage().contains("entryUrl"));
        verify(sysMicroAppMapper, never()).insert(any(SysMicroApp.class));
    }

    @Test
    @DisplayName("新增：appName 超过 32 字符被拒绝")
    void saveTooLongAppName() {
        MicroAppRequest request = validRequest("data-bi");
        request.setAppName("x".repeat(33));
        when(sysMicroAppMapper.selectByAppCode("data-bi")).thenReturn(null);

        BusinessException ex = assertThrows(BusinessException.class, () -> service.save(request));
        assertTrue(ex.getMessage().contains("appName"));
    }

    @Test
    @DisplayName("编辑：忽略入参 appCode，不触发唯一性查询")
    void updateIgnoresAppCode() {
        when(sysMicroAppMapper.selectById(100L)).thenReturn(sample(100L, "data-bi", "数据分析"));
        when(sysMicroAppMapper.updateById(any(SysMicroApp.class))).thenReturn(1);

        MicroAppRequest request = validRequest("hacked-code");
        request.setId(100L);
        service.update(request);

        ArgumentCaptor<SysMicroApp> captor = ArgumentCaptor.forClass(SysMicroApp.class);
        verify(sysMicroAppMapper).updateById(captor.capture());
        assertNull(captor.getValue().getAppCode());
        verify(sysMicroAppMapper, never()).selectByAppCode(any());
    }

    @Test
    @DisplayName("编辑：缺少 id 被拒绝")
    void updateWithoutId() {
        MicroAppRequest request = validRequest("data-bi");
        BusinessException ex = assertThrows(BusinessException.class, () -> service.update(request));
        assertEquals("微应用ID不能为空", ex.getMessage());
    }

    @Test
    @DisplayName("删除：不存在时报错，存在时逻辑删除")
    void deleteLogical() {
        when(sysMicroAppMapper.logicalDelete(200L)).thenReturn(0);
        BusinessException ex = assertThrows(BusinessException.class, () -> service.delete(200L));
        assertEquals("微应用不存在", ex.getMessage());

        when(sysMicroAppMapper.logicalDelete(201L)).thenReturn(1);
        service.delete(201L);
        verify(sysMicroAppMapper).logicalDelete(201L);
    }

    @Test
    @DisplayName("启停：status 仅允许 0/1")
    void updateStatusValidation() {
        BusinessException ex = assertThrows(BusinessException.class, () -> service.updateStatus(1L, 2));
        assertEquals("状态只能为 0 或 1", ex.getMessage());

        when(sysMicroAppMapper.updateStatus(1L, 0)).thenReturn(1);
        service.updateStatus(1L, 0);
        verify(sysMicroAppMapper).updateStatus(1L, 0);
    }

    @Test
    @DisplayName("Mapper XML：分页 SQL 渲染 ESCAPE 与固定排序，驾驶舱 resultType 可解析")
    void mapperXmlRendersAndResolves() throws Exception {
        Configuration configuration = new Configuration();
        configuration.setMapUnderscoreToCamelCase(true);
        configuration.setEnvironment(new Environment("test", new JdbcTransactionFactory(),
                new UnpooledDataSource("com.mysql.cj.jdbc.Driver", "jdbc:mysql://localhost:3306/none", "none", "none")));
        try (InputStream in = getClass().getResourceAsStream("/mapper/SysMicroAppMapper.xml")) {
            assertNotNull(in, "SysMicroAppMapper.xml 未进入测试 classpath");
            new XMLMapperBuilder(in, configuration, "SysMicroAppMapper.xml", configuration.getSqlFragments()).parse();
        }

        MapperMethod.ParamMap<Object> params = new MapperMethod.ParamMap<>();
        params.put("keyword", "data");
        params.put("status", 1);
        params.put("offset", 0);
        params.put("limit", 10);
        String sql = configuration
                .getMappedStatement("com.aidemo.api.admin.mapper.SysMicroAppMapper.selectPage")
                .getBoundSql(params).getSql().replaceAll("\\s+", " ").trim();
        assertTrue(sql.contains("ESCAPE"), "LIKE 缺少 ESCAPE: " + sql);
        assertTrue(sql.contains("status = ?"), "status 条件未渲染: " + sql);
        assertTrue(sql.contains("ORDER BY sort_order ASC, id ASC"), "排序不符合契约: " + sql);
        assertTrue(sql.contains("LIMIT ?, ?"), "分页占位异常: " + sql);

        MappedStatement dashboard = configuration
                .getMappedStatement("com.aidemo.api.admin.mapper.SysMicroAppMapper.selectOverviewDashboards");
        assertEquals(OverviewVO.DashboardVO.class, dashboard.getResultMaps().get(0).getType());
    }

    private MicroAppRequest validRequest(String appCode) {
        MicroAppRequest request = new MicroAppRequest();
        request.setAppCode(appCode);
        request.setAppName("数据分析");
        request.setEntryUrl("/micro/data-bi/remoteEntry.js");
        request.setRoutePrefix("/bi");
        request.setVersion("1.0.0");
        request.setDescription("驾驶舱与模板管理");
        request.setSortOrder(3);
        request.setStatus(1);
        return request;
    }

    private SysMicroApp sample(Long id, String appCode, String appName) {
        SysMicroApp entity = new SysMicroApp();
        entity.setId(id);
        entity.setAppCode(appCode);
        entity.setAppName(appName);
        entity.setEntryUrl("/micro/" + appCode + "/remoteEntry.js");
        entity.setRoutePrefix("/bi");
        entity.setVersion("1.0.0");
        entity.setSortOrder(3);
        entity.setStatus(1);
        entity.setDeleted(0);
        return entity;
    }
}
