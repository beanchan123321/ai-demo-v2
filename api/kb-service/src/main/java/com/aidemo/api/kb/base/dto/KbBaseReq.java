package com.aidemo.api.kb.base.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record KbBaseReq(@NotBlank @Size(max = 128) String name,
                        @Size(max = 512) String description,
                        @Size(max = 512) String aclRoles) {
}
