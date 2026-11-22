//@AI-GEN:2026-11-11 [FIX] by [GLM] CHB P0-4 过滤组件删除归属校验回归
//@AI-GEN:2026-11-11 [FIX] by [GLM] CHB 等保遗留 #6：过滤组件保存（/filter/save）归属校验回归
package com.aidemo.api.bi.service.impl;

import com.aidemo.api.bi.entity.BiPanelFilter;
import com.aidemo.api.bi.mapper.BiPanelFilterMapper;
import com.aidemo.api.bi.service.PanelService;
import com.aidemo.api.bi.vo.FilterSaveRequest;
import com.aidemo.common.exception.BusinessException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * FilterServiceImpl 单元测试（P0-4 IDOR 修复回归 + 等保遗留 #6）：
 * 删除/保存过滤组件前必须校验所属大屏归属（复用 assureWriteAccess，创建者本人/admin/历史无主），
 * 越权一律零副作用。
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("FilterServiceImpl - 过滤组件归属校验")
class FilterServiceImplTest {

    @Mock
    private BiPanelFilterMapper filterMapper;
    @Mock
    private PanelService panelService;

    @InjectMocks
    private FilterServiceImpl filterService;

    private BiPanelFilter filter(Long id, Long panelId) {
        BiPanelFilter entity = new BiPanelFilter();
        entity.setId(id);
        entity.setPanelId(panelId);
        entity.setLabel("时间范围");
        return entity;
    }

    private FilterSaveRequest saveRequest(Long id, Long panelId) {
        FilterSaveRequest request = new FilterSaveRequest();
        request.setId(id);
        request.setPanelId(panelId);
        request.setLabel("时间范围");
        request.setFilterType("select");
        return request;
    }

    @Test
    @DisplayName("属主删除 → 先校验所属大屏写权限，再 deleteById")
    void shouldDeleteForOwner() {
        when(filterMapper.selectById(1L)).thenReturn(filter(1L, 100L));

        filterService.delete(1L, "op");

        verify(panelService).assureWriteAccess(100L, "op");
        verify(filterMapper).deleteById(1L);
    }

    @Test
    @DisplayName("越权删除 → 403，不执行 deleteById")
    void shouldRejectDeleteWhenNotOwner() {
        when(filterMapper.selectById(1L)).thenReturn(filter(1L, 100L));
        doThrow(new BusinessException(403, "仅大屏创建者可执行该操作"))
                .when(panelService).assureWriteAccess(100L, "mallory");

        BusinessException e = assertThrows(BusinessException.class, () -> filterService.delete(1L, "mallory"));
        assertEquals(403, e.getCode());
        verify(filterMapper, never()).deleteById(anyLong());
    }

    @Test
    @DisplayName("过滤组件不存在 → 抛业务异常，不做归属查询")
    void shouldThrowWhenFilterMissing() {
        when(filterMapper.selectById(99L)).thenReturn(null);

        BusinessException e = assertThrows(BusinessException.class, () -> filterService.delete(99L, "op"));
        assertTrue(e.getMessage().contains("不存在"));
        verify(filterMapper, never()).deleteById(anyLong());
        verify(panelService, never()).assureWriteAccess(anyLong(), anyString());
    }

    // ═══ 等保遗留 #6：保存（/filter/save）归属校验 //@AI-GEN:2026-11-11 [FIX] by [GLM] CHB ═══

    @Nested
    @DisplayName("save - 过滤组件保存归属校验")
    class SaveOwnershipTests {

        @Test
        @DisplayName("新建：越权（非大屏属主）→ 403，零副作用（不 insert）")
        void shouldRejectCreateByNonOwner() {
            doThrow(new BusinessException(403, "仅大屏创建者可执行该操作"))
                    .when(panelService).assureWriteAccess(100L, "mallory");

            BusinessException e = assertThrows(BusinessException.class,
                    () -> filterService.save(100L, saveRequest(null, 100L), "mallory"));
            assertEquals(403, e.getCode());
            verify(filterMapper, never()).insert(any(BiPanelFilter.class));
        }

        @Test
        @DisplayName("新建：属主 → 校验通过后 insert，挂载到请求 panelId")
        void shouldCreateForOwner() {
            FilterSaveRequest request = saveRequest(null, 100L);

            filterService.save(100L, request, "op");

            verify(panelService).assureWriteAccess(100L, "op");
            ArgumentCaptor<BiPanelFilter> captor = ArgumentCaptor.forClass(BiPanelFilter.class);
            verify(filterMapper).insert(captor.capture());
            assertEquals(100L, captor.getValue().getPanelId());
        }

        @Test
        @DisplayName("新建：panelId 缺失 → 400，不触达归属校验也不 insert")
        void shouldRejectCreateWithoutPanelId() {
            BusinessException e = assertThrows(BusinessException.class,
                    () -> filterService.save(null, saveRequest(null, null), "op"));
            assertEquals(400, e.getCode());
            verify(panelService, never()).assureWriteAccess(anyLong(), anyString());
            verify(filterMapper, never()).insert(any(BiPanelFilter.class));
        }

        @Test
        @DisplayName("更新：越权改写他人大屏的组件 → 403，零副作用（不 update）")
        void shouldRejectUpdateByNonOwner() {
            // 组件实际挂载在大屏 100（alice 的），操作人 mallory
            when(filterMapper.selectById(5L)).thenReturn(filter(5L, 100L));
            doThrow(new BusinessException(403, "仅大屏创建者可执行该操作"))
                    .when(panelService).assureWriteAccess(100L, "mallory");

            BusinessException e = assertThrows(BusinessException.class,
                    () -> filterService.save(200L, saveRequest(5L, 200L), "mallory"));
            assertEquals(403, e.getCode());
            verify(filterMapper, never()).updateById(any(BiPanelFilter.class));
            verify(filterMapper, never()).insert(any(BiPanelFilter.class));
        }

        @Test
        @DisplayName("更新：属主 → 按组件实际所属大屏校验后 update（更新不改挂载）")
        void shouldUpdateForOwner() {
            when(filterMapper.selectById(5L)).thenReturn(filter(5L, 100L));

            filterService.save(100L, saveRequest(5L, 100L), "op");

            verify(panelService).assureWriteAccess(100L, "op");
            ArgumentCaptor<BiPanelFilter> captor = ArgumentCaptor.forClass(BiPanelFilter.class);
            verify(filterMapper).updateById(captor.capture());
            assertEquals(100L, captor.getValue().getPanelId());
        }

        @Test
        @DisplayName("更新：组件不存在 → 抛业务异常，不触达归属校验")
        void shouldThrowWhenUpdateTargetMissing() {
            when(filterMapper.selectById(99L)).thenReturn(null);

            BusinessException e = assertThrows(BusinessException.class,
                    () -> filterService.save(100L, saveRequest(99L, 100L), "op"));
            assertTrue(e.getMessage().contains("不存在"));
            verify(panelService, never()).assureWriteAccess(anyLong(), anyString());
            verify(filterMapper, never()).updateById(any(BiPanelFilter.class));
        }
    }
}
