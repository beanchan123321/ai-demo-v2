//@AI-GEN:2026-10-23 [MOD] by [GLM] CHB
//@AI-GEN:2026-11-07 [MOD] by [GLM] CHB - 新增 selectDetailById；COUNT 有界；keyword 检索不再命中 TEXT
package com.aidemo.api.log.mapper;

import com.aidemo.api.log.entity.AccessAuditLog;
import com.aidemo.api.log.vo.AccessAuditLogPageQuery;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface AccessAuditLogMapper {

    int insert(AccessAuditLog log);

    int insertBatch(@Param("items") List<AccessAuditLog> items);

    List<AccessAuditLog> selectPage(@Param("query") AccessAuditLogPageQuery query,
                                     @Param("offset") int offset,
                                     @Param("limit") int limit);

    /** //@AI-GEN:2026-11-07 [NEW] by [GLM] CHB 详情（含 TEXT 大字段，前端暂无详情弹窗，预留） */
    AccessAuditLog selectDetailById(@Param("id") Long id);

    /** 返回符合条件的准确总数 */
    Long countByCondition(@Param("query") AccessAuditLogPageQuery query);

    int deleteExpiredBefore(@Param("cutoff") LocalDateTime cutoff, @Param("batchSize") int batchSize);
}
