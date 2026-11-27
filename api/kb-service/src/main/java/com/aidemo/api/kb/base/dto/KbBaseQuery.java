package com.aidemo.api.kb.base.dto;

import com.aidemo.common.result.BasePageQuery;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class KbBaseQuery extends BasePageQuery {
    private String keyword;
}
