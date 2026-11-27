package com.aidemo.api.kb.ontology.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** 更新时 sourceClassId 被忽略（关系归属的源类不可变）。 */
public record RelationReq(@NotNull Long sourceClassId, @NotNull Long targetClassId,
                          @Pattern(regexp = "^[A-Za-z][A-Za-z0-9_]{0,63}$", message = "code 须以字母开头，仅含字母数字下划线，≤64位") String code,
                          @NotBlank @Size(max = 128) String name) {
}
