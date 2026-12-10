package com.aidemo.api.kb.wiki.vo;

import java.time.LocalDateTime;
import java.util.List;

/** LLM Wiki 分页列表项 */
public record KbWikiPageVO(
        Long id,
        Long kbId,
        String kbName,
        Long categoryId,
        String title,
        List<String> aliases,
        String approvalStatus,
        String governanceStatus,
        String sourceMode,
        Boolean hasDraft,
        Integer version,
        Boolean needReview,
        int sourceDocCount,
        String lastChangeLog,
        LocalDateTime updatedAt
) {}
