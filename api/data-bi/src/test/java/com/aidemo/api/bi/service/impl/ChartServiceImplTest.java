//@AI-GEN:2026-10-10 [MOD] by [GLM] CHB
package com.aidemo.api.bi.service.impl;

import com.aidemo.api.bi.entity.BiChartView;
import com.aidemo.api.bi.mapper.BiChartViewMapper;
import com.aidemo.api.bi.vo.ChartSaveRequest;
import com.aidemo.api.bi.vo.ChartVO;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.util.IdUtil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.MockedStatic;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * ChartServiceImpl 单元测试
 *
 * <p>覆盖场景：
 * <ul>
 *   <li>saveChart: 新建图表（无 id → insert）</li>
 *   <li>saveChart: 更新图表（有 id → updateById）</li>
 *   <li>saveChart: 更新不存在的图表 → 抛 BusinessException</li>
 *   <li>saveChart: 默认值填充（type, render, resultCount 等）</li>
 *   <li>getById: 正常查询</li>
 *   <li>getById: 不存在 → 抛 BusinessException</li>
 *   <li>listByPanelId: 查询列表</li>
 *   <li>delete: 删除图表</li>
 * </ul>
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("ChartServiceImpl - 图表服务测试")
class ChartServiceImplTest {

    @Mock
    private BiChartViewMapper chartViewMapper;

    //@AI-GEN:2026-11-11 [FIX] by [GLM] CHB P0-4：删除归属校验依赖 PanelService#assureWriteAccess
    @Mock
    private com.aidemo.api.bi.service.PanelService panelService;

    @InjectMocks
    private ChartServiceImpl chartService;

    private BiChartView createEntity(Long id, Long panelId, String name) {
        BiChartView entity = new BiChartView();
        entity.setId(id);
        entity.setPanelId(panelId);
        entity.setName(name);
        entity.setType("bar");
        entity.setRender("echarts");
        entity.setResultCount(1000);
        entity.setRefreshEnable(0);
        entity.setRefreshTime(60);
        return entity;
    }

    // ═══════════════════════════════════════════════════
    // saveChart - 新建
    // ═══════════════════════════════════════════════════

    @Nested
    @DisplayName("saveChart - 新建图表")
    class SaveChartCreateTests {

        @Test
        @DisplayName("无 id → 调用 insert，返回新 ID")
        void shouldInsertWhenNoId() {
            ChartSaveRequest request = new ChartSaveRequest();
            request.setName("销售柱状图");
            request.setType("bar");

            when(chartViewMapper.insert(any(BiChartView.class))).thenReturn(1);

            try (MockedStatic<IdUtil> mockedIdUtil = org.mockito.Mockito.mockStatic(IdUtil.class)) {
                mockedIdUtil.when(IdUtil::nextId).thenReturn(12345L);
                Long result = chartService.saveChart(100L, request, "op");

                assertNotNull(result);
                assertEquals(12345L, result);
            }
            verify(chartViewMapper).insert(any(BiChartView.class));
            verify(chartViewMapper, never()).updateById(any());
        }

        @Test
        @DisplayName("无 name → 默认 '未命名图表'")
        void shouldUseDefaultNameWhenNull() {
            ChartSaveRequest request = new ChartSaveRequest();
            request.setType("line");

            when(chartViewMapper.insert(any(BiChartView.class))).thenReturn(1);

            try (MockedStatic<IdUtil> mockedIdUtil = org.mockito.Mockito.mockStatic(IdUtil.class)) {
                mockedIdUtil.when(IdUtil::nextId).thenReturn(1L);
                chartService.saveChart(100L, request, "op");
            }

            ArgumentCaptor<BiChartView> captor = ArgumentCaptor.forClass(BiChartView.class);
            verify(chartViewMapper).insert(captor.capture());
            assertEquals("未命名图表", captor.getValue().getName());
        }

        @Test
        @DisplayName("无 type → 默认 'bar'")
        void shouldUseDefaultTypeWhenNull() {
            ChartSaveRequest request = new ChartSaveRequest();
            request.setName("测试图表");

            when(chartViewMapper.insert(any(BiChartView.class))).thenReturn(1);

            try (MockedStatic<IdUtil> mockedIdUtil = org.mockito.Mockito.mockStatic(IdUtil.class)) {
                mockedIdUtil.when(IdUtil::nextId).thenReturn(1L);
                chartService.saveChart(100L, request, "op");
            }

            ArgumentCaptor<BiChartView> captor = ArgumentCaptor.forClass(BiChartView.class);
            verify(chartViewMapper).insert(captor.capture());
            assertEquals("bar", captor.getValue().getType());
        }

        @Test
        @DisplayName("无 render → 默认 'echarts'")
        void shouldUseDefaultRenderWhenNull() {
            ChartSaveRequest request = new ChartSaveRequest();
            request.setName("测试图表名称");

            when(chartViewMapper.insert(any(BiChartView.class))).thenReturn(1);

            try (MockedStatic<IdUtil> mockedIdUtil = org.mockito.Mockito.mockStatic(IdUtil.class)) {
                mockedIdUtil.when(IdUtil::nextId).thenReturn(1L);
                chartService.saveChart(100L, request, "op");
            }

            ArgumentCaptor<BiChartView> captor = ArgumentCaptor.forClass(BiChartView.class);
            verify(chartViewMapper).insert(captor.capture());
            assertEquals("echarts", captor.getValue().getRender());
        }

        @Test
        @DisplayName("无 resultCount → 默认 1000")
        void shouldUseDefaultResultCountWhenNull() {
            ChartSaveRequest request = new ChartSaveRequest();
            request.setName("测试图表名称");

            when(chartViewMapper.insert(any(BiChartView.class))).thenReturn(1);

            try (MockedStatic<IdUtil> mockedIdUtil = org.mockito.Mockito.mockStatic(IdUtil.class)) {
                mockedIdUtil.when(IdUtil::nextId).thenReturn(1L);
                chartService.saveChart(100L, request, "op");
            }

            ArgumentCaptor<BiChartView> captor = ArgumentCaptor.forClass(BiChartView.class);
            verify(chartViewMapper).insert(captor.capture());
            assertEquals(1000, captor.getValue().getResultCount());
        }

        @Test
        @DisplayName("panelId → 正确设置到实体")
        void shouldSetPanelId() {
            ChartSaveRequest request = new ChartSaveRequest();
            request.setName("测试图表名称");

            when(chartViewMapper.insert(any(BiChartView.class))).thenReturn(1);

            try (MockedStatic<IdUtil> mockedIdUtil = org.mockito.Mockito.mockStatic(IdUtil.class)) {
                mockedIdUtil.when(IdUtil::nextId).thenReturn(1L);
                chartService.saveChart(999L, request, "op");
            }

            ArgumentCaptor<BiChartView> captor = ArgumentCaptor.forClass(BiChartView.class);
            verify(chartViewMapper).insert(captor.capture());
            assertEquals(999L, captor.getValue().getPanelId());
        }
    }

    // ═══════════════════════════════════════════════════
    // saveChart - 更新
    // ═══════════════════════════════════════════════════

    @Nested
    @DisplayName("saveChart - 更新图表")
    class SaveChartUpdateTests {

        @Test
        @DisplayName("有 id 且存在 → 调用 updateById")
        void shouldUpdateWhenIdExists() {
            ChartSaveRequest request = new ChartSaveRequest();
            request.setId(1L);
            request.setName("更新后的名称");
            request.setType("pie");

            BiChartView existing = createEntity(1L, 100L, "旧名称");
            when(chartViewMapper.selectById(1L)).thenReturn(existing);
            when(chartViewMapper.updateById(any(BiChartView.class))).thenReturn(1);

            Long result = chartService.saveChart(100L, request, "op");

            assertEquals(1L, result);
            verify(chartViewMapper).updateById(any(BiChartView.class));
            verify(chartViewMapper, never()).insert(any());
        }

        @Test
        @DisplayName("有 id 但不存在 → 使用该 ID 新建图表")
        void shouldInsertWhenSuppliedIdDoesNotExist() {
            ChartSaveRequest request = new ChartSaveRequest();
            request.setId(999L);
            request.setName("测试");

            when(chartViewMapper.selectById(999L)).thenReturn(null);

            Long result = chartService.saveChart(100L, request, "op");

            assertEquals(999L, result);
            ArgumentCaptor<BiChartView> captor = ArgumentCaptor.forClass(BiChartView.class);
            verify(chartViewMapper).insert(captor.capture());
            assertEquals(999L, captor.getValue().getId());
            assertEquals(100L, captor.getValue().getPanelId());
            verify(chartViewMapper, never()).updateById(any());
        }
    }

    // ═══════════════════════════════════════════════════
    // getById
    // ═══════════════════════════════════════════════════

    @Nested
    @DisplayName("getById - 查询图表")
    class GetByIdTests {

        @Test
        @DisplayName("存在 → 返回 ChartVO")
        void shouldReturnVoWhenExists() {
            BiChartView entity = createEntity(1L, 100L, "测试图表");
            when(chartViewMapper.selectById(1L)).thenReturn(entity);

            ChartVO vo = chartService.getById(1L);

            assertNotNull(vo);
            assertEquals(1L, vo.getId());
            assertEquals("测试图表", vo.getName());
        }

        @Test
        @DisplayName("不存在 → 抛 BusinessException")
        void shouldThrowWhenNotExists() {
            when(chartViewMapper.selectById(999L)).thenReturn(null);

            assertThrows(BusinessException.class, () -> chartService.getById(999L));
        }
    }

    // ═══════════════════════════════════════════════════
    // listByPanelId
    // ═══════════════════════════════════════════════════

    @Nested
    @DisplayName("listByPanelId - 查询列表")
    class ListByPanelIdTests {

        @Test
        @DisplayName("正常查询 → 返回 VO 列表")
        void shouldReturnVoList() {
            List<BiChartView> entities = Arrays.asList(
                    createEntity(1L, 100L, "图表1"),
                    createEntity(2L, 100L, "图表2")
            );
            when(chartViewMapper.selectByPanelId(100L)).thenReturn(entities);

            List<ChartVO> result = chartService.listByPanelId(100L);

            assertEquals(2, result.size());
            assertEquals("图表1", result.get(0).getName());
            assertEquals("图表2", result.get(1).getName());
        }

        @Test
        @DisplayName("空列表 → 返回空集合")
        void shouldReturnEmptyListWhenNoCharts() {
            when(chartViewMapper.selectByPanelId(999L)).thenReturn(Collections.emptyList());

            List<ChartVO> result = chartService.listByPanelId(999L);

            assertNotNull(result);
            assertTrue(result.isEmpty());
        }
    }

    // ═══════════════════════════════════════════════════
    // delete（P0-4 归属校验 //@AI-GEN:2026-11-11 [FIX] by [GLM] CHB）
    // ═══════════════════════════════════════════════════

    @Nested
    @DisplayName("delete - 删除图表（含所有权校验）")
    class DeleteTests {

        @Test
        @DisplayName("属主删除 → 先校验所属大屏写权限，再 deleteById")
        void shouldCallDeleteByIdForOwner() {
            when(chartViewMapper.selectById(1L)).thenReturn(createEntity(1L, 100L, "测试图表"));

            chartService.delete(1L, "op");

            verify(panelService).assureWriteAccess(100L, "op");
            verify(chartViewMapper).deleteById(1L);
        }

        @Test
        @DisplayName("越权删除 → 403，不执行 deleteById")
        void shouldRejectDeleteWhenNotOwner() {
            when(chartViewMapper.selectById(1L)).thenReturn(createEntity(1L, 100L, "测试图表"));
            doThrow(new BusinessException(403, "仅大屏创建者可执行该操作"))
                    .when(panelService).assureWriteAccess(100L, "mallory");

            BusinessException e = assertThrows(BusinessException.class, () -> chartService.delete(1L, "mallory"));
            assertEquals(403, e.getCode());
            verify(chartViewMapper, never()).deleteById(anyLong());
        }

        @Test
        @DisplayName("图表不存在 → 抛业务异常，不执行 deleteById")
        void shouldThrowWhenChartMissing() {
            when(chartViewMapper.selectById(99L)).thenReturn(null);

            BusinessException e = assertThrows(BusinessException.class, () -> chartService.delete(99L, "op"));
            assertTrue(e.getMessage().contains("不存在"));
            verify(chartViewMapper, never()).deleteById(anyLong());
            verify(panelService, never()).assureWriteAccess(anyLong(), anyString());
        }
    }

    @Nested
    @DisplayName("batchSaveCharts - 事务内删除图表（含所有权校验）")
    class BatchDeleteTests {

        @Test
        @DisplayName("属主批量删除 → 逐张校验所属大屏后删除")
        void shouldDeleteOwnedChartsInBatch() {
            when(chartViewMapper.selectById(1L)).thenReturn(createEntity(1L, 100L, "测试图表"));

            List<String> ids = chartService.batchSaveCharts(100L, null, List.of("1"), "op");

            assertTrue(ids.isEmpty());
            verify(panelService).assureWriteAccess(100L, "op");
            verify(chartViewMapper).deleteById(1L);
        }

        @Test
        @DisplayName("越权批量删除 → 403，同事务不执行删除")
        void shouldRejectBatchDeleteWhenNotOwner() {
            when(chartViewMapper.selectById(1L)).thenReturn(createEntity(1L, 100L, "测试图表"));
            doThrow(new BusinessException(403, "仅大屏创建者可执行该操作"))
                    .when(panelService).assureWriteAccess(100L, "mallory");

            BusinessException e = assertThrows(BusinessException.class,
                    () -> chartService.batchSaveCharts(100L, null, List.of("1"), "mallory"));
            assertEquals(403, e.getCode());
            verify(chartViewMapper, never()).deleteById(anyLong());
        }

        @Test
        @DisplayName("待删除图表已不存在 → 跳过（保持原裸删 no-op 语义），不报错")
        void shouldSkipMissingChartInBatch() {
            when(chartViewMapper.selectById(1L)).thenReturn(null);

            List<String> ids = chartService.batchSaveCharts(100L, null, List.of("1"), "op");

            assertTrue(ids.isEmpty());
            verify(chartViewMapper, never()).deleteById(anyLong());
            verify(panelService, never()).assureWriteAccess(anyLong(), anyString());
        }
    }
}
