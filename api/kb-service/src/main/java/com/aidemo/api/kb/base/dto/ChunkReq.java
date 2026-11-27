package com.aidemo.api.kb.base.dto;

import jakarta.validation.constraints.NotBlank;

public record ChunkReq(@NotBlank String content, Integer pageNo) {
}
