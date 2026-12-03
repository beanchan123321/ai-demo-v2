package com.aidemo.api.kb.base.mapper;

import com.aidemo.api.kb.base.entity.KbWikiPage;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * LLM Wiki 词条 Mapper（SQL 统一在 mapper/KbWikiPageMapper.xml）。
 */
public interface KbWikiPageMapper {

    int insert(KbWikiPage e);

    KbWikiPage selectById(@Param("tenantId") long tenantId, @Param("id") long id);

    List<KbWikiPage> selectByIds(@Param("tenantId") long tenantId, @Param("ids") List<Long> ids);

    KbWikiPage selectByTitle(@Param("tenantId") long tenantId,
                             @Param("kbId") long kbId,
                             @Param("title") String title);

    /**
     * 乐观锁更新：仅当 version 匹配时递增版本号并写入最新摘要与变更日志。
     */
    int updateWithVersion(KbWikiPage e);

    String selectApprovalStatus(@Param("tenantId") long tenantId, @Param("id") long id);

    int casApprovalStatus(@Param("tenantId") long tenantId, @Param("id") long id,
                          @Param("from") String from, @Param("to") String to, @Param("userId") long userId);

    /**
     * 源文档删除或退回草稿时，反查关联该 docId 的 Wiki 词条并标记为待复核。
     */
    int markNeedReviewByDocId(@Param("tenantId") long tenantId,
                              @Param("docIdPattern") String docIdPattern,
                              @Param("userId") long userId);

    /**
     * 源文档删除或编辑退回草稿时，软删除关联该 docId 的 Wiki 词条（待下次审批通过后重新合成）。
     */
    int softDeleteByDocId(@Param("tenantId") long tenantId,
                          @Param("docIdPattern") String docIdPattern,
                          @Param("userId") long userId);

    int updateNeedReview(@Param("tenantId") long tenantId,
                         @Param("id") long id,
                         @Param("needReview") boolean needReview,
                         @Param("userId") long userId);

    List<KbWikiPage> selectScopedPage(@Param("tenantId") long tenantId,
                                      @Param("kbIds") List<Long> kbIds,
                                      @Param("approvalStatus") String approvalStatus,
                                      @Param("keyword") String keyword,
                                      @Param("offset") int offset,
                                      @Param("size") int size);

    long countScoped(@Param("tenantId") long tenantId,
                     @Param("kbIds") List<Long> kbIds,
                     @Param("approvalStatus") String approvalStatus,
                     @Param("keyword") String keyword);

    List<KbWikiPage> selectInsightWikis(@Param("tenantId") long tenantId,
                                        @Param("kbIds") List<Long> kbIds,
                                        @Param("startTime") java.time.LocalDateTime startTime);
}
