package com.aidemo.api.warehouse.service.impl;

import com.aidemo.api.warehouse.config.DorisReadOnlyJdbcClient;
import com.aidemo.api.warehouse.service.AuditLogDatasetService;
import com.aidemo.api.warehouse.service.DataIntelligenceService;
import com.aidemo.api.warehouse.vo.AuditLogPageQuery;
import com.aidemo.api.warehouse.vo.AuditLogRecordVO;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.result.PageResult;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 等保安全审计数据集查询服务实现（只读查询 Doris datahub.dwd_admin_audit_log）
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AuditLogDatasetServiceImpl implements AuditLogDatasetService {

    public static final long AUDIT_DATASET_ID = 2026120300000001001L;
    private static final String TABLE_DWD_AUDIT = "datahub.dwd_admin_audit_log";
    private static final int MAX_PAGE_SIZE = 100;
    private static final int MAX_PAGE_NUM = 2000;
    private static final Set<String> VALID_RISK_LEVELS = Set.of("LOW", "MEDIUM", "HIGH");

    private final DorisReadOnlyJdbcClient dorisJdbcClient;
    private final DataIntelligenceService dataIntelligenceService;

    @Override
    public PageResult<AuditLogRecordVO> page(AuditLogPageQuery query) {
        AuditLogPageQuery safeQuery = query == null ? new AuditLogPageQuery() : query;
        int pageNum = clamp(safeQuery.getPageNum(), 1, 1, MAX_PAGE_NUM);
        int pageSize = clamp(safeQuery.getPageSize(), 20, 1, MAX_PAGE_SIZE);
        int offset = (pageNum - 1) * pageSize;

        StringBuilder where = new StringBuilder(" WHERE 1=1");
        List<Object> params = new ArrayList<>();
        appendFilters(safeQuery, where, params);

        JdbcTemplate jdbc = dorisJdbcClient.getJdbcTemplate();
        String countSql = "SELECT COUNT(*) FROM " + TABLE_DWD_AUDIT + where;
        Long total = jdbc.queryForObject(countSql, Long.class, params.toArray());
        long safeTotal = total == null ? 0L : total;
        if (safeTotal == 0L) {
            return PageResult.of(List.of(), 0L, pageNum, pageSize);
        }

        List<Object> dataParams = new ArrayList<>(params);
        dataParams.add(pageSize);
        dataParams.add(offset);
        String dataSql = "SELECT id, event_time, message_id, trace_id, request_id, "
                + "operator_id, operator_name, dept_id, dept_name, role_names, "
                + "module, operation, description, http_method, request_uri, "
                + "risk_level, resource_type, resource_id, status, execution_time, ip, create_time "
                + "FROM " + TABLE_DWD_AUDIT + where
                + " ORDER BY event_time DESC, id DESC LIMIT ? OFFSET ?";
        List<AuditLogRecordVO> records = jdbc.query(dataSql, (rs, rowNum) -> mapListRow(rs), dataParams.toArray());
        return PageResult.of(records, safeTotal, pageNum, pageSize);
    }

    @Override
    public AuditLogRecordVO getDetailById(Long id) {
        if (id == null || id <= 0) {
            throw new BusinessException(400, "日志ID不能为空");
        }
        String sql = "SELECT id, event_time, message_id, trace_id, request_id, "
                + "operator_id, operator_name, dept_id, dept_name, role_names, "
                + "module, operation, description, http_method, request_uri, "
                + "risk_level, resource_type, resource_id, before_value, after_value, request_params, "
                + "status, error_msg, execution_time, ip, create_time "
                + "FROM " + TABLE_DWD_AUDIT + " WHERE id = ? LIMIT 1";
        List<AuditLogRecordVO> rows = dorisJdbcClient.getJdbcTemplate()
                .query(sql, (rs, rowNum) -> mapDetailRow(rs), id);
        if (rows.isEmpty()) {
            throw new BusinessException(404, "未找到对应的安全审计日志记录");
        }
        return rows.get(0);
    }

    @Override
    public Map<String, Object> getDatasetMeta() {
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("datasetId", AUDIT_DATASET_ID);
        meta.put("tableName", TABLE_DWD_AUDIT);
        meta.put("retentionDays", 185);
        meta.put("riskLevels", List.of(
                Map.of("value", "HIGH", "label", "高危"),
                Map.of("value", "MEDIUM", "label", "中风险"),
                Map.of("value", "LOW", "label", "低风险")
        ));
        meta.put("resourceTypes", List.of(
                "SYS_USER", "SYS_ROLE", "SYS_ROLE_GROUP", "SYS_PERMISSION",
                "SYS_MENU", "SYS_DEPT", "SYS_CONFIG", "SYS_AUTH"
        ));
        meta.put("sensitiveFields", List.of("before_value", "after_value", "request_params", "ip"));
        meta.put("fieldMetas", dataIntelligenceService.getFieldMetas(AUDIT_DATASET_ID));
        return meta;
    }

    private static void appendFilters(AuditLogPageQuery q, StringBuilder where, List<Object> params) {
        if (hasText(q.getStartTime())) {
            where.append(" AND event_time >= ?");
            params.add(q.getStartTime().trim());
        }
        if (hasText(q.getEndTime())) {
            where.append(" AND event_time <= ?");
            params.add(q.getEndTime().trim());
        }
        if (hasText(q.getOperatorName())) {
            where.append(" AND operator_name LIKE ?");
            params.add("%" + q.getOperatorName().trim() + "%");
        }
        if (hasText(q.getRiskLevel())) {
            String rl = q.getRiskLevel().trim().toUpperCase(Locale.ROOT);
            if (!VALID_RISK_LEVELS.contains(rl)) {
                throw new BusinessException(400, "非法的风险等级过滤值");
            }
            where.append(" AND risk_level = ?");
            params.add(rl);
        }
        if (hasText(q.getResourceType())) {
            where.append(" AND resource_type = ?");
            params.add(q.getResourceType().trim());
        }
        if (q.getStatus() != null) {
            where.append(" AND status = ?");
            params.add(q.getStatus());
        }
        if (hasText(q.getTraceId())) {
            where.append(" AND trace_id = ?");
            params.add(q.getTraceId().trim());
        }
        if (hasText(q.getKeyword())) {
            String kw = "%" + q.getKeyword().trim() + "%";
            where.append(" AND (module LIKE ? OR operation LIKE ? OR description LIKE ? OR resource_id LIKE ?)");
            params.add(kw);
            params.add(kw);
            params.add(kw);
            params.add(kw);
        }
    }

    private static AuditLogRecordVO mapListRow(ResultSet rs) throws SQLException {
        AuditLogRecordVO vo = new AuditLogRecordVO();
        vo.setId(rs.getLong("id"));
        vo.setEventTime(toLocalDateTime(rs.getTimestamp("event_time")));
        vo.setMessageId(rs.getString("message_id"));
        vo.setTraceId(rs.getString("trace_id"));
        vo.setRequestId(rs.getString("request_id"));
        vo.setOperatorId(getNullableLong(rs, "operator_id"));
        vo.setOperatorName(rs.getString("operator_name"));
        vo.setDeptId(getNullableLong(rs, "dept_id"));
        vo.setDeptName(rs.getString("dept_name"));
        vo.setRoleNames(rs.getString("role_names"));
        vo.setModule(rs.getString("module"));
        vo.setOperation(rs.getString("operation"));
        vo.setDescription(rs.getString("description"));
        vo.setHttpMethod(rs.getString("http_method"));
        vo.setRequestUri(rs.getString("request_uri"));
        vo.setRiskLevel(rs.getString("risk_level"));
        vo.setResourceType(rs.getString("resource_type"));
        vo.setResourceId(rs.getString("resource_id"));
        vo.setStatus(getNullableInt(rs, "status"));
        vo.setExecutionTime(getNullableLong(rs, "execution_time"));
        vo.setIp(rs.getString("ip"));
        vo.setCreateTime(toLocalDateTime(rs.getTimestamp("create_time")));
        return vo;
    }

    private static AuditLogRecordVO mapDetailRow(ResultSet rs) throws SQLException {
        AuditLogRecordVO vo = mapListRow(rs);
        vo.setBeforeValue(rs.getString("before_value"));
        vo.setAfterValue(rs.getString("after_value"));
        vo.setRequestParams(rs.getString("request_params"));
        vo.setErrorMsg(rs.getString("error_msg"));
        return vo;
    }

    private static LocalDateTime toLocalDateTime(Timestamp ts) {
        return ts == null ? null : ts.toLocalDateTime();
    }

    private static Long getNullableLong(ResultSet rs, String col) throws SQLException {
        long val = rs.getLong(col);
        return rs.wasNull() ? null : val;
    }

    private static Integer getNullableInt(ResultSet rs, String col) throws SQLException {
        int val = rs.getInt(col);
        return rs.wasNull() ? null : val;
    }

    private static boolean hasText(String s) {
        return s != null && !s.isBlank();
    }

    private static int clamp(Integer val, int def, int min, int max) {
        if (val == null) {
            return def;
        }
        return Math.min(Math.max(val, min), max);
    }
}
