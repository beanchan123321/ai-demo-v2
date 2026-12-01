package com.aidemo.api.kb.base.mapper;

import com.aidemo.api.kb.base.entity.KbChunk;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

public interface KbChunkMapper {

    @Insert("""
            INSERT INTO kb_chunk (id, tenant_id, doc_id, content, window_content, window_start, window_end, page_no, sync_status, created_by, updated_by)
            VALUES (#{id}, #{tenantId}, #{docId}, #{content}, #{windowContent}, #{windowStart}, #{windowEnd}, #{pageNo}, #{syncStatus}, #{createdBy}, #{updatedBy})
            """)
    int insert(KbChunk e);

    @Select("SELECT * FROM kb_chunk WHERE id = #{id} AND tenant_id = #{tenantId} AND deleted = 0")
    KbChunk selectById(@Param("tenantId") long tenantId, @Param("id") long id);

    @Select("SELECT * FROM kb_chunk WHERE tenant_id = #{tenantId} AND doc_id = #{docId} AND deleted = 0 ORDER BY page_no, id")
    List<KbChunk> selectByDoc(@Param("tenantId") long tenantId, @Param("docId") long docId);

    @Update("""
            UPDATE kb_chunk SET content = #{content}, window_content = #{windowContent}, page_no = #{pageNo}, updated_by = #{updatedBy}
            WHERE id = #{id} AND tenant_id = #{tenantId} AND deleted = 0
            """)
    int update(KbChunk e);

    @Update("""
            UPDATE kb_chunk SET deleted = id, updated_by = #{userId}
            WHERE id = #{id} AND tenant_id = #{tenantId} AND deleted = 0
            """)
    int softDelete(@Param("tenantId") long tenantId, @Param("id") long id, @Param("userId") long userId);

    @Update("""
            UPDATE kb_chunk SET deleted = id, updated_by = #{userId}
            WHERE doc_id = #{docId} AND tenant_id = #{tenantId} AND deleted = 0
            """)
    int softDeleteByDoc(@Param("tenantId") long tenantId, @Param("docId") long docId, @Param("userId") long userId);

    @Select("""
            <script>
            SELECT COUNT(*) FROM kb_chunk c
            INNER JOIN kb_document d ON c.doc_id = d.id AND d.tenant_id = c.tenant_id AND d.deleted = 0 AND d.approval_status = 'APPROVED'
            WHERE c.tenant_id = #{tenantId} AND c.deleted = 0
              AND d.kb_id IN <foreach collection="kbIds" item="kid" open="(" separator="," close=")">#{kid}</foreach>
            <if test="startTime != null"> AND d.created_at &gt;= #{startTime}</if>
            </script>
            """)
    long countByKbIds(@Param("tenantId") long tenantId,
                      @Param("kbIds") List<Long> kbIds,
                      @Param("startTime") java.time.LocalDateTime startTime);

    @Select("""
            <script>
            SELECT d.id AS docId, COUNT(c.id) AS chunkCount
            FROM kb_document d
            LEFT JOIN kb_chunk c ON c.doc_id = d.id AND c.tenant_id = d.tenant_id AND c.deleted = 0
            WHERE d.tenant_id = #{tenantId} AND d.deleted = 0 AND d.approval_status = 'APPROVED'
              AND d.kb_id IN <foreach collection="kbIds" item="kid" open="(" separator="," close=")">#{kid}</foreach>
            <if test="startTime != null"> AND d.created_at &gt;= #{startTime}</if>
            GROUP BY d.id
            </script>
            """)
    List<java.util.Map<String, Object>> selectDocChunkCounts(@Param("tenantId") long tenantId,
                                                             @Param("kbIds") List<Long> kbIds,
                                                             @Param("startTime") java.time.LocalDateTime startTime);
}