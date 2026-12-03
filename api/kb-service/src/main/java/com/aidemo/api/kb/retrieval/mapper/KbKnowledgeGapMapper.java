package com.aidemo.api.kb.retrieval.mapper;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;
import java.util.Map;

/**
 * 知识缺口与企业同义词 Mapper。
 */
public interface KbKnowledgeGapMapper {

    @Insert("""
            INSERT INTO kb_knowledge_gap (id, tenant_id, kb_id, query_text, rewritten_query, top_score, threshold, hit_count, resolved)
            VALUES (#{id}, #{tenantId}, #{kbId}, #{queryText}, #{rewrittenQuery}, #{topScore}, #{threshold}, 1, 0)
            """)
    int insertGap(@Param("id") long id,
                  @Param("tenantId") long tenantId,
                  @Param("kbId") Long kbId,
                  @Param("queryText") String queryText,
                  @Param("rewrittenQuery") String rewrittenQuery,
                  @Param("topScore") double topScore,
                  @Param("threshold") double threshold);

    @Select("""
            SELECT term, synonyms FROM kb_synonym
            WHERE tenant_id = #{tenantId} AND deleted = 0
              AND (kb_id IS NULL OR kb_id = #{kbId})
            """)
    List<Map<String, Object>> selectSynonyms(@Param("tenantId") long tenantId, @Param("kbId") Long kbId);
}
