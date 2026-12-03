package com.aidemo.api.kb.base.mapper;

import com.aidemo.api.kb.base.entity.KbDocument;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 知识文档 Mapper（SQL 统一在 mapper/KbDocumentMapper.xml）。
 */
public interface KbDocumentMapper {

    int insert(KbDocument e);

    KbDocument selectById(@Param("tenantId") long tenantId, @Param("id") long id);

    /** 基础信息更新；当文档由 APPROVED 修改退回 DRAFT 时同步更新 approval_status。 */
    int update(KbDocument e);

    int updateShareAcl(@Param("tenantId") long tenantId,
                       @Param("id") long id,
                       @Param("shareType") String shareType,
                       @Param("aclDeptIds") String aclDeptIds,
                       @Param("userId") long userId);

    int resetApprovedToDraft(@Param("tenantId") long tenantId, @Param("id") long id, @Param("userId") long userId);

    int softDelete(@Param("tenantId") long tenantId, @Param("id") long id, @Param("userId") long userId);

    String selectApprovalStatus(@Param("tenantId") long tenantId, @Param("id") long id);

    int casApprovalStatus(@Param("tenantId") long tenantId, @Param("id") long id,
                          @Param("from") String from, @Param("to") String to, @Param("userId") long userId);

    int updateSyncStatus(@Param("tenantId") long tenantId,
                         @Param("id") long id,
                         @Param("syncStatus") String syncStatus);

    int updateSyncError(@Param("tenantId") long tenantId,
                        @Param("id") long id,
                        @Param("syncStatus") String syncStatus,
                        @Param("retryCount") int retryCount,
                        @Param("errorMsg") String errorMsg);

    KbDocument selectByFileHash(@Param("tenantId") long tenantId,
                                @Param("kbId") long kbId,
                                @Param("fileHash") String fileHash);

    List<KbDocument> selectPendingCompensation(@Param("maxRetries") int maxRetries,
                                               @Param("staleMinutes") int staleMinutes,
                                               @Param("limit") int limit);

    List<KbDocument> selectByKb(@Param("tenantId") long tenantId, @Param("kbId") long kbId);

    long countByKb(@Param("tenantId") long tenantId, @Param("kbId") long kbId);

    long countByCategory(@Param("tenantId") long tenantId, @Param("categoryId") long categoryId);

    List<KbDocument> selectPage(@Param("tenantId") long tenantId, @Param("kbId") Long kbId,
                                @Param("categoryId") Long categoryId, @Param("approvalStatus") String approvalStatus,
                                @Param("keyword") String keyword, @Param("offset") int offset, @Param("size") int size);

    long count(@Param("tenantId") long tenantId, @Param("kbId") Long kbId, @Param("categoryId") Long categoryId,
               @Param("approvalStatus") String approvalStatus, @Param("keyword") String keyword);

    List<KbDocument> selectScopedPage(@Param("tenantId") long tenantId,
                                      @Param("kbIds") List<Long> kbIds,
                                      @Param("categoryIds") List<Long> categoryIds,
                                      @Param("approvalStatus") String approvalStatus,
                                      @Param("keyword") String keyword,
                                      @Param("currentUserId") long currentUserId,
                                      @Param("currentDeptId") Long currentDeptId,
                                      @Param("offset") int offset,
                                      @Param("size") int size);

    long countScoped(@Param("tenantId") long tenantId,
                     @Param("kbIds") List<Long> kbIds,
                     @Param("categoryIds") List<Long> categoryIds,
                     @Param("approvalStatus") String approvalStatus,
                     @Param("keyword") String keyword,
                     @Param("currentUserId") long currentUserId,
                     @Param("currentDeptId") Long currentDeptId);

    List<KbDocument> selectInsightDocs(@Param("tenantId") long tenantId,
                                       @Param("kbIds") List<Long> kbIds,
                                       @Param("startTime") java.time.LocalDateTime startTime);

    List<KbDocument> selectByIds(@Param("tenantId") long tenantId,
                                 @Param("ids") List<Long> ids);

    int updateLifecycle(@Param("tenantId") long tenantId,
                        @Param("id") long id,
                        @Param("lifecycleStatus") String lifecycleStatus,
                        @Param("supersededBy") Long supersededBy,
                        @Param("userId") long userId);

    List<KbDocument> selectExpiredActiveDocs(@Param("limit") int limit);

    List<Long> selectActiveDocIds(@Param("tenantId") long tenantId, @Param("ids") List<Long> ids);

    List<KbDocument> selectActiveDocsByIds(@Param("tenantId") long tenantId, @Param("ids") List<Long> ids);

    List<Long> selectReadableApprovedDocIds(@Param("tenantId") long tenantId,
                                            @Param("kbIds") List<Long> kbIds,
                                            @Param("currentUserId") long currentUserId,
                                            @Param("currentDeptId") Long currentDeptId);

    List<KbDocument> selectPageWithLifecycle(@Param("tenantId") long tenantId, @Param("kbId") Long kbId,
                                             @Param("categoryId") Long categoryId, @Param("approvalStatus") String approvalStatus,
                                             @Param("lifecycleStatus") String lifecycleStatus,
                                             @Param("keyword") String keyword, @Param("offset") int offset, @Param("size") int size);

    long countWithLifecycle(@Param("tenantId") long tenantId, @Param("kbId") Long kbId, @Param("categoryId") Long categoryId,
                            @Param("approvalStatus") String approvalStatus, @Param("lifecycleStatus") String lifecycleStatus,
                            @Param("keyword") String keyword);

    /** 查询被指定文档 supersede 的旧版文档（沿版本链向前追溯）。 */
    KbDocument selectPredecessorBySuperseded(@Param("tenantId") long tenantId, @Param("docId") long docId);

    /** 查询同知识库同 biz_entity 下除当前文档外的现行版本，用于新版审批生效时自动下线旧版。 */
    List<KbDocument> selectActiveByBizEntity(@Param("tenantId") long tenantId,
                                             @Param("kbId") long kbId,
                                             @Param("bizEntity") String bizEntity,
                                             @Param("excludeDocId") long excludeDocId);

    /** 将旧版文档标记为 DEPRECATED（同步更新 lifecycle_status=ARCHIVED、doc_status=DEPRECATED、superseded_by）。 */
    int deprecateOldVersion(@Param("tenantId") long tenantId,
                            @Param("id") long id,
                            @Param("supersededBy") Long supersededBy,
                            @Param("userId") long userId);

    /** 查询已软删或已失效(DEPRECATED/ARCHIVED/EXPIRED)文档 ID，用于四库对账与幽灵数据清理。 */
    List<KbDocument> selectGhostDocsForReconcile(@Param("limit") int limit);

    /** 查询指定租户下仍处于有效(未软删且 ACTIVE)的文档 ID 集合。 */
    List<Long> selectAllActiveDocIdsByTenant(@Param("tenantId") long tenantId);

    /** 查询同知识库下已有文档的 SimHash 指纹列表（用于近似副本去重）。 */
    List<KbDocument> selectSimHashesByKb(@Param("tenantId") long tenantId,
                                         @Param("kbId") long kbId,
                                         @Param("excludeDocId") Long excludeDocId);

    /** 回写文档 SimHash 与内容密度级别。 */
    int updateSimHashAndDensity(@Param("tenantId") long tenantId,
                                @Param("id") long id,
                                @Param("simhash") Long simhash,
                                @Param("contentDensity") String contentDensity);

    /** 回写外文核心文档中文摘要索引。 */
    int updateSummaryZh(@Param("tenantId") long tenantId,
                        @Param("id") long id,
                        @Param("summaryZh") String summaryZh);
}
