package com.aidemo.api.kb.wiki.dto;

import jakarta.validation.constraints.Size;
import lombok.Data;

/** 提交 Wiki 审批请求 */
@Data
public class WikiSubmitApprovalReq {
    @Size(max = 500, message = "审批说明不能超过 500 字符")
    private String comment;
}
