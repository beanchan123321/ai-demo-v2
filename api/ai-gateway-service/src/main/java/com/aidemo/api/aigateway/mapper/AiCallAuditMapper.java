package com.aidemo.api.aigateway.mapper;

import com.aidemo.api.aigateway.entity.AiCallAudit;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Mapper
public interface AiCallAuditMapper {

    int insert(AiCallAudit entry);

    Map<String, Object> selectOverview(@Param("tenantId") Long tenantId, @Param("since") LocalDateTime since);

    List<Long> selectLatencies(@Param("tenantId") Long tenantId, @Param("since") LocalDateTime since);

    List<Map<String, Object>> selectDailyTrend(@Param("tenantId") Long tenantId, @Param("since") LocalDateTime since);

    List<Map<String, Object>> selectModelBreakdown(@Param("tenantId") Long tenantId, @Param("since") LocalDateTime since);

    long countLogs(@Param("tenantId") Long tenantId,
                   @Param("since") LocalDateTime since,
                   @Param("status") String status,
                   @Param("modelAlias") String modelAlias);

    List<AiCallAudit> selectLogsPage(@Param("tenantId") Long tenantId,
                                     @Param("since") LocalDateTime since,
                                     @Param("status") String status,
                                     @Param("modelAlias") String modelAlias,
                                     @Param("limit") int limit,
                                     @Param("offset") int offset);
}
