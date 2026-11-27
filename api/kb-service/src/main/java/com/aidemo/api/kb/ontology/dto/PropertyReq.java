package com.aidemo.api.kb.ontology.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** code 创建后不可变，更新时被忽略。 */
public record PropertyReq(@Pattern(regexp = "^[A-Za-z][A-Za-z0-9_]{0,63}$", message = "code 须以字母开头，仅含字母数字下划线，≤64位") String code,
                          @NotBlank @Size(max = 128) String name,
                          @NotBlank String dataType,
                          Boolean isRequired) {
}
