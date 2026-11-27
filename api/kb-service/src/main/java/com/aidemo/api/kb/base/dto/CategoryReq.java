package com.aidemo.api.kb.base.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 创建时 kbId 必填；更新时 kbId 被忽略（分类不可跨知识库）。 */
public record CategoryReq(Long kbId, Long parentId,
                          @NotBlank @Size(max = 128) String name, Integer sortOrder) {
}
