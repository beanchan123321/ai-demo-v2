package com.aidemo.api.bi.service;

import com.aidemo.api.bi.client.DataWarehouseClient;
import com.aidemo.api.bi.vo.ChartVO;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SemanticChartRefreshHelperTest {

    @Mock
    private DataWarehouseClient dataWarehouseClient;

    private SemanticChartRefreshHelper helper;

    @BeforeEach
    void setUp() {
        helper = new SemanticChartRefreshHelper(dataWarehouseClient, new ObjectMapper());
    }

    @Test
    void legacyDatasetChartShouldNotTriggerSemanticMode() {
        ChartVO legacy = new ChartVO();
        legacy.setId(1L);
        legacy.setTableId(1001L);
        assertFalse(helper.isSemanticMql(legacy, Map.of("tableId", 1001L)));
    }

    @Test
    @SuppressWarnings("unchecked")
    void semanticMqlChartShouldMergePanelFiltersAndTimeRangeWithoutLlm() {
        ChartVO chart = new ChartVO();
        chart.setId(2L);
        chart.setAdvancedConfig("""
                {
                  "queryMode": "SEMANTIC_MQL",
                  "mqlSpec": {
                    "version": "1.0",
                    "metrics": [{"code": "high_risk_audit_cnt"}],
                    "dimensions": [{"code": "dept_name"}],
                    "timeRange": {"dimCode": "stat_date", "start": "2026-11-01", "end": "2026-11-30", "granularity": "DAY"},
                    "filters": [{"dimCode": "user_status", "op": "EQ", "value": "ENABLED"}]
                  }
                }
                """);

        Map<String, Object> req = Map.of(
                "chartId", 2L,
                "panelFilters", List.of(Map.of("fieldName", "dept_id", "op", "EQ", "value", 200)),
                "timeRange", Map.of("start", "2026-12-01", "end", "2026-12-08", "granularity", "MONTH")
        );

        assertTrue(helper.isSemanticMql(chart, req));
        when(dataWarehouseClient.executeSemanticMql(any(), eq(88L), eq("bean"))).thenReturn(Map.of(
                "querySource", "SEMANTIC",
                "fields", List.of(Map.of("name", "dept_name"), Map.of("name", "high_risk_audit_cnt")),
                "data", List.of(Map.of("dept_name", "安全部", "high_risk_audit_cnt", 12))
        ));

        Map<String, Object> resp = helper.refreshChartData(chart, req, 88L, "bean");
        assertEquals("SEMANTIC", resp.get("querySource"));

        ArgumentCaptor<Map<String, Object>> mqlCaptor = ArgumentCaptor.forClass(Map.class);
        verify(dataWarehouseClient).executeSemanticMql(mqlCaptor.capture(), eq(88L), eq("bean"));
        Map<String, Object> mergedMql = mqlCaptor.getValue();
        List<Map<String, Object>> filters = (List<Map<String, Object>>) mergedMql.get("filters");
        assertEquals(2, filters.size());
        Map<String, Object> tr = (Map<String, Object>) mergedMql.get("timeRange");
        assertEquals("2026-12-01", tr.get("start"));
        assertEquals("MONTH", tr.get("granularity"));

        // Export matrix conversion
        Map<String, Object> exportPayload = helper.toExportPayload(resp);
        List<List<Object>> matrix = (List<List<Object>>) exportPayload.get("data");
        assertEquals(List.of("安全部", 12), matrix.get(0));
    }

    @Test
    void semanticDrilldownShouldRouteToDrilldownEndpoint() {
        ChartVO chart = new ChartVO();
        chart.setId(3L);
        when(dataWarehouseClient.executeSemanticDrilldown(any(), eq(88L), eq("bean")))
                .thenReturn(Map.of("querySource", "DATASET", "data", List.of(Map.of("id", 1L))));

        Map<String, Object> drillReq = Map.of(
                "metricCode", "high_risk_audit_cnt",
                "filters", List.of(Map.of("dimCode", "dept_name", "op", "EQ", "value", "安全部"))
        );
        Map<String, Object> resp = helper.drillChartData(chart, drillReq, 88L, "bean");
        assertEquals("DATASET", resp.get("querySource"));
        verify(dataWarehouseClient).executeSemanticDrilldown(any(), eq(88L), eq("bean"));
    }

    @Test
    @SuppressWarnings("unchecked")
    void savedChartMustIgnoreTamperedRequestMqlSpecAndExportRaisesLimit() {
        ChartVO saved = new ChartVO();
        saved.setId(9L);
        saved.setAdvancedConfig("""
                {
                  "queryMode": "SEMANTIC_MQL",
                  "mqlSpec": {
                    "version": "1.0",
                    "metrics": [{"code": "safe_metric"}],
                    "limit": 50
                  }
                }
                """);
        when(dataWarehouseClient.executeSemanticMql(any(), eq(88L), eq("bean")))
                .thenReturn(Map.of("querySource", "SEMANTIC", "fields", List.of(), "data", List.of()));

        Map<String, Object> tamperedReq = new java.util.LinkedHashMap<>();
        tamperedReq.put("queryMode", "SEMANTIC_MQL");
        tamperedReq.put("mqlSpec", Map.of("metrics", List.of(Map.of("code", "stolen_metric"))));
        tamperedReq.put("_exportMode", Boolean.TRUE);

        helper.refreshChartData(saved, tamperedReq, 88L, "bean");
        ArgumentCaptor<Map<String, Object>> captor = ArgumentCaptor.forClass(Map.class);
        verify(dataWarehouseClient).executeSemanticMql(captor.capture(), eq(88L), eq("bean"));
        List<Map<String, Object>> metrics = (List<Map<String, Object>>) captor.getValue().get("metrics");
        assertEquals("safe_metric", metrics.get(0).get("code"));
        assertEquals(1000, captor.getValue().get("limit"));
    }
}
