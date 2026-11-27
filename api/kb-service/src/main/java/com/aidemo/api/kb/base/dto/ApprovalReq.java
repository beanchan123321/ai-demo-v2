package com.aidemo.api.kb.base.dto;

import jakarta.validation.constraints.Size;

public record ApprovalReq(@Size(max = 512) String comment) {
}
