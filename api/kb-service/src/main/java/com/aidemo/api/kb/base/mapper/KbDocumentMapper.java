package com.aidemo.api.kb.base.mapper;

import com.aidemo.api.kb.base.entity.KbDocument;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

public interface KbDocumentMapper {

    @Insert("""
            INSERT INTO kb_document (id, tenant_id, kb_id, category_id, dept_id, title, file_url, file_type, file_hash,
                   approval_status, sync_status, retry_count, error_msg, created_by, updated_by)
            VALUES (#{id}, #{tenantId}, #{kbId}, #{categoryId}, #{deptId}, #{title}, #{fileUrl}, #{fileType}, #{fileHash},
                   #{approvalStatus}, #{syncStatus}, COALESCE(#{retryCount}, 0), #{errorMsg}, #{createdBy}, #{updatedBy})
            """)
    int insert(KbDocument e);

    @Select("SELECT * FROM kb_document WHERE id = #{id} AND tenant_id = #{tenantId} AND deleted = 0")
    KbDocument selectById(@Param("tenantId") long tenantId, @Param("id") long id);

    /** 基础信息更新；当文档由 APPROVED 修改退回 DRAFT 时同步更新 approval_status。 */
    @Update("""
            UPDATE kb_document SET kb_id = #{kbId}, category_id = #{categoryId}, dept_id = #{deptId}, title = #{title},
                   file_url = #{fileUrl}, file_type = #{fileType}, approval_status = #{approvalStatus},
                   updated_by = #{updatedBy}
            WHERE id = #{id} AND tenant_id = #{tenantId} AND deleted = 0
            """)
    int update(KbDocument e);

    @Update("""
            UPDATE kb_document SET approval_status = 'DRAFT', updated_by = #{userId}
            WHERE id = #{id} AND tenant_id = #{tenantId} AND approval_status = 'APPROVED' AND deleted = 0
            """)
    int resetApprovedToDraft(@Param("tenantId") long tenantId, @Param("id") long id, @Param("userId") long userId);

    @Update("""
            UPDATE kb_document SET deleted = id, updated_by = #{userId}
            WHERE id = #{id} AND tenant_id = #{tenantId} AND deleted = 0
            """)
    int softDelete(@Param("tenantId") long tenantId, @Param("id") long id, @Param("userId") long userId);

    @Select("SELECT approval_status FROM kb_document WHERE id = #{id} AND tenant_id = #{tenantId} AND deleted = 0")
    String selectApprovalStatus(@Param("tenantId") long tenantId, @Param("id") long id);

    @Update("""
            UPDATE kb_document SET approval_status = #{to}, updated_by = #{userId}
            WHERE id = #{id} AND tenant_id = #{tenantId} AND approval_status = #{from} AND deleted = 0
            """)
    int casApprovalStatus(@Param("tenantId") long tenantId, @Param("id") long id,
                          @Param("from") String from, @Param("to") String to, @Param("userId") long userId);

    @Update("""
            UPDATE kb_document SET sync_status = #{syncStatus}
            WHERE id = #{id} AND tenant_id = #{tenantId} AND deleted = 0
            """)
    int updateSyncStatus(@Param("tenantId") long tenantId,
                         @Param("id") long id,
                         @Param("syncStatus") String syncStatus);

    @Update("""
            UPDATE kb_document SET sync_status = #{syncStatus}, retry_count = #{retryCount}, error_msg = #{errorMsg}
            WHERE id = #{id} AND tenant_id = #{tenantId} AND deleted = 0
            """)
    int updateSyncError(@Param("tenantId") long tenantId,
                        @Param("id") long id,
                        @Param("syncStatus") String syncStatus,
                        @Param("retryCount") int retryCount,
                        @Param("errorMsg") String errorMsg);

    @Select("""
            SELECT * FROM kb_document
            WHERE tenant_id = #{tenantId} AND kb_id = #{kbId} AND file_hash = #{fileHash} AND deleted = 0
            ORDER BY id DESC LIMIT 1
            """)
    KbDocument selectByFileHash(@Param("tenantId") long tenantId,
                                @Param("kbId") long kbId,
                                @Param("fileHash") String fileHash);

    @Select("""
            SELECT * FROM kb_document
            WHERE deleted = 0 AND retry_count < #{maxRetries}
              AND (sync_status = 'FAILED' OR (sync_status = 'SYNCING' AND updated_at < DATE_SUB(NOW(), INTERVAL #{staleMinutes} MINUTE)))
            ORDER BY updated_at ASC LIMIT #{limit}
            """)
    List<KbDocument> selectPendingCompensation(@Param("maxRetries") int maxRetries,
                                               @Param("staleMinutes") int staleMinutes,
                                               @Param("limit") int limit);

    @Select("SELECT * FROM kb_document WHERE tenant_id = #{tenantId} AND kb_id = #{kbId} AND deleted = 0 ORDER BY id ASC")
    List<KbDocument> selectByKb(@Param("tenantId") long tenantId, @Param("kbId") long kbId);

    @Select("SELECT COUNT(*) FROM kb_document WHERE tenant_id = #{tenantId} AND kb_id = #{kbId} AND deleted = 0")
    long countByKb(@Param("tenantId") long tenantId, @Param("kbId") long kbId);

    @Select("SELECT COUNT(*) FROM kb_document WHERE tenant_id = #{tenantId} AND category_id = #{categoryId} AND deleted = 0")
    long countByCategory(@Param("tenantId") long tenantId, @Param("categoryId") long categoryId);

    @Select("""
            <script>
            SELECT * FROM kb_document WHERE tenant_id = #{tenantId} AND deleted = 0
            <if test="kbId != null"> AND kb_id = #{kbId}</if>
            <if test="categoryId != null"> AND category_id = #{categoryId}</if>
            <if test="approvalStatus != null and approvalStatus != ''"> AND approval_status = #{approvalStatus}</if>
            <if test="keyword != null and keyword != ''"> AND title LIKE CONCAT('%', #{keyword}, '%')</if>
            ORDER BY id DESC LIMIT #{offset}, #{size}
            </script>
            """)
    List<KbDocument> selectPage(@Param("tenantId") long tenantId, @Param("kbId") Long kbId,
                                @Param("categoryId") Long categoryId, @Param("approvalStatus") String approvalStatus,
                                @Param("keyword") String keyword, @Param("offset") int offset, @Param("size") int size);

    @Select("""
            <script>
            SELECT COUNT(*) FROM kb_document WHERE tenant_id = #{tenantId} AND deleted = 0
            <if test="kbId != null"> AND kb_id = #{kbId}</if>
            <if test="categoryId != null"> AND category_id = #{categoryId}</if>
            <if test="approvalStatus != null and approvalStatus != ''"> AND approval_status = #{approvalStatus}</if>
            <if test="keyword != null and keyword != ''"> AND title LIKE CONCAT('%', #{keyword}, '%')</if>
            </script>
            """)
    long count(@Param("tenantId") long tenantId, @Param("kbId") Long kbId, @Param("categoryId") Long categoryId,
               @Param("approvalStatus") String approvalStatus, @Param("keyword") String keyword);

    @Select("""
            <script>
            SELECT * FROM kb_document WHERE tenant_id = #{tenantId} AND deleted = 0
            <if test="kbIds != null and kbIds.size() > 0">
              AND kb_id IN <foreach collection="kbIds" item="kid" open="(" separator="," close=")">#{kid}</foreach>
            </if>
            <if test="categoryIds != null and categoryIds.size() > 0">
              AND category_id IN <foreach collection="categoryIds" item="cid" open="(" separator="," close=")">#{cid}</foreach>
            </if>
            <if test="approvalStatus != null and approvalStatus != ''"> AND approval_status = #{approvalStatus}</if>
            <if test="keyword != null and keyword != ''"> AND title LIKE CONCAT('%', #{keyword}, '%')</if>
            AND (created_by = #{currentUserId}
              <if test="deptIds != null and deptIds.size() > 0">
                OR dept_id IN <foreach collection="deptIds" item="did" open="(" separator="," close=")">#{did}</foreach>
              </if>
            )
            ORDER BY id DESC LIMIT #{offset}, #{size}
            </script>
            """)
    List<KbDocument> selectScopedPage(@Param("tenantId") long tenantId,
                                      @Param("kbIds") List<Long> kbIds,
                                      @Param("categoryIds") List<Long> categoryIds,
                                      @Param("approvalStatus") String approvalStatus,
                                      @Param("keyword") String keyword,
                                      @Param("currentUserId") long currentUserId,
                                      @Param("deptIds") List<Long> deptIds,
                                      @Param("offset") int offset,
                                      @Param("size") int size);

    @Select("""
            <script>
            SELECT COUNT(*) FROM kb_document WHERE tenant_id = #{tenantId} AND deleted = 0
            <if test="kbIds != null and kbIds.size() > 0">
              AND kb_id IN <foreach collection="kbIds" item="kid" open="(" separator="," close=")">#{kid}</foreach>
            </if>
            <if test="categoryIds != null and categoryIds.size() > 0">
              AND category_id IN <foreach collection="categoryIds" item="cid" open="(" separator="," close=")">#{cid}</foreach>
            </if>
            <if test="approvalStatus != null and approvalStatus != ''"> AND approval_status = #{approvalStatus}</if>
            <if test="keyword != null and keyword != ''"> AND title LIKE CONCAT('%', #{keyword}, '%')</if>
            AND (created_by = #{currentUserId}
              <if test="deptIds != null and deptIds.size() > 0">
                OR dept_id IN <foreach collection="deptIds" item="did" open="(" separator="," close=")">#{did}</foreach>
              </if>
            )
            </script>
            """)
    long countScoped(@Param("tenantId") long tenantId,
                     @Param("kbIds") List<Long> kbIds,
                     @Param("categoryIds") List<Long> categoryIds,
                     @Param("approvalStatus") String approvalStatus,
                     @Param("keyword") String keyword,
                     @Param("currentUserId") long currentUserId,
                     @Param("deptIds") List<Long> deptIds);
}