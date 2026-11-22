package com.aidemo.api.warehouse.vo;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 主键请求体：POST 接口原路径参数 {@code /{id}} 改为请求体传递。
 */
@Data
public class IdSo {

    @NotNull(message = "ID不能为空")
    private Long id;
}
