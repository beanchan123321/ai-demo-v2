package com.aidemo.api.kb.base.mapper;

import com.aidemo.api.kb.base.entity.KbDocWikiRel;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 源文档与 Wiki 词条多对多关联 Mapper（SQL 统一在 mapper/KbDocWikiRelMapper.xml）。
 */
public interface KbDocWikiRelMapper {

    int upsertActive(@Param("id") long id,
                     @Param("tenantId") long tenantId,
                     @Param("docId") long docId,
                     @Param("docVersion") int docVersion,
                     @Param("wikiPageId") long wikiPageId);

    int invalidateByDoc(@Param("tenantId") long tenantId, @Param("docId") long docId);

    List<Long> selectWikiIdsByDoc(@Param("tenantId") long tenantId, @Param("docId") long docId);

    List<Long> selectActiveDocIdsByWiki(@Param("tenantId") long tenantId, @Param("wikiPageId") long wikiPageId);

    List<KbDocWikiRel> selectByWiki(@Param("tenantId") long tenantId, @Param("wikiPageId") long wikiPageId);
}
