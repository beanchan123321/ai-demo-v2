package com.aidemo.api.kb.base.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.List;

/** 创建时 kbId 必填；更新时 kbId 被忽略（文档不可跨知识库）。 */
public record DocumentReq(Long kbId, Long categoryId,
                          @NotBlank @Size(max = 256) String title,
                          @Size(max = 1024) String fileUrl,
                          @Size(max = 32) String fileType,
                          Long deptId,
                          String shareType,
                          List<Long> aclDeptIds,
                          String contentText) {
    public DocumentReq(Long kbId, Long categoryId, String title, String fileUrl, String fileType) {
        this(kbId, categoryId, title, fileUrl, fileType, null, "SELF_DEPT", null, null);
    }

    public DocumentReq(Long kbId, Long categoryId, String title, String fileUrl, String fileType, Long deptId) {
        this(kbId, categoryId, title, fileUrl, fileType, deptId, "SELF_DEPT", null, null);
    }
}
