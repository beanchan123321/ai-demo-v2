//@AI-GEN:2026-11-15 [NEW] by [GLM] CHB COD-AUTH：AI 分析数据集归属守卫回归
//（operator 缺失 401 / dataset 无看板引用 403 / 任一引用看板可读放行 / 全部不可读 403）
package com.aidemo.api.bi.service.impl;

import com.aidemo.api.bi.mapper.BiChartViewMapper;
import com.aidemo.api.bi.service.PanelService;
import com.aidemo.common.exception.BusinessException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * AiAnalysisServiceImpl#assureDatasetAccessible 单元测试（COD-AUTH 最小安全实现）：
 * <ul>
 *   <li>operator 缺失 → 401（身份口径统一）；</li>
 *   <li>datasetId 无任何看板图表引用 → 403（fail-closed）；</li>
 *   <li>任一引用看板通过 assureDraftReadAccess → 放行（published 公开读、草稿仅创建者）；</li>
 *   <li>引用看板全部不可读 → 403。</li>
 * </ul>
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("AiAnalysisServiceImpl - 数据集归属守卫")
class AiAnalysisServiceImplTest {

    @Mock
    private com.aidemo.api.bi.client.DataWarehouseClient dataWarehouseClient;
    @Mock
    private BiChartViewMapper chartViewMapper;
    @Mock
    private PanelService panelService;

    @InjectMocks
    private AiAnalysisServiceImpl aiAnalysisService;

    @Nested
    @DisplayName("assureDatasetAccessible - 身份与归属")
    class GuardTests {

        @Test
        @DisplayName("operator 缺失 → 401，不查引用看板")
        void shouldRejectBlankOperator() {
            BusinessException e = assertThrows(BusinessException.class,
                    () -> aiAnalysisService.assureDatasetAccessible(7L, "  "));
            assertEquals(401, e.getCode());
            verify(chartViewMapper, never()).selectPanelIdsByDatasetId(anyLong());
        }

        @Test
        @DisplayName("datasetId 无任何看板图表引用 → 403（fail-closed）")
        void shouldRejectWhenNoPanelReferences() {
            when(chartViewMapper.selectPanelIdsByDatasetId(7L)).thenReturn(List.of());

            BusinessException e = assertThrows(BusinessException.class,
                    () -> aiAnalysisService.assureDatasetAccessible(7L, "op"));
            assertEquals(403, e.getCode());
            verify(panelService, never()).assureDraftReadAccess(anyLong(), anyString());
        }

        @Test
        @DisplayName("任一引用看板可读 → 放行（published 公开读 / 本人草稿）")
        void shouldPassWhenAnyPanelReadable() {
            when(chartViewMapper.selectPanelIdsByDatasetId(7L)).thenReturn(List.of(100L, 200L));

            assertDoesNotThrow(() -> aiAnalysisService.assureDatasetAccessible(7L, "op"));

            verify(panelService).assureDraftReadAccess(100L, "op");
        }

        @Test
        @DisplayName("首个看板不可读时短路继续判定下一个引用看板")
        void shouldContinueToNextPanelOnDenial() {
            when(chartViewMapper.selectPanelIdsByDatasetId(7L)).thenReturn(List.of(100L, 200L));
            doThrow(new BusinessException(403, "看板不存在或无权查看"))
                    .when(panelService).assureDraftReadAccess(100L, "op");

            assertDoesNotThrow(() -> aiAnalysisService.assureDatasetAccessible(7L, "op"));

            verify(panelService).assureDraftReadAccess(200L, "op");
        }

        @Test
        @DisplayName("引用看板全部不可读 → 403")
        void shouldRejectWhenAllPanelsDenied() {
            when(chartViewMapper.selectPanelIdsByDatasetId(7L)).thenReturn(List.of(100L, 200L));
            doThrow(new BusinessException(403, "看板不存在或无权查看"))
                    .when(panelService).assureDraftReadAccess(anyLong(), anyString());

            BusinessException e = assertThrows(BusinessException.class,
                    () -> aiAnalysisService.assureDatasetAccessible(7L, "mallory"));
            assertEquals(403, e.getCode());
            verify(panelService).assureDraftReadAccess(100L, "mallory");
            verify(panelService).assureDraftReadAccess(200L, "mallory");
        }
    }
}
