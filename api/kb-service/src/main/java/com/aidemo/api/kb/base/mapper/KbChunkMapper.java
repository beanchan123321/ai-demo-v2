package com.aidemo.api.kb.base.mapper;

import com.aidemo.api.kb.base.entity.KbChunk;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

public interface KbChunkMapper {

    @Insert("""
            INSERT INTO kb_chunk (id, tenant_id, doc_id, content, window_content, window_start, window_end, page_no,
                                  section_path, tags, biz_entity, topic_key, scope_key,
                                  doc_version, doc_status, org_scope, visible_roles, authority_score,
                                  embedding_model_version, sync_status, created_by, updated_by)
            VALUES (#{id}, #{tenantId}, #{docId}, #{content}, #{windowContent}, #{windowStart}, #{windowEnd}, #{pageNo},
                    #{sectionPath}, #{tags}, #{bizEntity}, #{topicKey}, #{scopeKey},
                    COALESCE(#{docVersion}, 1), COALESCE(#{docStatus}, 'ACTIVE'),
                    #{orgScope}, #{visibleRoles}, COALESCE(#{authorityScore}, 1.00),
                    COALESCE(#{embeddingModelVersion}, 'v1'), #{syncStatus}, #{createdBy}, #{updatedBy})
            """)
    int insert(KbChunk e);

    @Insert("""
            <script>
            INSERT INTO kb_chunk (id, tenant_id, doc_id, content, window_content, window_start, window_end, page_no,
                                  section_path, tags, biz_entity, topic_key, scope_key,
                                  doc_version, doc_status, org_scope, visible_roles, authority_score,
                                  embedding_model_version, sync_status, created_by, updated_by)
            VALUES
            <foreach collection="list" item="e" separator=",">
            (#{e.id}, #{e.tenantId}, #{e.docId}, #{e.content}, #{e.windowContent}, #{e.windowStart}, #{e.windowEnd}, #{e.pageNo},
             #{e.sectionPath}, #{e.tags}, #{e.bizEntity}, #{e.topicKey}, #{e.scopeKey},
             COALESCE(#{e.docVersion}, 1), COALESCE(#{e.docStatus}, 'ACTIVE'),
             #{e.orgScope}, #{e.visibleRoles}, COALESCE(#{e.authorityScore}, 1.00),
             COALESCE(#{e.embeddingModelVersion}, 'v1'), #{e.syncStatus}, #{e.createdBy}, #{e.updatedBy})
            </foreach>
            </script>
            """)
    int insertBatch(@Param("list") List<KbChunk> list);

    @Update("""
            UPDATE kb_chunk SET doc_status = #{docStatus}, updated_by = #{userId}
            WHERE doc_id = #{docId} AND tenant_id = #{tenantId} AND deleted = 0
            """)
    int updateDocStatusByDoc(@Param("tenantId") long tenantId,
                             @Param("docId") long docId,
                             @Param("docStatus") String docStatus,
                             @Param("userId") long userId);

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

    @Select("""
            <script>
            SELECT c.*
            FROM kb_chunk c
            INNER JOIN kb_document d ON c.doc_id = d.id AND d.tenant_id = c.tenant_id AND d.deleted = 0
            INNER JOIN kb_base b ON d.kb_id = b.id AND b.tenant_id = d.tenant_id AND b.deleted = 0
            WHERE c.tenant_id = #{tenantId} AND c.deleted = 0
              AND d.approval_status = 'APPROVED'
              AND COALESCE(d.lifecycle_status, 'ACTIVE') = 'ACTIVE'
              AND (d.effective_until IS NULL OR d.effective_until &gt;= NOW())
              AND LOCATE(#{titleQuery}, d.title) &gt; 0
              AND c.id = (
                  SELECT MIN(c2.id) FROM kb_chunk c2
                  WHERE c2.tenant_id = c.tenant_id AND c2.doc_id = c.doc_id AND c2.deleted = 0
              )
            <if test="kbId != null"> AND d.kb_id = #{kbId}</if>
            <if test="categoryIds != null and !categoryIds.isEmpty()">
              AND d.category_id IN <foreach collection="categoryIds" item="cid" open="(" separator="," close=")">#{cid}</foreach>
            </if>
            <if test="aclRoles != null and !aclRoles.isEmpty()">
              AND (b.acl_roles IS NULL OR b.acl_roles = '' OR
                <foreach collection="aclRoles" item="role" open="(" separator=" OR " close=")">
                  FIND_IN_SET(#{role}, b.acl_roles) &gt; 0
                </foreach>
              )
            </if>
            ORDER BY CASE WHEN d.title = #{titleQuery} THEN 0 ELSE 1 END, d.id DESC
            LIMIT 5
            </script>
            """)
    List<KbChunk> selectTitleMatchedFirstChunks(@Param("tenantId") long tenantId,
                                                @Param("kbId") Long kbId,
                                                @Param("categoryIds") List<Long> categoryIds,
                                                @Param("aclRoles") java.util.Set<String> aclRoles,
                                                @Param("titleQuery") String titleQuery);
}