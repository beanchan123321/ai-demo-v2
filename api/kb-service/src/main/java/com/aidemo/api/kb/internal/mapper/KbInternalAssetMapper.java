package com.aidemo.api.kb.internal.mapper;

import org.apache.ibatis.annotations.Param;

/**
 * 知识资产内部校验 Mapper（SQL 统一在 mapper/KbInternalAssetMapper.xml）。
 */
public interface KbInternalAssetMapper {

    long countActiveBase(@Param("tenantId") long tenantId, @Param("id") long id);

    long countActiveDocument(@Param("tenantId") long tenantId, @Param("id") long id);

    long countActiveWiki(@Param("tenantId") long tenantId, @Param("id") long id);
}
