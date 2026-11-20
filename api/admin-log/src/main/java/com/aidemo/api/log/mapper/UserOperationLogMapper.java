//@AI-GEN:2026-10-23 [MOD] by [GLM] CHB
//@AI-GEN:2026-11-07 [MOD] by [GLM] CHB - 新增 selectDetailById；导出改 keyset 分批流式（不含 TEXT）；COUNT 有界
package com.aidemo.api.log.mapper;

import com.aidemo.api.log.entity.UserOperationLog;
import com.aidemo.api.log.vo.OperationLogPageQuery;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;

@Mapper
public interface UserOperationLogMapper {

    int insert(UserOperationLog log);

    int insertBatch(@Param("items") List<UserOperationLog> items);

    List<UserOperationLog> selectPage(@Param("query") OperationLogPageQuery query,
                                       @Param("offset") int offset,
                                       @Param("limit") int limit);

    /** //@AI-GEN:2026-11-07 [NEW] by [GLM] CHB 详情（含 TEXT 大字段） */
    UserOperationLog selectDetailById(@Param("id") Long id);

    /**
     * 导出用：keyset 游标分批（create_time,id 降序），不含 TEXT 大字段。
     * cursorTime/cursorId 为上一批最后一行的游标，首批传 null。
     * //@AI-GEN:2026-11-07 [MOD] by [GLM] CHB 以 keyset 替代大 OFFSET/全量 limit
     */
    List<UserOperationLog> selectExportBatch(@Param("query") OperationLogPageQuery query,
                                             @Param("cursorTime") LocalDateTime cursorTime,
                                             @Param("cursorId") Long cursorId,
                                             @Param("batchSize") int batchSize);

    /** 返回符合条件的准确总数 */
    Long countByCondition(@Param("query") OperationLogPageQuery query);

    int deleteExpiredBefore(@Param("cutoff") LocalDateTime cutoff, @Param("batchSize") int batchSize);
}
