// 微应用新增/编辑/删除/启停请求体（前端统一 payload 字段）
package com.aidemo.api.admin.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serializable;

/**
 * 微应用写操作请求体。
 *
 * <p>update 时 appCode 会被忽略（契约：appCode 不允许修改）；delete/status 复用本类传 id/status。</p>
 */
@Data
@Schema(description = "微应用写操作请求")
public class MicroAppRequest implements Serializable {

    private static final long serialVersionUID = 1L;

    @Schema(description = "主键（编辑/删除/启停必填）")
    private Long id;

    @Schema(description = "微应用唯一标识（新增必填，编辑忽略）", example = "data-bi")
    private String appCode;

    @Schema(description = "应用名称", example = "数据分析")
    private String appName;

    @Schema(description = "远程入口", example = "/micro/data-bi/remoteEntry.js")
    private String entryUrl;

    @Schema(description = "路由前缀", example = "/bi")
    private String routePrefix;

    @Schema(description = "版本号", example = "1.0.0")
    private String version;

    @Schema(description = "能力描述")
    private String description;

    @Schema(description = "排序", example = "1")
    private Integer sortOrder;

    @Schema(description = "状态 1 启用 0 停用", example = "1")
    private Integer status;
}
