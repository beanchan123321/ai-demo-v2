package com.aidemo.api.kb.wiki.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/** 人工修订 LLM Wiki 词条请求 */
@Data
public class WikiPageUpdateReq {

    @NotBlank(message = "词条标题不能为空")
    @Size(max = 200, message = "词条标题不能超过 200 字符")
    private String title;

    private List<String> aliases;

    @NotBlank(message = "词条 Markdown 正文不能为空")
    private String summary;

    @Size(max = 500, message = "变更说明不能超过 500 字符")
    private String lastChangeLog;

    @NotNull(message = "版本号不能为空")
    private Integer version;
}
