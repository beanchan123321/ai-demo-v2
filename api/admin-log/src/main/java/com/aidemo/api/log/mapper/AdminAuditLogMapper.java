//@AI-GEN:2026-10-23 [FIX] by [GLM] CHB
package com.aidemo.api.log.mapper;

import com.aidemo.api.log.entity.AdminAuditLog;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 审计日志 Mapper - 防篡改审计日志数据访问层
 */
@Mapper
public interface AdminAuditLogMapper {

    /**
     * 插入审计日志记录
     */
    int insert(AdminAuditLog log);

    /**
     * 分页查询审计日志
     */
    List<AdminAuditLog> selectPage(@Param("username") String username,
                                    @Param("action") String action,
                                    @Param("offset") int offset,
                                    @Param("limit") int limit);

    /**
     * 查询总数
     */
    long count(@Param("username") String username,
               @Param("action") String action);

    /**
     * 获取最后一条审计日志的 currentHash（用于构建哈希链）
     * SQL 带 FOR UPDATE，必须在事务内调用
     */
    String selectLastHash();

    /**
     * 按ID顺序查询审计日志（用于哈希链校验）
     */
    List<AdminAuditLog> selectAllOrderByAsc();

    /**
     * 查询 [startId, endId] 区间内按 id 升序的最多 limit 条记录
     * （用于哈希链分段流式校验，避免一次性 load 全表）
     */
    List<AdminAuditLog> selectByIdRange(@Param("startId") Long startId,
                                         @Param("endId") Long endId,
                                         @Param("limit") int limit);
}