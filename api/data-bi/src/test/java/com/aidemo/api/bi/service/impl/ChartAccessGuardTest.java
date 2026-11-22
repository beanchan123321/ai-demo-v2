//@AI-GEN:2026-11-11 [NEW] by [GLM] CHB SEC-005b/N2/N3 P1 图表域越权收口回归（COD-GEN-11，渗透用例 406）
package com.aidemo.api.bi.service.impl;

import com.aidemo.api.bi.entity.BiChartView;
import com.aidemo.api.bi.entity.BiPanelPublished;
import com.aidemo.api.bi.mapper.BiChartViewMapper;
import com.aidemo.api.bi.mapper.BiPanelDesignMapper;
import com.aidemo.api.bi.mapper.BiPanelFilterMapper;
import com.aidemo.api.bi.mapper.BiPanelGroupMapper;
import com.aidemo.api.bi.mapper.BiPanelHomeScopeMapper;
import com.aidemo.api.bi.mapper.BiPanelLinkMapper;
import com.aidemo.api.bi.mapper.BiPanelPublishedMapper;
import com.aidemo.api.bi.mapper.BiPanelShareMapper;
import com.aidemo.api.bi.service.PanelService;
import com.aidemo.api.bi.vo.ChartBatchSaveRequest;
import com.aidemo.api.bi.vo.ChartSaveRequest;
import com.aidemo.api.bi.vo.ChartVO;
import com.aidemo.common.exception.BusinessException;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * SEC-005b/N2/N3 P1 图表域越权收口回归（COD-GEN-11，渗透用例 406）。
 *
 * <p>回归点：
 * <ul>
 *   <li>A 用户图表，B 用户改（saveChart 更新分支）→ 403，不落库；</li>
 *   <li>B 用户删（delete / batchSaveCharts.deletedIds）→ 403；</li>
 *   <li>B 用户把图表挂载到 A 用户大屏（saveChart 新建 / batch charts.panelId）→ 403；</li>
 *   <li>发布回退分支（无冻结内容）：跨 panelId 的 chartId → 返回 null（走现有 404 语义）；</li>
 *   <li>batch-save 批量上限：charts 超过 200 → 校验失败（@Size，400 语义）。</li>
 * </ul>
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("ChartAccessGuard - 图表域归属校验回归")
class ChartAccessGuardTest {

    private static final Long A_PANEL = 100L;
    private static final Long ALICE_CHART = 1L;

    @Mock
    private BiChartViewMapper chartViewMapper;
    /** 归属校验统一走 PanelService#assureWriteAccess（创建者本人/admin），单测以 403 抛出模拟拒绝 */
    @Mock
    private PanelService panelService;

    private ChartServiceImpl chartService;

    // getPublishedChartVO 回退分支用（PanelServiceImpl @InjectMocks）
    @Mock
    private com.aidemo.api.bi.mapper.BiPanelPublishedMapper panelPublishedMapper;

    @InjectMocks
    private PanelServiceImpl panelServiceImpl;

    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    @BeforeEach
    void setUp() {
        // IdUtil 是 Spring 注入的静态持有者，单测里手动装配雪花生成器（与 LinkServiceImplSecurityTest 同法）
        new com.aidemo.common.util.IdUtil().setIdGenerator(new com.aidemo.common.id.SnowflakeIdGenerator(0L, 0L));
        chartService = new ChartServiceImpl(chartViewMapper, panelService);
    }

    private BiChartView chart(Long id, Long panelId) {
        BiChartView entity = new BiChartView();
        entity.setId(id);
        entity.setPanelId(panelId);
        entity.setName("alice-chart");
        entity.setType("bar");
        entity.setRender("echarts");
        entity.setResultCount(1000);
        entity.setRefreshEnable(0);
        entity.setRefreshTime(60);
        return entity;
    }

    private void deny(Long panelId, String operator) {
        doThrow(new BusinessException(403, "仅大屏创建者可执行该操作"))
                .when(panelService).assureWriteAccess(panelId, operator);
    }

    @Nested
    @DisplayName("改 - saveChart 更新分支")
    class UpdateTests {

        @Test
        @DisplayName("B 用户更新 A 用户图表（图表实际归属大屏不可写）→ 403，不落库")
        void shouldRejectUpdateOfForeignChart() {
            // mallory 目标大屏写自己的 200（可写），但传 id 指向 A 挂在 A_PANEL 的图表 → 更新分支按实际归属拦截
            when(chartViewMapper.selectById(ALICE_CHART)).thenReturn(chart(ALICE_CHART, A_PANEL));
            doNothing().when(panelService).assureWriteAccess(200L, "mallory");
            deny(A_PANEL, "mallory");

            ChartSaveRequest request = new ChartSaveRequest();
            request.setId(ALICE_CHART);
            request.setName("hacked");

            BusinessException e = assertThrows(BusinessException.class,
                    () -> chartService.saveChart(200L, request, "mallory"));
            assertEquals(403, e.getCode());
            verify(chartViewMapper, never()).updateById(any(BiChartView.class));
            verify(chartViewMapper, never()).insert(any(BiChartView.class));
        }

        @Test
        @DisplayName("B 用户把新图表挂到 A 用户大屏（目标大屏不可写）→ 403，不落库")
        void shouldRejectMountToForeignPanel() {
            deny(A_PANEL, "mallory");

            ChartSaveRequest request = new ChartSaveRequest();
            request.setName("injected");

            BusinessException e = assertThrows(BusinessException.class,
                    () -> chartService.saveChart(A_PANEL, request, "mallory"));
            assertEquals(403, e.getCode());
            verify(chartViewMapper, never()).insert(any(BiChartView.class));
        }
    }

    @Nested
    @DisplayName("删 - delete 与批量删除")
    class DeleteTests {

        @Test
        @DisplayName("B 用户删除 A 用户图表 → 403，不执行 deleteById")
        void shouldRejectDeleteOfForeignChart() {
            when(chartViewMapper.selectById(ALICE_CHART)).thenReturn(chart(ALICE_CHART, A_PANEL));
            deny(A_PANEL, "mallory");

            BusinessException e = assertThrows(BusinessException.class,
                    () -> chartService.delete(ALICE_CHART, "mallory"));
            assertEquals(403, e.getCode());
            verify(chartViewMapper, never()).deleteById(anyLong());
        }

        @Test
        @DisplayName("batch-save deletedIds 携带他人图表 ID → 403，同事务整体拒绝")
        void shouldRejectBatchDeleteOfForeignChart() {
            when(chartViewMapper.selectById(ALICE_CHART)).thenReturn(chart(ALICE_CHART, A_PANEL));
            deny(A_PANEL, "mallory");

            BusinessException e = assertThrows(BusinessException.class,
                    () -> chartService.batchSaveCharts(A_PANEL, null, List.of(ALICE_CHART.toString()), "mallory"));
            assertEquals(403, e.getCode());
            verify(chartViewMapper, never()).deleteById(anyLong());
        }
    }

    @Nested
    @DisplayName("挂载 - batch-save 每张图表 panelId 校验")
    class BatchMountTests {

        @Test
        @DisplayName("batch charts 内某张图表 panelId 指向他人大屏 → 403，且不执行批量插入")
        void shouldRejectBatchMountToForeignPanel() {
            deny(A_PANEL, "mallory");

            ChartSaveRequest item = new ChartSaveRequest();
            item.setName("injected");
            item.setPanelId(A_PANEL);

            BusinessException e = assertThrows(BusinessException.class,
                    () -> chartService.batchSaveCharts(null, List.of(item), null, "mallory"));
            assertEquals(403, e.getCode());
            verify(chartViewMapper, never()).insertBatch(anyList());
        }

        @Test
        @DisplayName("属主批量保存 → 新建图表走 insertBatch（SEC-024 批量插入），返回顺序 ID")
        void shouldBatchInsertForOwner() {
            ChartSaveRequest item = new ChartSaveRequest();
            item.setName("mine");

            List<String> ids = chartService.batchSaveCharts(A_PANEL, List.of(item), null, "alice");

            assertEquals(1, ids.size());
            verify(chartViewMapper).insertBatch(anyList());
            verify(chartViewMapper, never()).insert(any(BiChartView.class));
        }
    }

    @Nested
    @DisplayName("发布回退分支 - getPublishedChartVO 跨大屏 chartId")
    class FallbackTests {

        @Test
        @DisplayName("无冻结内容回退实时行：chartId 实际归属其他大屏 → 返回 null（404 语义）")
        void shouldRejectCrossPanelChartInFallback() {
            when(panelPublishedMapper.selectByPanelId(A_PANEL)).thenReturn(null);
            when(chartViewMapper.selectById(ALICE_CHART)).thenReturn(chart(ALICE_CHART, 999L));

            assertNull(panelServiceImpl.getPublishedChartVO(A_PANEL, ALICE_CHART));
        }

        @Test
        @DisplayName("无冻结内容回退实时行：chartId 归属一致 → 正常返回")
        void shouldReturnLiveChartWhenPanelMatches() {
            when(panelPublishedMapper.selectByPanelId(A_PANEL)).thenReturn(null);
            when(chartViewMapper.selectById(ALICE_CHART)).thenReturn(chart(ALICE_CHART, A_PANEL));

            ChartVO vo = panelServiceImpl.getPublishedChartVO(A_PANEL, ALICE_CHART);
            assertNotNull(vo);
            assertEquals(ALICE_CHART, vo.getId());
        }

        @Test
        @DisplayName("有冻结内容时按冻结数据返回，不回退实时行")
        void shouldUseFrozenContentWhenPresent() {
            BiPanelPublished pp = new BiPanelPublished();
            pp.setPanelId(A_PANEL);
            pp.setContent("{\"charts\":[{\"id\":" + ALICE_CHART + ",\"name\":\"frozen\",\"type\":\"bar\"}]}");
            when(panelPublishedMapper.selectByPanelId(A_PANEL)).thenReturn(pp);

            ChartVO vo = panelServiceImpl.getPublishedChartVO(A_PANEL, ALICE_CHART);
            assertNotNull(vo);
            assertEquals("frozen", vo.getName());
            verify(chartViewMapper, never()).selectById(anyLong());
        }
    }

    @Nested
    @DisplayName("批量上限 - ChartBatchSaveRequest @Size")
    class BatchSizeTests {

        @Test
        @DisplayName("charts 超过 200 → 校验不通过（Controller @Valid 转 400）")
        void shouldRejectChartsOver200() {
            ChartBatchSaveRequest request = new ChartBatchSaveRequest();
            request.setPanelId(A_PANEL);
            List<ChartSaveRequest> charts = new ArrayList<>();
            for (int i = 0; i < 201; i++) {
                ChartSaveRequest item = new ChartSaveRequest();
                item.setName("c" + i);
                charts.add(item);
            }
            request.setCharts(charts);

            Set<ConstraintViolation<ChartBatchSaveRequest>> violations = validator.validate(request);
            assertFalse(violations.isEmpty());
            assertTrue(violations.stream().anyMatch(v -> v.getPropertyPath().toString().contains("charts")));
        }

        @Test
        @DisplayName("deletedIds 超过 200 → 校验不通过")
        void shouldRejectDeletedIdsOver200() {
            ChartBatchSaveRequest request = new ChartBatchSaveRequest();
            request.setPanelId(A_PANEL);
            List<String> deletedIds = new ArrayList<>();
            for (int i = 0; i < 201; i++) {
                deletedIds.add(String.valueOf(i + 1));
            }
            request.setDeletedIds(deletedIds);

            Set<ConstraintViolation<ChartBatchSaveRequest>> violations = validator.validate(request);
            assertFalse(violations.isEmpty());
            assertTrue(violations.stream().anyMatch(v -> v.getPropertyPath().toString().contains("deletedIds")));
        }

        @Test
        @DisplayName("边界 200 条 → 校验通过")
        void shouldAcceptExactly200() {
            ChartBatchSaveRequest request = new ChartBatchSaveRequest();
            request.setPanelId(A_PANEL);
            List<ChartSaveRequest> charts = new ArrayList<>();
            for (int i = 0; i < 200; i++) {
                ChartSaveRequest item = new ChartSaveRequest();
                item.setName("c" + i);
                charts.add(item);
            }
            request.setCharts(charts);
            request.setDeletedIds(List.of("1"));

            Set<ConstraintViolation<ChartBatchSaveRequest>> violations = validator.validate(request);
            assertTrue(violations.isEmpty());
        }
    }
}
