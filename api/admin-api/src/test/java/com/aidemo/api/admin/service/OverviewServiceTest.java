// 首页概览服务行为测试：全量成功、单库失败降级 0、驾驶舱失败返回空列表
package com.aidemo.api.admin.service;

import com.aidemo.api.admin.mapper.SysMicroAppMapper;
import com.aidemo.api.admin.service.impl.OverviewServiceImpl;
import com.aidemo.api.admin.vo.OverviewVO;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class OverviewServiceTest {

    @Mock
    private SysMicroAppMapper sysMicroAppMapper;

    @InjectMocks
    private OverviewServiceImpl service;

    @Test
    @DisplayName("全量成功：4 项 KPI 与驾驶舱列表按契约顺序返回")
    void overviewAllSuccess() {
        when(sysMicroAppMapper.countOverviewUsers()).thenReturn(1286L);
        when(sysMicroAppMapper.countOverviewPanels()).thenReturn(48L);
        when(sysMicroAppMapper.countOverviewDatasets()).thenReturn(326L);
        when(sysMicroAppMapper.countOverviewAlerts()).thenReturn(17L);
        when(sysMicroAppMapper.selectOverviewDashboards()).thenReturn(List.of(dashboard("382989149268869120", "B3-pane")));

        OverviewVO vo = service.overview();

        assertEquals(4, vo.getKpis().size());
        assertEquals("users", vo.getKpis().get(0).getKey());
        assertEquals("平台用户", vo.getKpis().get(0).getLabel());
        assertEquals(1286L, vo.getKpis().get(0).getValue());
        assertEquals("人", vo.getKpis().get(0).getSuffix());
        assertEquals("panels", vo.getKpis().get(1).getKey());
        assertEquals(48L, vo.getKpis().get(1).getValue());
        assertEquals("datasets", vo.getKpis().get(2).getKey());
        assertEquals(326L, vo.getKpis().get(2).getValue());
        assertEquals("alerts", vo.getKpis().get(3).getKey());
        assertEquals(17L, vo.getKpis().get(3).getValue());
        assertEquals(1, vo.getDashboards().size());
        assertEquals("382989149268869120", vo.getDashboards().get(0).getId());
    }

    @Test
    @DisplayName("单库失败/空值：对应 KPI 记 0，其余项不受影响")
    void overviewDegradesSingleMetric() {
        when(sysMicroAppMapper.countOverviewUsers()).thenReturn(1L);
        when(sysMicroAppMapper.countOverviewPanels()).thenThrow(new RuntimeException("data_bi unavailable"));
        when(sysMicroAppMapper.countOverviewDatasets()).thenReturn(null);
        when(sysMicroAppMapper.countOverviewAlerts()).thenReturn(17L);
        when(sysMicroAppMapper.selectOverviewDashboards()).thenReturn(List.of());

        OverviewVO vo = service.overview();

        assertEquals(1L, vo.getKpis().get(0).getValue());
        assertEquals(0L, vo.getKpis().get(1).getValue());
        assertEquals(0L, vo.getKpis().get(2).getValue());
        assertEquals(17L, vo.getKpis().get(3).getValue());
    }

    @Test
    @DisplayName("驾驶舱查询失败：返回空列表且 KPI 正常")
    void overviewDashboardsFailure() {
        when(sysMicroAppMapper.countOverviewUsers()).thenReturn(1L);
        when(sysMicroAppMapper.countOverviewPanels()).thenReturn(2L);
        when(sysMicroAppMapper.countOverviewDatasets()).thenReturn(3L);
        when(sysMicroAppMapper.countOverviewAlerts()).thenReturn(4L);
        when(sysMicroAppMapper.selectOverviewDashboards()).thenThrow(new RuntimeException("data_bi unavailable"));

        OverviewVO vo = service.overview();

        assertTrue(vo.getDashboards().isEmpty());
        assertEquals(4, vo.getKpis().size());
        assertEquals(4L, vo.getKpis().get(3).getValue());
    }

    private OverviewVO.DashboardVO dashboard(String id, String name) {
        OverviewVO.DashboardVO item = new OverviewVO.DashboardVO();
        item.setId(id);
        item.setName(name);
        return item;
    }
}
