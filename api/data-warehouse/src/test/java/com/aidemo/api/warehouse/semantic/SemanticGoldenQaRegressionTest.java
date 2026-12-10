package com.aidemo.api.warehouse.semantic;

import com.aidemo.api.warehouse.entity.DwDatasetTable;
import com.aidemo.api.warehouse.mapper.DwDatasetFieldMapper;
import com.aidemo.api.warehouse.mapper.DwDatasetTableMapper;
import com.aidemo.api.warehouse.mapper.DwDatasourceMapper;
import com.aidemo.api.warehouse.provider.ProviderFactory;
import com.aidemo.api.warehouse.semantic.askdata.drilldown.SemanticDrilldownService;
import com.aidemo.api.warehouse.semantic.askdata.guardrail.SemanticGuardrailService;
import com.aidemo.api.warehouse.semantic.askdata.router.SemanticAskDataRouter;
import com.aidemo.api.warehouse.semantic.compiler.MqlQuery;
import com.aidemo.api.warehouse.semantic.compiler.MqlValidationException;
import com.aidemo.api.warehouse.semantic.compiler.MqlValidator;
import com.aidemo.api.warehouse.semantic.compiler.SemanticQueryCompiler;
import com.aidemo.api.warehouse.semantic.controller.SemanticQueryController;
import com.aidemo.api.warehouse.semantic.metadata.dto.SemanticMetadataDtos.ApprovalReq;
import com.aidemo.api.warehouse.semantic.metadata.entity.SemDimension;
import com.aidemo.api.warehouse.semantic.metadata.entity.SemMetric;
import com.aidemo.api.warehouse.semantic.metadata.entity.SemModel;
import com.aidemo.api.warehouse.semantic.metadata.entity.SemRelation;
import com.aidemo.api.warehouse.semantic.metadata.mapper.SemDimensionMapper;
import com.aidemo.api.warehouse.semantic.metadata.mapper.SemGoldenQaMapper;
import com.aidemo.api.warehouse.semantic.metadata.mapper.SemMetricMapper;
import com.aidemo.api.warehouse.semantic.metadata.mapper.SemModelMapper;
import com.aidemo.api.warehouse.semantic.metadata.mapper.SemRelationMapper;
import com.aidemo.api.warehouse.semantic.metadata.service.SemanticAccessGuard;
import com.aidemo.api.warehouse.semantic.metadata.service.SemanticApprovalStatus;
import com.aidemo.api.warehouse.semantic.metadata.service.SemanticMetadataService;
import com.aidemo.api.warehouse.semantic.sync.SemanticIndexSyncListener;
import com.aidemo.api.warehouse.semantic.sync.SemanticRetrievalClient;
import com.aidemo.api.warehouse.service.DataIntelligenceService;
import com.aidemo.api.warehouse.service.DatasetService;
import com.aidemo.api.warehouse.service.SqlParamInjector;
import com.aidemo.api.warehouse.service.impl.AiDataQueryServiceImpl;
import com.aidemo.api.warehouse.util.BiSqlValidator;
import com.aidemo.api.warehouse.vo.QueryRequest;
import com.aidemo.api.warehouse.vo.QueryResponse;
import com.aidemo.common.exception.BusinessException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 语义层 Golden QA 离线回归评测集（10 项核心场景，零外部网络依赖，可直接纳入 CI 门禁）。
 */
@ExtendWith(MockitoExtension.class)
class SemanticGoldenQaRegressionTest {

    @Mock
    private SemModelMapper modelMapper;
    @Mock
    private SemMetricMapper metricMapper;
    @Mock
    private SemDimensionMapper dimensionMapper;
    @Mock
    private SemRelationMapper relationMapper;
    @Mock
    private DwDatasetTableMapper datasetTableMapper;
    @Mock
    private DatasetService datasetService;
    @Mock
    private SemanticGuardrailService guardrailService;
    @Mock
    private SemanticRetrievalClient retrievalClient;
    @Mock
    private SemGoldenQaMapper goldenQaMapper;

    private MqlValidator validator;
    private SemanticQueryCompiler compiler;
    private SemanticDrilldownService drilldownService;
    private SemanticAskDataRouter router;

    @BeforeEach
    void setUp() {
        ObjectMapper om = new ObjectMapper();
        validator = new MqlValidator(modelMapper, metricMapper, dimensionMapper, relationMapper, datasetTableMapper, om);
        compiler = new SemanticQueryCompiler(new BiSqlValidator());
        drilldownService = new SemanticDrilldownService(
                metricMapper, modelMapper, dimensionMapper, datasetTableMapper, datasetService, guardrailService, om);
        router = new SemanticAskDataRouter(retrievalClient, goldenQaMapper, validator, compiler, guardrailService, om);

        SemModel auditModel = model(10L, "audit_model", 1001L, "ads_ont_audit_log", "is_deleted = 0");
        SemModel orderModel = model(20L, "order_fact", 2001L, "ads_order_fact", "status != 'CANCELLED'");
        SemModel refundModel = model(21L, "refund_fact", 2002L, "ads_refund_fact", null);
        lenient().when(modelMapper.selectById(10L)).thenReturn(auditModel);
        lenient().when(modelMapper.selectById(20L)).thenReturn(orderModel);
        lenient().when(modelMapper.selectById(21L)).thenReturn(refundModel);
        lenient().when(datasetTableMapper.selectById(1001L)).thenReturn(ds(1001L, "ads_ont_audit_log"));
        lenient().when(datasetTableMapper.selectById(2001L)).thenReturn(ds(2001L, "ads_order_fact"));
        lenient().when(datasetTableMapper.selectById(2002L)).thenReturn(ds(2002L, "ads_refund_fact"));

        SemMetric totalAudit = metric(1L, "audit_total_cnt", "总审计次数", "ATOMIC", 10L, "COUNT", "id", null, null, null);
        SemMetric highRisk = metric(2L, "high_risk_cnt", "高风险次数", "DERIVED", 10L, "COUNT", "id", "risk_level = 3", null, "[\"id\",\"operator_name\"]");
        SemMetric failAudit = metric(3L, "fail_audit_cnt", "失败次数", "DERIVED", 10L, "COUNT", "id", "success = 0", null, null);
        SemMetric highRiskRate = metric(4L, "high_risk_rate", "高风险占比", "RATIO", 10L, null, "${high_risk_cnt} / ${audit_total_cnt}", null, "[\"high_risk_cnt\",\"audit_total_cnt\"]", null);
        SemMetric draftMetric = metric(5L, "draft_secret_cnt", "未发布指标", "ATOMIC", 10L, "COUNT", "id", null, null, null);
        draftMetric.setApprovalStatus(SemanticApprovalStatus.DRAFT);

        SemMetric orderAmt = metric(11L, "order_amount", "订单金额", "ATOMIC", 20L, "SUM", "amount", null, null, null);
        SemMetric refundAmt = metric(12L, "refund_amount", "退款金额", "ATOMIC", 21L, "SUM", "refund_amount", null, null, null);
        SemMetric refundRate = metric(13L, "refund_rate", "退款率", "RATIO", null, null, "${refund_amount} / ${order_amount}", null, "[\"refund_amount\",\"order_amount\"]", null);

        lenient().when(metricMapper.selectByCode("audit_total_cnt")).thenReturn(totalAudit);
        lenient().when(metricMapper.selectByCode("high_risk_cnt")).thenReturn(highRisk);
        lenient().when(metricMapper.selectByCode("fail_audit_cnt")).thenReturn(failAudit);
        lenient().when(metricMapper.selectByCode("high_risk_rate")).thenReturn(highRiskRate);
        lenient().when(metricMapper.selectByCode("draft_secret_cnt")).thenReturn(draftMetric);
        lenient().when(metricMapper.selectByCode("order_amount")).thenReturn(orderAmt);
        lenient().when(metricMapper.selectByCode("refund_amount")).thenReturn(refundAmt);
        lenient().when(metricMapper.selectByCode("refund_rate")).thenReturn(refundRate);

        SemDimension deptDim = dim(101L, 10L, "dept_id", "dept_id", "BIGINT", "dept_id", "CURRENT_USER_DEPT");
        SemDimension dateDim = dim(102L, 10L, "stat_date", "stat_date", "DATE", "stat_date", null);
        SemDimension orderDept = dim(201L, 20L, "dept_id", "dept_id", "BIGINT", "dept_id", "CURRENT_DEPT_AND_CHILDREN");
        SemDimension refundDept = dim(202L, 21L, "dept_id", "org_dept_id", "BIGINT", "dept_id", "CURRENT_DEPT_AND_CHILDREN");
        lenient().when(dimensionMapper.selectList(10L, null, "ACTIVE")).thenReturn(List.of(deptDim, dateDim));
        lenient().when(dimensionMapper.selectList(20L, null, "ACTIVE")).thenReturn(List.of(orderDept));
        lenient().when(dimensionMapper.selectList(21L, null, "ACTIVE")).thenReturn(List.of(refundDept));

        SemRelation rel = new SemRelation();
        rel.setId(301L);
        rel.setCode("rel_order_refund");
        rel.setLeftModelId(20L);
        rel.setRightModelId(21L);
        rel.setCardinality("1:N");
        rel.setJoinKeysJson("[{\"leftCol\":\"order_id\",\"rightCol\":\"order_id\"}]");
        rel.setStatus("ACTIVE");
        lenient().when(relationMapper.selectList(null, "ACTIVE")).thenReturn(List.of(rel));
    }

    @Test
    @DisplayName("QA-01: 单模型原子指标统计")
    void qa01SingleModelAtomicMetric() {
        MqlQuery mql = mql(List.of("audit_total_cnt"), List.of("dept_id"));
        var res = compiler.compile(validator.validate(mql),
                new SqlParamInjector.UserContext(88L, "bean", "Bean", 200L, List.of("200")));
        assertFalse(res.multiFactCte());
        assertTrue(res.sql().contains("COUNT(`id`) AS `audit_total_cnt`"));
    }

    @Test
    @DisplayName("QA-02: 同模型多派生指标共存（CASE WHEN 条件聚合不串条件）")
    void qa02MultiDerivedConditionalAggregation() {
        MqlQuery mql = mql(List.of("high_risk_cnt", "fail_audit_cnt"), List.of("dept_id"));
        var res = compiler.compile(validator.validate(mql),
                new SqlParamInjector.UserContext(88L, "bean", "Bean", 200L, List.of("200")));
        assertTrue(res.sql().contains("CASE WHEN (risk_level = 3) THEN 1 END"));
        assertTrue(res.sql().contains("CASE WHEN (success = 0) THEN 1 END"));
    }

    @Test
    @DisplayName("QA-03: 复合比率指标（NULLIF 除零保护）")
    void qa03RatioNullIfZeroProtection() {
        MqlQuery mql = mql(List.of("high_risk_rate"), List.of());
        var res = compiler.compile(validator.validate(mql),
                new SqlParamInjector.UserContext(88L, "bean", "Bean", 200L, List.of("200")));
        assertTrue(res.sql().contains("NULLIF("));
        assertTrue(res.sql().contains("ROUND("));
    }

    @Test
    @DisplayName("QA-04: 自然月环比 MOM（MONTHS_ADD 对齐 + 2026-10-31 月末对齐）")
    void qa04MomMonthEndAndBucketShift() {
        MqlQuery mql = mql(List.of("high_risk_cnt"), List.of("stat_date"));
        mql.setTimeRange(tr("stat_date", "2026-11-01", "2026-11-30", "MONTH"));
        mql.setCompare(cmp("MOM", "RATE"));
        var res = compiler.compile(validator.validate(mql),
                new SqlParamInjector.UserContext(88L, "bean", "Bean", 200L, List.of("200")));
        assertTrue(res.sql().contains("MONTHS_ADD(DATE_TRUNC(`stat_date`, 'month'), 1)"));
        assertTrue(res.params().contains("2026-10-31"));
    }

    @Test
    @DisplayName("QA-05: 同比 YOY 与无时间维度汇总对比")
    void qa05YoyAndNoTimeDimensionSummary() {
        MqlQuery mql = mql(List.of("audit_total_cnt"), List.of());
        mql.setTimeRange(tr("stat_date", "2026-01-01", "2026-12-31", "YEAR"));
        mql.setCompare(cmp("YOY", "DIFF"));
        var res = compiler.compile(validator.validate(mql),
                new SqlParamInjector.UserContext(88L, "bean", "Bean", 200L, List.of("200")));
        assertTrue(res.sql().contains("ON 1 = 1"));
        assertTrue(res.params().contains("2025-01-01"));
        assertTrue(res.params().contains("2025-12-31"));
    }

    @Test
    @DisplayName("QA-06: 跨模型 Multi-fact 1:N 防扇出 CTE 聚合")
    void qa06MultiFactAntiFanOutCte() {
        MqlQuery mql = mql(List.of("order_amount", "refund_amount", "refund_rate"), List.of("dept_id"));
        var res = compiler.compile(validator.validate(mql),
                new SqlParamInjector.UserContext(88L, "bean", "Bean", 200L, List.of("200")));
        assertTrue(res.multiFactCte());
        assertTrue(res.sql().contains("FULL OUTER JOIN cte_m2"));
        assertTrue(res.sql().contains("COALESCE(cte_m1.`dept_id`, cte_m2.`dept_id`)"));
    }

    @Test
    @DisplayName("QA-07: CURRENT_USER_DEPT / CURRENT_DEPT_AND_CHILDREN 最内层 RLS 下推")
    void qa07InnermostRlsPushdown() {
        SqlParamInjector.UserContext userCtx = new SqlParamInjector.UserContext(88L, "bean", "Bean", 200L, List.of("200", "201"));
        MqlQuery mql = mql(List.of("order_amount", "refund_amount"), List.of("dept_id"));
        var res = compiler.compile(validator.validate(mql), userCtx);
        assertTrue(res.sql().contains("`dept_id` IN (?, ?)"));
        assertTrue(res.sql().contains("`org_dept_id` IN (?, ?)"));
        assertEquals(List.of("200", "201", "200", "201"), res.params());
    }

    @Test
    @DisplayName("QA-08: 未发布指标 / 非法维度拦截与澄清")
    void qa08UnpublishedMetricAndIllegalDimensionBlocked() {
        MqlQuery draft = mql(List.of("draft_secret_cnt"), List.of());
        assertThrows(MqlValidationException.class, () -> validator.validate(draft));

        MqlQuery badDim = mql(List.of("audit_total_cnt"), List.of("non_existent_dim"));
        MqlValidationException ex = assertThrows(MqlValidationException.class, () -> validator.validate(badDim));
        assertTrue(ex.isClarificationRequired());
    }

    @Test
    @DisplayName("QA-09: 语义指标下钻至底层 Dataset 明细（保留 filter_expr + RLS）")
    @SuppressWarnings("unchecked")
    void qa09SemanticDrilldownPreservesFilterAndRls() {
        when(guardrailService.loadUserContext(88L))
                .thenReturn(new SqlParamInjector.UserContext(88L, "bean", "Bean", 200L, List.of("200")));
        when(guardrailService.executeParameterized(anyString(), anyList(), anyString(), any(), any()))
                .thenReturn(List.of(Map.of("id", 1L, "operator_name", "alice")));

        SemanticDrilldownService.DrilldownRequest req = new SemanticDrilldownService.DrilldownRequest();
        req.setMetricCode("high_risk_cnt");
        req.setUserId(88L);
        QueryResponse resp = drilldownService.drilldown(req);
        assertEquals("DATASET", resp.getQuerySource());

        ArgumentCaptor<String> sqlCaptor = ArgumentCaptor.forClass(String.class);
        verify(guardrailService).executeParameterized(sqlCaptor.capture(), anyList(), anyString(), any(), any());
        assertTrue(sqlCaptor.getValue().contains("(risk_level = 3)"));
        assertTrue(sqlCaptor.getValue().contains("`dept_id` = ?"));
    }

    @Test
    @DisplayName("QA-10: askdata.semantic.enabled=false 与无命中指标平滑回退 DATASET 路径")
    void qa10FeatureFlagOffAndNoHitFallback() {
        // 1. 开关关闭时 100% 走原链路
        ReflectionTestUtils.setField(router, "semanticEnabled", false);
        AiDataQueryServiceImpl askService = new AiDataQueryServiceImpl(
                datasetTableMapper, mock(DwDatasourceMapper.class), mock(DwDatasetFieldMapper.class),
                mock(ProviderFactory.class), new BiSqlValidator(), new ObjectMapper(), null);
        askService.setSemanticAskDataRouter(router);

        QueryRequest req = new QueryRequest();
        req.setQuestion("查看明细原表");
        assertThrows(BusinessException.class, () -> askService.query(req)); // falls through to datasetId check

        // 2. 开关开启但未命中指标 -> 返回 empty 交由 DATASET 轨
        ReflectionTestUtils.setField(router, "semanticEnabled", true);
        when(retrievalClient.search(anyString(), anyList(), org.mockito.ArgumentMatchers.anyInt())).thenReturn(List.of());
        Optional<QueryResponse> opt = router.tryRouteSemantic("随便导出原始日志", 88L, "t-10");
        assertTrue(opt.isEmpty());
    }

    private static SemModel model(Long id, String code, Long dsId, String table, String defFilter) {
        SemModel m = new SemModel();
        m.setId(id);
        m.setCode(code);
        m.setName(code);
        m.setDatasetId(dsId);
        m.setPrimaryKeyCol("id");
        m.setDefaultFilterSql(defFilter);
        m.setApprovalStatus(SemanticApprovalStatus.PUBLISHED);
        return m;
    }

    private static DwDatasetTable ds(Long id, String table) {
        DwDatasetTable t = new DwDatasetTable();
        t.setId(id);
        t.setDorisTable(table);
        t.setDeleted(0);
        return t;
    }

    private static SemMetric metric(Long id, String code, String name, String type, Long modelId,
                                    String aggType, String aggExpr, String filterExpr, String refs, String drillCols) {
        SemMetric m = new SemMetric();
        m.setId(id);
        m.setCode(code);
        m.setName(name);
        m.setMetricType(type);
        m.setModelId(modelId);
        m.setAggType(aggType);
        m.setAggExpr(aggExpr);
        m.setFilterExpr(filterExpr);
        m.setRefMetricCodesJson(refs);
        m.setDrilldownColumnsJson(drillCols);
        m.setPrecisionScale(4);
        m.setApprovalStatus(SemanticApprovalStatus.PUBLISHED);
        return m;
    }

    private static SemDimension dim(Long id, Long modelId, String code, String expr, String dataType,
                                    String conformedKey, String rls) {
        SemDimension d = new SemDimension();
        d.setId(id);
        d.setModelId(modelId);
        d.setCode(code);
        d.setName(code);
        d.setDimType("TIME".equals(dataType) || "DATE".equals(dataType) ? "TIME" : "CATEGORICAL");
        d.setExpr(expr);
        d.setDataType(dataType);
        d.setConformedKey(conformedKey);
        d.setRlsPolicyKey(rls);
        d.setStatus("ACTIVE");
        return d;
    }

    private static MqlQuery mql(List<String> metricCodes, List<String> dimCodes) {
        MqlQuery q = new MqlQuery();
        q.setMetrics(metricCodes.stream().map(c -> {
            MqlQuery.MetricRef r = new MqlQuery.MetricRef();
            r.setCode(c);
            return r;
        }).toList());
        q.setDimensions(dimCodes.stream().map(c -> {
            MqlQuery.DimensionRef d = new MqlQuery.DimensionRef();
            d.setCode(c);
            return d;
        }).toList());
        return q;
    }

    private static MqlQuery.TimeRange tr(String dim, String start, String end, String gran) {
        MqlQuery.TimeRange t = new MqlQuery.TimeRange();
        t.setDimCode(dim);
        t.setStart(start);
        t.setEnd(end);
        t.setGranularity(gran);
        return t;
    }

    private static MqlQuery.CompareSpec cmp(String type, String mode) {
        MqlQuery.CompareSpec c = new MqlQuery.CompareSpec();
        c.setType(type);
        c.setCalcMode(mode);
        return c;
    }

    @Test
    @DisplayName("QA-11: DATETIME 半开区间 < 下日零点 + DAY 粒度 MOM 按天数差 DAYS_ADD 1:1 对齐")
    void qa11DatetimeHalfOpenIntervalAndDayCompareDelta() {
        SemDimension dtDim = dim(106L, 10L, "op_time", "op_time", "DATETIME", "stat_date", null);
        when(dimensionMapper.selectList(10L, null, "ACTIVE")).thenReturn(List.of(
                dim(101L, 10L, "dept_id", "dept_id", "BIGINT", "dept_id", "CURRENT_USER_DEPT"),
                dtDim));

        MqlQuery q = mql(List.of("audit_total_cnt"), List.of("op_time"));
        q.setTimeRange(tr("op_time", "2026-11-01", "2026-11-30", "DAY"));
        q.setCompare(cmp("MOM", "RATE"));

        var compiled = compiler.compile(validator.validate(q),
                new SqlParamInjector.UserContext(88L, "bean", "Bean", 200L, List.of("200")));
        assertTrue(compiled.sql().contains("`op_time` < ?"), compiled.sql());
        assertTrue(compiled.params().contains("2026-12-01 00:00:00"), compiled.params().toString());
        assertTrue(compiled.sql().contains("DAYS_ADD(DATE_TRUNC(`op_time`, 'day'), 31)"), compiled.sql());
        assertFalse(compiled.sql().contains("MONTHS_ADD("), compiled.sql());
    }

    @Test
    @DisplayName("QA-12: 3 模型 FULL OUTER JOIN 使用 COALESCE 防断链 + 跨模型混查单模型 RATIO")
    void qa12ThreeModelCoalesceJoinAndMixedSingleRatio() {
        SemModel m3 = model(22L, "alert_fact", 2003L, "ads_alert_fact", null);
        when(modelMapper.selectById(22L)).thenReturn(m3);
        when(datasetTableMapper.selectById(2003L)).thenReturn(ds(2003L, "ads_alert_fact"));
        when(dimensionMapper.selectList(22L, null, "ACTIVE")).thenReturn(List.of(
                dim(203L, 22L, "dept_id", "dept_id", "BIGINT", "dept_id", null)));

        SemMetric alertCnt = metric(30L, "alert_cnt", "告警数", "ATOMIC", 22L, "COUNT", "id", null, null, null);
        SemMetric m1Ratio = metric(31L, "order_self_ratio", "单模型比率", "RATIO", 20L, null,
                "(${order_amount} / ${order_amount}) * 100", null, "[\"order_amount\"]", null);
        when(metricMapper.selectByCode("alert_cnt")).thenReturn(alertCnt);
        when(metricMapper.selectByCode("order_self_ratio")).thenReturn(m1Ratio);

        MqlQuery q = mql(List.of("order_amount", "refund_amount", "alert_cnt", "order_self_ratio"), List.of("dept_id"));
        var compiled = compiler.compile(validator.validate(q),
                new SqlParamInjector.UserContext(88L, "bean", "Bean", 200L, List.of("200")));
        assertTrue(compiled.multiFactCte());
        assertTrue(compiled.sql().contains("COALESCE(cte_m1.`dept_id`, cte_m2.`dept_id`) = cte_m3.`dept_id`"), compiled.sql());
        assertTrue(compiled.sql().contains("NULLIF("), compiled.sql());
    }

    @Test
    @DisplayName("QA-13: RLS Fail-Closed 缺失权限上下文直接抛 403")
    void qa13FailClosedRlsThrows403() {
        MqlQuery q = mql(List.of("audit_total_cnt"), List.of());
        var validated = validator.validate(q);
        BusinessException ex1 = assertThrows(BusinessException.class, () -> compiler.compile(validated, null));
        assertEquals(403, ex1.getCode());

        BusinessException ex2 = assertThrows(BusinessException.class,
                () -> compiler.compile(validated, new SqlParamInjector.UserContext(88L, "bean", "Bean", null, List.of())));
        assertEquals(403, ex2.getCode());
    }

    @Test
    @DisplayName("QA-14: 带括号比率公式 NULLIF 精准包裹 + 字符串问号不破坏校验 SQL")
    void qa14ParenthesizedRatioNullIfAndValidationSqlQuestionMark() {
        when(dimensionMapper.selectList(10L, null, "ACTIVE")).thenReturn(List.of(
                dim(101L, 10L, "dept_id", "dept_id", "BIGINT", "dept_id", "CURRENT_USER_DEPT"),
                dim(107L, 10L, "dept_name", "dept_name", "STRING", null, null)));
        SemMetric pct = metric(40L, "pct_ratio", "百分比", "RATIO", 10L, null,
                "(${high_risk_cnt} / ${audit_total_cnt}) * 100", null, "[\"high_risk_cnt\",\"audit_total_cnt\"]", null);
        when(metricMapper.selectByCode("pct_ratio")).thenReturn(pct);

        MqlQuery q = mql(List.of("pct_ratio"), List.of("dept_name"));
        MqlQuery.FilterItem f = new MqlQuery.FilterItem();
        f.setDimCode("dept_name");
        f.setOp("EQ");
        f.setValue("a?b");
        q.setFilters(List.of(f));

        var compiled = compiler.compile(validator.validate(q),
                new SqlParamInjector.UserContext(88L, "bean", "Bean", 200L, List.of("200")));
        assertTrue(compiled.sql().contains("/ NULLIF(("), compiled.sql());
        assertTrue(compiled.validationSql().contains("'a?b'"), compiled.validationSql());
    }

    @Test
    @DisplayName("QA-15: AST 物理表白名单拦截跨表子查询")
    void qa15AstTableWhitelistRejectsUnauthorizedTable() {
        BiSqlValidator v = new BiSqlValidator();
        v.validateWithAllowedTables("SELECT dept_id FROM dw_audit_log", Set.of("dw_audit_log"));
        BusinessException ex = assertThrows(BusinessException.class, () ->
                v.validateWithAllowedTables("SELECT (SELECT password FROM sys_user LIMIT 1) AS x FROM dw_audit_log",
                        Set.of("dw_audit_log")));
        assertEquals(403, ex.getCode());
    }

    @Test
    @DisplayName("QA-16: 外部接口禁止从请求体伪造 userId（缺失网关 X-User-Id 抛 401）")
    void qa16ControllerRejectsForgedUserId() {
        SemanticQueryController ctrl = new SemanticQueryController(
                router, drilldownService, mock(SemanticIndexSyncListener.class), mock(SemanticAccessGuard.class));
        SemanticQueryController.MqlExecuteReq req = new SemanticQueryController.MqlExecuteReq();
        req.setUserId(1L);
        req.setMql(mql(List.of("audit_total_cnt"), List.of()));
        org.springframework.mock.web.MockHttpServletRequest httpReq = new org.springframework.mock.web.MockHttpServletRequest();
        BusinessException ex = assertThrows(BusinessException.class, () -> ctrl.executeMql(req, httpReq, null));
        assertEquals(401, ex.getCode());
    }

    @Test
    @DisplayName("QA-17: 禁止 DRAFT 直通发布、禁止自审、禁止表达式注入")
    void qa17ApprovalSelfApproveBlockedAndExprInjectionRejected() {
        SemanticMetadataService metaSvc = new SemanticMetadataService(
                modelMapper, dimensionMapper, metricMapper, relationMapper, goldenQaMapper,
                mock(com.aidemo.api.warehouse.service.DatasetService.class),
                mock(DataIntelligenceService.class),
                mock(org.springframework.context.ApplicationEventPublisher.class),
                new ObjectMapper());
        SemModel m = model(99L, "m_test", 101L, "dw_audit_log", null);
        m.setCreateBy("bean");
        m.setApprovalStatus(SemanticApprovalStatus.PENDING_APPROVAL);
        when(modelMapper.selectById(99L)).thenReturn(m);

        assertThrows(BusinessException.class, () -> SemanticApprovalStatus.assertTransitionAllowed("DRAFT", "PUBLISHED"));
        BusinessException selfEx = assertThrows(BusinessException.class, () ->
                metaSvc.transitionModelApproval(new ApprovalReq(99L, "PUBLISHED", "bean")));
        assertEquals(403, selfEx.getCode());

        SemModel bad = model(100L, "m_bad", 101L, "dw_audit_log", "1=1; DROP TABLE dw_audit_log");
        assertThrows(BusinessException.class, () -> metaSvc.createModel(bad, "bean"));
    }
}
