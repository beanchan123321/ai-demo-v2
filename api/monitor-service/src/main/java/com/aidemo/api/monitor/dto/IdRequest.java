package com.aidemo.api.monitor.dto;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * 通用主键请求体。
 * <p>原接口使用路径变量 {@code /{id}} 传递主键，现统一改为请求体携带。</p>
 */
@Data
public class IdRequest {

    @NotNull(message = "ID不能为空")
    private Long id;
}