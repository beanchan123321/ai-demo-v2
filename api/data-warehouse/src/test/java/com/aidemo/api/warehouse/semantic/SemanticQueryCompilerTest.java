package com.aidemo.api.warehouse.semantic;

import com.aidemo.api.warehouse.entity.DwDatasetTable;
import com.aidemo.api.warehouse.mapper.DwDatasetTableMapper;
import com.aidemo.api.warehouse.semantic.compiler.MqlQuery;
import com.aidemo.api.warehouse.semantic.compiler.MqlValidationException;
import com.aidemo.api.warehouse.semantic.compiler.MqlValidator;
import com.aidemo.api.warehouse.semantic.compiler.SemanticQueryCompiler;
import com.aidemo.api.warehouse.semantic.metadata.entity.SemDimension;
import com.aidemo.api.warehouse.semantic.metadata.entity.SemMetric;
import com.aidemo.api.warehouse.semantic.metadata.entity.SemModel;
import com.aidemo.api.warehouse.semantic.metadata.entity.SemRelation;
import com.aidemo.api.warehouse.semantic.metadata.mapper.SemDimensionMapper;
import com.aidemo.api.warehouse.semantic.metadata.mapper.SemMetricMapper;
import com.aidemo.api.warehouse.semantic.metadata.mapper.SemModelMapper;
import com.aidemo.api.warehouse.semantic.metadata.mapper.SemRelationMapper;
import com.aidemo.api.warehouse.semantic.metadata.service.SemanticApprovalStatus;
import com.aidemo.api.warehouse.service.SqlParamInjector;
import com.aidemo.api.warehouse.util.BiSqlValidator;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SemanticQueryCompilerTest {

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

    private MqlValidator validator;
    private SemanticQueryCompiler compiler;

    @BeforeEach
    void setUp() {
        validator = new MqlValidator(
                modelMapper, metricMapper, dimensionMapper, relationMapper, datasetTableMapper, new ObjectMapper());
        compiler = new SemanticQueryCompiler(new BiSqlValidator());
    }

    @Test
    void singleModelMultiDerivedAndRatioWithMomShouldCompileSafely() {
        SemModel auditModel = publishedModel(10L, "audit_model", 1001L, "ads_ont_audit_log", "is_deleted = 0");
        DwDatasetTable ds = dataset(1001L, "ads_ont_audit_log");
        when(modelMapper.selectById(10L)).thenReturn(auditModel);
        when(datasetTableMapper.selectById(1001L)).thenReturn(ds);

        SemMetric totalCnt = atomicMetric(1L, "audit_total_cnt", "总审计次数", 10L, "COUNT", "id", null);
        SemMetric highRiskCnt = derivedMetric(2L, "high_risk_cnt", "高风险次数", 10L, "COUNT", "id", "risk_level = 3");
        SemMetric failCnt = derivedMetric(3L, "fail_audit_cnt", "失败次数", 10L, "COUNT", "id", "success = 0");
        SemMetric highRiskRate = ratioMetric(4L, "high_risk_rate", "高风险占比", 10L,
                "${high_risk_cnt} / ${audit_total_cnt}", "[\"high_risk_cnt\",\"audit_total_cnt\"]", 4);

        when(metricMapper.selectByCode("high_risk_cnt")).thenReturn(highRiskCnt);
        when(metricMapper.selectByCode("fail_audit_cnt")).thenReturn(failCnt);
        when(metricMapper.selectByCode("high_risk_rate")).thenReturn(highRiskRate);
        when(metricMapper.selectByCode("audit_total_cnt")).thenReturn(totalCnt);

        SemDimension deptDim = dim(101L, 10L, "dept_id", "部门", "ENTITY_ID", "dept_id", "BIGINT", "dept_id", "CURRENT_USER_DEPT");
        SemDimension dateDim = dim(102L, 10L, "stat_date", "统计日期", "TIME", "stat_date", "DATE", "stat_date", null);
        when(dimensionMapper.selectList(10L, null, "ACTIVE")).thenReturn(List.of(deptDim, dateDim));
        when(relationMapper.selectList(null, "ACTIVE")).thenReturn(List.of());

        MqlQuery mql = new MqlQuery();
        mql.setMetrics(List.of(metricRef("high_risk_cnt"), metricRef("fail_audit_cnt"), metricRef("high_risk_rate")));
        mql.setDimensions(List.of(dimRef("dept_id"), dimRef("stat_date")));
        MqlQuery.TimeRange tr = new MqlQuery.TimeRange();
        tr.setDimCode("stat_date");
        tr.setStart("2026-11-01");
        tr.setEnd("2026-11-30");
        tr.setGranularity("MONTH");
        mql.setTimeRange(tr);
        MqlQuery.CompareSpec cmp = new MqlQuery.CompareSpec();
        cmp.setType("MOM");
        cmp.setCalcMode("RATE");
        mql.setCompare(cmp);

        SqlParamInjector.UserContext userCtx = new SqlParamInjector.UserContext(88L, "bean", "Bean", 200L, List.of("200", "201"));
        MqlValidator.ValidatedMqlContext validated = validator.validate(mql);
        SemanticQueryCompiler.CompiledSqlResult res = compiler.compile(validated, userCtx);

        System.out.println("=== [TEST-SQL-1] Single Model Multi-Derived + RATIO + MOM ===");
        System.out.println(res.sql());
        System.out.println("Params: " + res.params());

        assertFalse(res.multiFactCte());
        assertTrue(res.sql().contains("CASE WHEN (risk_level = 3) THEN 1 END"));
        assertTrue(res.sql().contains("CASE WHEN (success = 0) THEN 1 END"));
        assertTrue(res.sql().contains("NULLIF("));
        assertTrue(res.sql().contains("DATE_TRUNC(`stat_date`, 'month')"));
        assertTrue(res.sql().contains("MONTHS_ADD(DATE_TRUNC(`stat_date`, 'month'), 1)"));
        assertTrue(res.sql().contains("FULL OUTER JOIN cte_prev"));
        assertTrue(res.sql().contains("`dept_id` = ?"));
        assertTrue(res.params().contains(200L));
        assertTrue(res.params().contains("2026-10-01"));
        assertTrue(res.params().contains("2026-10-31"));
    }

    @Test
    void compareWithoutTimeDimensionAndMonthEndFebShouldWork() {
        SemModel auditModel = publishedModel(10L, "audit_model", 1001L, "ads_ont_audit_log", null);
        when(modelMapper.selectById(10L)).thenReturn(auditModel);
        when(datasetTableMapper.selectById(1001L)).thenReturn(dataset(1001L, "ads_ont_audit_log"));

        SemMetric totalCnt = atomicMetric(1L, "audit_total_cnt", "总审计次数", 10L, "COUNT", "id", null);
        when(metricMapper.selectByCode("audit_total_cnt")).thenReturn(totalCnt);
        SemDimension dateDim = dim(102L, 10L, "stat_date", "统计日期", "TIME", "stat_date", "DATE", "stat_date", null);
        when(dimensionMapper.selectList(10L, null, "ACTIVE")).thenReturn(List.of(dateDim));
        when(relationMapper.selectList(null, "ACTIVE")).thenReturn(List.of());

        // No dimensions at all -> ON 1 = 1; 2026-03-31 MOM -> 2026-02-28
        MqlQuery mql = new MqlQuery();
        mql.setMetrics(List.of(metricRef("audit_total_cnt")));
        MqlQuery.TimeRange tr = new MqlQuery.TimeRange();
        tr.setDimCode("stat_date");
        tr.setStart("2026-03-01");
        tr.setEnd("2026-03-31");
        mql.setTimeRange(tr);
        MqlQuery.CompareSpec cmp = new MqlQuery.CompareSpec();
        cmp.setType("MOM");
        cmp.setCalcMode("DIFF");
        mql.setCompare(cmp);

        SemanticQueryCompiler.CompiledSqlResult res = compiler.compile(validator.validate(mql), null);
        assertTrue(res.sql().contains("ON 1 = 1"));
        assertTrue(res.params().contains("2026-02-01"));
        assertTrue(res.params().contains("2026-02-28"));

        // YOY + WOW bucket shift assertions
        cmp.setType("YOY");
        mql.setDimensions(List.of(dimRef("stat_date")));
        tr.setGranularity("YEAR");
        SemanticQueryCompiler.CompiledSqlResult yoyRes = compiler.compile(validator.validate(mql), null);
        assertTrue(yoyRes.sql().contains("YEARS_ADD(DATE_TRUNC(`stat_date`, 'year'), 1)"));

        cmp.setType("WOW");
        tr.setGranularity("WEEK");
        SemanticQueryCompiler.CompiledSqlResult wowRes = compiler.compile(validator.validate(mql), null);
        assertTrue(wowRes.sql().contains("DAYS_ADD(DATE_TRUNC(`stat_date`, 'week'), 7)"));
    }

    @Test
    void multiFactOneToManyShouldCompileIndependentCtesWithoutFanOut() {
        SemModel orderModel = publishedModel(20L, "order_fact", 2001L, "ads_order_fact", "status != 'CANCELLED'");
        SemModel refundModel = publishedModel(21L, "refund_fact", 2002L, "ads_refund_fact", null);
        when(modelMapper.selectById(20L)).thenReturn(orderModel);
        when(modelMapper.selectById(21L)).thenReturn(refundModel);
        when(datasetTableMapper.selectById(2001L)).thenReturn(dataset(2001L, "ads_order_fact"));
        when(datasetTableMapper.selectById(2002L)).thenReturn(dataset(2002L, "ads_refund_fact"));

        SemMetric orderAmt = atomicMetric(11L, "order_amount", "订单金额", 20L, "SUM", "amount", null);
        SemMetric refundAmt = atomicMetric(12L, "refund_amount", "退款金额", 21L, "SUM", "refund_amount", null);
        SemMetric refundRate = ratioMetric(13L, "refund_rate", "退款率", null,
                "${refund_amount} / ${order_amount}", "[\"refund_amount\",\"order_amount\"]", 4);
        when(metricMapper.selectByCode("order_amount")).thenReturn(orderAmt);
        when(metricMapper.selectByCode("refund_amount")).thenReturn(refundAmt);
        when(metricMapper.selectByCode("refund_rate")).thenReturn(refundRate);

        SemDimension deptOrder = dim(201L, 20L, "dept_id", "部门", "ENTITY_ID", "dept_id", "BIGINT", "dept_id", "CURRENT_DEPT_AND_CHILDREN");
        SemDimension deptRefund = dim(202L, 21L, "dept_id", "部门", "ENTITY_ID", "org_dept_id", "BIGINT", "dept_id", "CURRENT_DEPT_AND_CHILDREN");
        when(dimensionMapper.selectList(20L, null, "ACTIVE")).thenReturn(List.of(deptOrder));
        when(dimensionMapper.selectList(21L, null, "ACTIVE")).thenReturn(List.of(deptRefund));

        SemRelation rel = new SemRelation();
        rel.setId(301L);
        rel.setCode("rel_order_refund");
        rel.setLeftModelId(20L);
        rel.setRightModelId(21L);
        rel.setCardinality("1:N");
        rel.setJoinKeysJson("[{\"leftCol\":\"order_id\",\"rightCol\":\"order_id\"}]");
        rel.setStatus("ACTIVE");
        when(relationMapper.selectList(null, "ACTIVE")).thenReturn(List.of(rel));

        MqlQuery mql = new MqlQuery();
        mql.setMetrics(List.of(metricRef("order_amount"), metricRef("refund_amount"), metricRef("refund_rate")));
        mql.setDimensions(List.of(dimRef("dept_id")));

        SqlParamInjector.UserContext userCtx = new SqlParamInjector.UserContext(88L, "bean", "Bean", 10L, List.of("10", "11"));
        MqlValidator.ValidatedMqlContext validated = validator.validate(mql);
        SemanticQueryCompiler.CompiledSqlResult res = compiler.compile(validated, userCtx);

        System.out.println("=== [TEST-SQL-2] Cross-Model Multi-Fact Anti-Fan-Out CTE ===");
        System.out.println(res.sql());
        System.out.println("Params: " + res.params());

        assertTrue(res.multiFactCte());
        assertTrue(res.sql().startsWith("WITH cte_m1 AS ("));
        assertTrue(res.sql().contains("cte_m2 AS ("));
        assertTrue(res.sql().contains("FULL OUTER JOIN cte_m2"));
        assertTrue(res.sql().contains("COALESCE(cte_m1.`dept_id`, cte_m2.`dept_id`) AS `dept_id`"));
        assertTrue(res.sql().contains("NULLIF(COALESCE(cte_m1.`order_amount`, 0), 0)"));
        // Verify innermost RLS pushdown in both CTEs
        assertTrue(res.sql().contains("`dept_id` IN (?, ?)"));
        assertTrue(res.sql().contains("`org_dept_id` IN (?, ?)"));
        assertEquals(4, res.params().size());
    }

    @Test
    void validatorShouldRejectUnpublishedMetricDisallowedDimAndInjectionValue() {
        SemModel model = publishedModel(10L, "audit_model", 1001L, "ads_ont_audit_log", null);
        when(modelMapper.selectById(10L)).thenReturn(model);
        when(datasetTableMapper.selectById(1001L)).thenReturn(dataset(1001L, "ads_ont_audit_log"));

        SemMetric draftMetric = atomicMetric(1L, "draft_cnt", "草稿指标", 10L, "COUNT", "id", null);
        draftMetric.setApprovalStatus(SemanticApprovalStatus.DRAFT);
        when(metricMapper.selectByCode("draft_cnt")).thenReturn(draftMetric);

        MqlQuery draftQuery = new MqlQuery();
        draftQuery.setMetrics(List.of(metricRef("draft_cnt")));
        assertThrows(MqlValidationException.class, () -> validator.validate(draftQuery));

        SemMetric pubMetric = atomicMetric(2L, "pub_cnt", "发布指标", 10L, "COUNT", "id", "[\"dept_id\"]");
        pubMetric.setAllowedDimCodesJson("[\"dept_id\"]");
        when(metricMapper.selectByCode("pub_cnt")).thenReturn(pubMetric);
        SemDimension deptDim = dim(101L, 10L, "dept_id", "部门", "ENTITY_ID", "dept_id", "BIGINT", "dept_id", null);
        when(dimensionMapper.selectList(10L, null, "ACTIVE")).thenReturn(List.of(deptDim));
        when(relationMapper.selectList(null, "ACTIVE")).thenReturn(List.of());

        // Disallowed dimension -> structured clarification exception
        MqlQuery disallowedDimQuery = new MqlQuery();
        disallowedDimQuery.setMetrics(List.of(metricRef("pub_cnt")));
        disallowedDimQuery.setDimensions(List.of(dimRef("secret_col")));
        MqlValidationException ex = assertThrows(MqlValidationException.class, () -> validator.validate(disallowedDimQuery));
        assertTrue(ex.isClarificationRequired());

        // Non-numeric filter on BIGINT column -> rejected
        MqlQuery badTypeFilter = new MqlQuery();
        badTypeFilter.setMetrics(List.of(metricRef("pub_cnt")));
        MqlQuery.FilterItem f = new MqlQuery.FilterItem();
        f.setDimCode("dept_id");
        f.setOp("EQ");
        f.setValue("1; DROP TABLE users");
        badTypeFilter.setFilters(List.of(f));
        assertThrows(MqlValidationException.class, () -> validator.validate(badTypeFilter));
    }

    private static SemModel publishedModel(Long id, String code, Long datasetId, String table, String defaultFilter) {
        SemModel m = new SemModel();
        m.setId(id);
        m.setCode(code);
        m.setName(code);
        m.setDatasetId(datasetId);
        m.setPrimaryKeyCol("id");
        m.setDefaultFilterSql(defaultFilter);
        m.setApprovalStatus(SemanticApprovalStatus.PUBLISHED);
        return m;
    }

    private static DwDatasetTable dataset(Long id, String dorisTable) {
        DwDatasetTable t = new DwDatasetTable();
        t.setId(id);
        t.setName(dorisTable);
        t.setDorisTable(dorisTable);
        t.setDeleted(0);
        return t;
    }

    private static SemMetric atomicMetric(Long id, String code, String name, Long modelId, String aggType, String aggExpr, String allowedDims) {
        SemMetric m = new SemMetric();
        m.setId(id);
        m.setCode(code);
        m.setName(name);
        m.setMetricType("ATOMIC");
        m.setModelId(modelId);
        m.setAggType(aggType);
        m.setAggExpr(aggExpr);
        m.setAllowedDimCodesJson(allowedDims);
        m.setApprovalStatus(SemanticApprovalStatus.PUBLISHED);
        return m;
    }

    private static SemMetric derivedMetric(Long id, String code, String name, Long modelId, String aggType, String aggExpr, String filterExpr) {
        SemMetric m = atomicMetric(id, code, name, modelId, aggType, aggExpr, null);
        m.setMetricType("DERIVED");
        m.setFilterExpr(filterExpr);
        return m;
    }

    private static SemMetric ratioMetric(Long id, String code, String name, Long modelId, String formula, String refs, int scale) {
        SemMetric m = new SemMetric();
        m.setId(id);
        m.setCode(code);
        m.setName(name);
        m.setMetricType("RATIO");
        m.setModelId(modelId);
        m.setAggExpr(formula);
        m.setRefMetricCodesJson(refs);
        m.setPrecisionScale(scale);
        m.setApprovalStatus(SemanticApprovalStatus.PUBLISHED);
        return m;
    }

    private static SemDimension dim(Long id, Long modelId, String code, String name, String dimType, String expr,
                                    String dataType, String conformedKey, String rlsPolicy) {
        SemDimension d = new SemDimension();
        d.setId(id);
        d.setModelId(modelId);
        d.setCode(code);
        d.setName(name);
        d.setDimType(dimType);
        d.setExpr(expr);
        d.setDataType(dataType);
        d.setConformedKey(conformedKey);
        d.setRlsPolicyKey(rlsPolicy);
        d.setStatus("ACTIVE");
        return d;
    }

    private static MqlQuery.MetricRef metricRef(String code) {
        MqlQuery.MetricRef ref = new MqlQuery.MetricRef();
        ref.setCode(code);
        return ref;
    }

    private static MqlQuery.DimensionRef dimRef(String code) {
        MqlQuery.DimensionRef ref = new MqlQuery.DimensionRef();
        ref.setCode(code);
        return ref;
    }
}
