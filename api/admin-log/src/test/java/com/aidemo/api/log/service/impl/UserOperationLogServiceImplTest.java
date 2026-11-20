//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S6213：受限标识符 record 改名（语义不变）
//@AI-GEN:2026-11-07 [MOD] by [GLM] CHB - 补有界 COUNT 与 keyset 分批流式导出单测
package com.aidemo.api.log.service.impl;

import com.aidemo.api.log.entity.UserOperationLog;
import com.aidemo.api.log.mapper.UserOperationLogMapper;
import com.aidemo.api.log.vo.OperationLogPageQuery;
import com.aidemo.common.id.SnowflakeIdGenerator;
import com.aidemo.common.result.PageResult;
import com.aidemo.common.util.IdUtil;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletResponse;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * UserOperationLogServiceImpl 单元测试：ID/时间填充、空批跳过、有界 COUNT、keyset 分批导出
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("UserOperationLogServiceImpl 单元测试")
class UserOperationLogServiceImplTest {

    @Mock
    private UserOperationLogMapper mapper;

    private UserOperationLogServiceImpl service;

    @BeforeAll
    static void initIdGenerator() {
        // IdUtil 静态生成器由 Spring 注入，纯单测环境需手动初始化
        new IdUtil().setIdGenerator(new SnowflakeIdGenerator(1L, 1L));
    }

    @BeforeEach
    void setUp() {
        service = new UserOperationLogServiceImpl(mapper);
    }

    @Test
    @DisplayName("saveBatch 为每条记录填充雪花 ID 与创建时间后批量入库")
    void saveBatchFillsIdAndCreateTime() {
        UserOperationLog a = new UserOperationLog();
        a.setModule("用户管理");
        UserOperationLog b = new UserOperationLog();
        b.setModule("角色管理");

        service.saveBatch(List.of(a, b));

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<UserOperationLog>> captor = ArgumentCaptor.forClass(List.class);
        verify(mapper).insertBatch(captor.capture());
        List<UserOperationLog> saved = captor.getValue();
        assertEquals(2, saved.size());
        for (UserOperationLog entry : saved) {
            assertNotNull(entry.getId(), "snowflake id should be assigned");
            assertNotNull(entry.getCreateTime(), "createTime should be assigned");
        }
    }

    @Test
    @DisplayName("saveBatch 空列表直接跳过，不触发 SQL")
    void saveBatchSkipsEmptyList() {
        service.saveBatch(Collections.emptyList());
        service.saveBatch(null);
        verify(mapper, never()).insertBatch(anyList());
    }

    @Test
    @DisplayName("page 使用有界 COUNT（封顶 10000），不再全表 COUNT")
    void pageUsesBoundedCount() {
        OperationLogPageQuery query = new OperationLogPageQuery();
        when(mapper.selectPage(any(), anyInt(), anyInt())).thenReturn(List.of());
        when(mapper.countByCondition(any())).thenReturn(10000L);

        PageResult<UserOperationLog> result = service.page(query);

        verify(mapper).countByCondition(query);
        assertEquals(10000L, result.getTotal());
        assertEquals(1000, result.getTotalPages());
    }

    @Test
    @DisplayName("export 走 keyset 游标分批并流式写出 xlsx，末批不足即停止")
    void exportUsesKeysetBatchesAndStreams() throws Exception {
        OperationLogPageQuery query = new OperationLogPageQuery();
        LocalDateTime t1 = LocalDateTime.of(2026, 11, 7, 10, 0, 0);
        LocalDateTime t2 = LocalDateTime.of(2026, 11, 7, 9, 59, 0);

        // 满批（500 行）才会继续取下一批；游标取本批最后一行
        List<UserOperationLog> fullBatch = new java.util.ArrayList<>(500);
        for (int i = 0; i < 500; i++) {
            fullBatch.add(row(1000L - i, t1));
        }
        UserOperationLog lastOfFirstBatch = fullBatch.get(499);
        UserOperationLog tail = row(101L, t2);

        when(mapper.selectExportBatch(eq(query), isNull(), isNull(), eq(500)))
                .thenReturn(fullBatch);
        when(mapper.selectExportBatch(eq(query), eq(t1), eq(lastOfFirstBatch.getId()), eq(500)))
                .thenReturn(List.of(tail));

        MockHttpServletResponse response = new MockHttpServletResponse();
        service.export(query, response);

        verify(mapper, times(1)).selectExportBatch(eq(query), isNull(), isNull(), eq(500));
        verify(mapper, times(1)).selectExportBatch(eq(query), eq(t1), eq(lastOfFirstBatch.getId()), eq(500));

        byte[] bytes = response.getContentAsByteArray();
        assertTrue(bytes.length > 2, "xlsx 内容不应为空");
        assertEquals('P', bytes[0]);
        assertEquals('K', bytes[1]);
    }

    private static UserOperationLog row(Long id, LocalDateTime createTime) {
        UserOperationLog r = new UserOperationLog();
        r.setId(id);
        r.setModule("日志管理");
        r.setOperation("page");
        r.setDescription("查询");
        r.setStatus(1);
        r.setCreateTime(createTime);
        return r;
    }
}
