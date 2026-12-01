package com.aidemo.api.kb.base.mapper;

import com.aidemo.api.kb.base.entity.KbWikiPage;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

/**
 * LLM Wiki 词条 Mapper（含乐观锁版本更新与源文档下架标记）。
 */
public interface KbWikiPageMapper {

    @Insert("""
            INSERT INTO kb_wiki_page (
                id, tenant_id, kb_id, category_id, title, aliases, summary, source_doc_ids, entity_ids,
                approval_status, version, last_change_log, need_review, created_by, updated_by
            ) VALUES (
                #{id}, #{tenantId}, #{kbId}, #{categoryId}, #{title}, #{aliases}, #{summary}, #{sourceDocIds}, #{entityIds},
                #{approvalStatus}, #{version}, #{lastChangeLog}, #{needReview}, #{createdBy}, #{updatedBy}
            )
            """)
    int insert(KbWikiPage e);

    @Select("SELECT * FROM kb_wiki_page WHERE id = #{id} AND tenant_id = #{tenantId} AND deleted = 0")
    KbWikiPage selectById(@Param("tenantId") long tenantId, @Param("id") long id);

    @Select("""
            SELECT * FROM kb_wiki_page
            WHERE tenant_id = #{tenantId} AND kb_id = #{kbId} AND title = #{title} AND deleted = 0
            LIMIT 1
            """)
    KbWikiPage selectByTitle(@Param("tenantId") long tenantId,
                             @Param("kbId") long kbId,
                             @Param("title") String title);

    /**
     * 乐观锁更新：仅当 version 匹配时递增版本号并写入最新摘要与变更日志。
     */
    @Update("""
            UPDATE kb_wiki_page
            SET title = #{title},
                aliases = #{aliases},
                summary = #{summary},
                source_doc_ids = #{sourceDocIds},
                entity_ids = #{entityIds},
                approval_status = #{approvalStatus},
                last_change_log = #{lastChangeLog},
                need_review = #{needReview},
                version = version + 1,
                updated_by = #{updatedBy}
            WHERE id = #{id} AND tenant_id = #{tenantId} AND version = #{version} AND deleted = 0
            """)
    int updateWithVersion(KbWikiPage e);

    @Select("SELECT approval_status FROM kb_wiki_page WHERE id = #{id} AND tenant_id = #{tenantId} AND deleted = 0")
    String selectApprovalStatus(@Param("tenantId") long tenantId, @Param("id") long id);

    @Update("""
            UPDATE kb_wiki_page SET approval_status = #{to}, updated_by = #{userId}
            WHERE id = #{id} AND tenant_id = #{tenantId} AND approval_status = #{from} AND deleted = 0
            """)
    int casApprovalStatus(@Param("tenantId") long tenantId, @Param("id") long id,
                          @Param("from") String from, @Param("to") String to, @Param("userId") long userId);

    /**
     * 源文档删除或退回草稿时，反查关联该 docId 的 Wiki 词条并标记为待复核。
     */
    @Update("""
            UPDATE kb_wiki_page
            SET need_review = 1, updated_by = #{userId}
            WHERE tenant_id = #{tenantId}
              AND deleted = 0
              AND source_doc_ids LIKE CONCAT('%', #{docIdPattern}, '%')
            """)
    int markNeedReviewByDocId(@Param("tenantId") long tenantId,
                              @Param("docIdPattern") String docIdPattern,
                              @Param("userId") long userId);

    /**
     * 源文档删除或编辑退回草稿时，软删除关联该 docId 的 Wiki 词条（待下次审批通过后重新合成）。
     */
    @Update("""
            UPDATE kb_wiki_page
            SET deleted = id, updated_by = #{userId}
            WHERE tenant_id = #{tenantId}
              AND deleted = 0
              AND source_doc_ids LIKE CONCAT('%', #{docIdPattern}, '%')
            """)
    int softDeleteByDocId(@Param("tenantId") long tenantId,
                          @Param("docIdPattern") String docIdPattern,
                          @Param("userId") long userId);

    @Update("""
            UPDATE kb_wiki_page
            SET need_review = #{needReview}, updated_by = #{userId}
            WHERE id = #{id} AND tenant_id = #{tenantId} AND deleted = 0
            """)
    int updateNeedReview(@Param("tenantId") long tenantId,
                         @Param("id") long id,
                         @Param("needReview") boolean needReview,
                         @Param("userId") long userId);

    @Select("""
            <script>
            SELECT * FROM kb_wiki_page
            WHERE tenant_id = #{tenantId} AND deleted = 0
              AND kb_id IN <foreach collection="kbIds" item="kid" open="(" separator="," close=")">#{kid}</foreach>
            <if test="approvalStatus != null and approvalStatus != ''"> AND approval_status = #{approvalStatus}</if>
            <if test="keyword != null and keyword != ''">
              AND (title LIKE CONCAT('%', #{keyword}, '%') OR aliases LIKE CONCAT('%', #{keyword}, '%'))
            </if>
            ORDER BY updated_at DESC, id DESC LIMIT #{offset}, #{size}
            </script>
            """)
    List<KbWikiPage> selectScopedPage(@Param("tenantId") long tenantId,
                                      @Param("kbIds") List<Long> kbIds,
                                      @Param("approvalStatus") String approvalStatus,
                                      @Param("keyword") String keyword,
                                      @Param("offset") int offset,
                                      @Param("size") int size);

    @Select("""
            <script>
            SELECT COUNT(*) FROM kb_wiki_page
            WHERE tenant_id = #{tenantId} AND deleted = 0
              AND kb_id IN <foreach collection="kbIds" item="kid" open="(" separator="," close=")">#{kid}</foreach>
            <if test="approvalStatus != null and approvalStatus != ''"> AND approval_status = #{approvalStatus}</if>
            <if test="keyword != null and keyword != ''">
              AND (title LIKE CONCAT('%', #{keyword}, '%') OR aliases LIKE CONCAT('%', #{keyword}, '%'))
            </if>
            </script>
            """)
    long countScoped(@Param("tenantId") long tenantId,
                     @Param("kbIds") List<Long> kbIds,
                     @Param("approvalStatus") String approvalStatus,
                     @Param("keyword") String keyword);

    @Select("""
            <script>
            SELECT id, kb_id, category_id, title, aliases, approval_status, source_doc_ids, created_at, updated_at
            FROM kb_wiki_page
            WHERE tenant_id = #{tenantId} AND deleted = 0 AND approval_status = 'APPROVED'
              AND kb_id IN <foreach collection="kbIds" item="kid" open="(" separator="," close=")">#{kid}</foreach>
            <if test="startTime != null"> AND created_at &gt;= #{startTime}</if>
            ORDER BY updated_at DESC, id DESC
            </script>
            """)
    List<KbWikiPage> selectInsightWikis(@Param("tenantId") long tenantId,
                                        @Param("kbIds") List<Long> kbIds,
                                        @Param("startTime") java.time.LocalDateTime startTime);
}
