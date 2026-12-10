package com.aidemo.api.kb.retrieval.mapper;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * 知识缺口与企业同义词 Mapper。
 */
public interface KbKnowledgeGapMapper {

    @Insert("""
            INSERT INTO kb_knowledge_gap (id, tenant_id, kb_id, query_text, query_hash, rewritten_query, top_score, threshold, hit_count, last_hit_at, resolved)
            VALUES (#{id}, #{tenantId}, #{kbId}, #{queryText}, #{queryHash}, #{rewrittenQuery}, #{topScore}, #{threshold}, 1, CURRENT_TIMESTAMP(3), 0)
            ON DUPLICATE KEY UPDATE
                hit_count = hit_count + 1,
                last_hit_at = CURRENT_TIMESTAMP(3),
                top_score = LEAST(top_score, VALUES(top_score))
            """)
    int insertGapWithHash(@Param("id") long id,
                          @Param("tenantId") long tenantId,
                          @Param("kbId") Long kbId,
                          @Param("queryText") String queryText,
                          @Param("queryHash") String queryHash,
                          @Param("rewrittenQuery") String rewrittenQuery,
                          @Param("topScore") double topScore,
                          @Param("threshold") double threshold);

    default int insertGap(long id,
                          long tenantId,
                          Long kbId,
                          String queryText,
                          String rewrittenQuery,
                          double topScore,
                          double threshold) {
        return insertGapWithHash(id, tenantId, kbId, queryText,
                normalizeAndHash(queryText), rewrittenQuery, topScore, threshold);
    }

    static String normalizeAndHash(String rawQuery) {
        String norm = (rawQuery == null ? "" : rawQuery)
                .trim()
                .replaceAll("\\s+", " ")
                .replaceAll("[。！？；，、,.!?;:]+$", "")
                .toLowerCase(Locale.ROOT);
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(norm.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }

    @Select("""
            SELECT term, synonyms FROM kb_synonym
            WHERE tenant_id = #{tenantId} AND deleted = 0
              AND (kb_id IS NULL OR kb_id = #{kbId})
            """)
    List<Map<String, Object>> selectSynonyms(@Param("tenantId") long tenantId, @Param("kbId") Long kbId);
}
