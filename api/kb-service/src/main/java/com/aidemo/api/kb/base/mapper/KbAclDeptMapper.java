package com.aidemo.api.kb.base.mapper;

import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 知识空间与文档可见组织关联中间表 Mapper（SQL 统一在 mapper/KbAclDeptMapper.xml）。
 */
public interface KbAclDeptMapper {

    record AclDeptRow(long id, long tenantId, long targetId, long deptId) {}

    record TargetDeptPair(Long targetId, Long deptId) {}

    List<Long> selectBaseDeptIds(@Param("tenantId") long tenantId, @Param("kbId") long kbId);

    List<TargetDeptPair> selectBaseAclPairs(@Param("tenantId") long tenantId, @Param("kbIds") List<Long> kbIds);

    int deleteByBase(@Param("tenantId") long tenantId, @Param("kbId") long kbId);

    int batchInsertBase(@Param("rows") List<AclDeptRow> rows);

    List<Long> selectDocDeptIds(@Param("tenantId") long tenantId, @Param("docId") long docId);

    List<TargetDeptPair> selectDocAclPairs(@Param("tenantId") long tenantId, @Param("docIds") List<Long> docIds);

    int deleteByDoc(@Param("tenantId") long tenantId, @Param("docId") long docId);

    int batchInsertDoc(@Param("rows") List<AclDeptRow> rows);

    int pruneDocAclNotIn(@Param("tenantId") long tenantId,
                         @Param("kbId") long kbId,
                         @Param("allowedDeptIds") List<Long> allowedDeptIds);

    int resetEmptyShareTypeToSelf(@Param("tenantId") long tenantId,
                                  @Param("kbId") long kbId,
                                  @Param("userId") long userId);
}
