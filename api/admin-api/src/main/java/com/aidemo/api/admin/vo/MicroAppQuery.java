// 微应用分页查询参数：status 用 String 接收，空字符串表示不筛选（前端 select 清空时传 ''）
package com.aidemo.api.admin.vo;

import com.aidemo.common.result.BasePageQuery;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * 微应用分页查询参数。
 */
@Data
@EqualsAndHashCode(callSuper = true)
@SuppressWarnings("java:S2160") // Lombok @EqualsAndHashCode(callSuper=true) 已生成 equals/hashCode（含父类字段），Sonar 未识别生成方法
@Schema(description = "微应用分页查询参数")
public class MicroAppQuery extends BasePageQuery {

    private static final long serialVersionUID = 1L;

    @Schema(description = "关键字（appCode/appName 模糊匹配）", example = "data")
    private String keyword;

    @Schema(description = "状态 1 启用 0 停用；空字符串表示不筛选", example = "1")
    private String status;
}
