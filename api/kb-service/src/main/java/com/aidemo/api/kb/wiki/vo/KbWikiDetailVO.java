package com.aidemo.api.kb.wiki.vo;

import java.time.LocalDateTime;
import java.util.List;

/** LLM Wiki 词条详情（含来源文档溯源） */
public record KbWikiDetailVO(
        Long id,
        Long kbId,
        String kbName,
        Long categoryId,
        String title,
        List<String> aliases,
        String summary,
        String approvalStatus,
        Integer version,
        Boolean needReview,
        String lastChangeLog,
        List<SourceDocItem> sourceDocs,
        LocalDateTime createdAt,
        LocalDateTime updatedAt
) {
    public record SourceDocItem(
            Long id,
            Long kbId,
            String title,
            String fileType,
            String approvalStatus,
            String syncStatus
    ) {}
}
