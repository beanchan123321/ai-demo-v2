// 微应用列表/启用清单响应 VO：字段与前端 MicroAppManage.vue、microRegistry.js 对齐
package com.aidemo.api.admin.vo;

import com.aidemo.api.admin.entity.SysMicroApp;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 微应用视图对象。
 */
@Data
@Schema(description = "微应用信息")
public class MicroAppVO implements Serializable {

    private static final long serialVersionUID = 1L;

    @JsonSerialize(using = ToStringSerializer.class)
    @JsonFormat(shape = JsonFormat.Shape.STRING)
    @Schema(description = "主键")
    private Long id;

    @Schema(description = "微应用唯一标识")
    private String appCode;

    @Schema(description = "应用名称")
    private String appName;

    @Schema(description = "远程入口地址")
    private String entryUrl;

    @Schema(description = "路由前缀")
    private String routePrefix;

    @Schema(description = "版本号")
    private String version;

    @Schema(description = "能力描述")
    private String description;

    @Schema(description = "排序")
    private Integer sortOrder;

    @Schema(description = "状态 1 启用 0 停用")
    private Integer status;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    @Schema(description = "创建时间")
    private LocalDateTime createTime;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    @Schema(description = "更新时间")
    private LocalDateTime updateTime;

    public static MicroAppVO fromEntity(SysMicroApp entity) {
        if (entity == null) {
            return null;
        }
        MicroAppVO vo = new MicroAppVO();
        vo.setId(entity.getId());
        vo.setAppCode(entity.getAppCode());
        vo.setAppName(entity.getAppName());
        vo.setEntryUrl(entity.getEntryUrl());
        vo.setRoutePrefix(entity.getRoutePrefix());
        vo.setVersion(entity.getVersion());
        vo.setDescription(entity.getDescription());
        vo.setSortOrder(entity.getSortOrder());
        vo.setStatus(entity.getStatus());
        vo.setCreateTime(entity.getCreateTime());
        vo.setUpdateTime(entity.getUpdateTime());
        return vo;
    }
}
