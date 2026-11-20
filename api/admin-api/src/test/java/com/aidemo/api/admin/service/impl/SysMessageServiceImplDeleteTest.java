//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S100：测试方法名下划线改驼峰；S4030：超限用例改内联构造 201 条 ID（不改变断言语义）
package com.aidemo.api.admin.service.impl;

import com.aidemo.api.admin.mapper.SysMessageMapper;
import com.aidemo.common.exception.BusinessException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Arrays;
import java.util.List;
import java.util.stream.LongStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 系统消息删除/清空语义单元测试：强绑 userId、入参去重与上限、清空忽略筛选（不带其它条件）。
 */
@ExtendWith(MockitoExtension.class)
class SysMessageServiceImplDeleteTest {

    private static final Long USER_ID = 100L;

    @Mock
    private SysMessageMapper sysMessageMapper;

    private SysMessageServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new SysMessageServiceImpl(sysMessageMapper);
    }

    @Test
    @DisplayName("删除：ids 为 null 或空时拒绝，且不触发数据库操作")
    void deleteBatchEmptyIdsRejected() {
        assertThrows(BusinessException.class, () -> service.deleteBatch(USER_ID, null));
        assertThrows(BusinessException.class, () -> service.deleteBatch(USER_ID, List.of()));

        verifyNoInteractions(sysMessageMapper);
    }

    @Test
    @DisplayName("删除：去重并剔除非法 ID 后透传 userId，返回数据库删除条数")
    void deleteBatchDistinctAndPassUserId() {
        when(sysMessageMapper.deleteByIdsAndUser(eq(USER_ID), anyList())).thenReturn(2);

        int rows = service.deleteBatch(USER_ID, Arrays.asList(1L, 1L, null, 0L, -5L, 2L));

        assertEquals(2, rows);
        ArgumentCaptor<List<Long>> captor = ArgumentCaptor.forClass(List.class);
        verify(sysMessageMapper).deleteByIdsAndUser(eq(USER_ID), captor.capture());
        assertEquals(List.of(1L, 2L), captor.getValue());
    }

    @Test
    @DisplayName("删除：全部为非法 ID 视为空选择，拒绝执行")
    void deleteBatchAllInvalidIdsRejected() {
        assertThrows(BusinessException.class, () -> service.deleteBatch(USER_ID, Arrays.asList(null, 0L)));

        verifyNoInteractions(sysMessageMapper);
    }

    @Test
    @DisplayName("删除：超过 200 条上限时拒绝，避免超长 IN 列表")
    void deleteBatchOverLimitRejected() {
        //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB Sonar S4030：改为内联构造，消除"只写不读"的集合局部变量
        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.deleteBatch(USER_ID, LongStream.rangeClosed(1, 201).boxed().toList()));

        assertTrue(ex.getMessage().contains("200"));
        verifyNoInteractions(sysMessageMapper);
    }

    @Test
    @DisplayName("清空：只按 userId 删除，不带列表页筛选条件，返回清空条数")
    void clearAllOnlyByUserId() {
        when(sysMessageMapper.deleteAllByUser(USER_ID)).thenReturn(7);

        assertEquals(7, service.clearAll(USER_ID));
        verify(sysMessageMapper).deleteAllByUser(USER_ID);
    }
}
