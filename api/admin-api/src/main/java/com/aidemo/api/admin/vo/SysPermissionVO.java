package com.aidemo.api.admin.vo;

import com.aidemo.api.admin.entity.SysPermission;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 权限视图对象
 */
@Data
@Schema(description = "权限VO")
public class SysPermissionVO implements Serializable {

    private static final long serialVersionUID = 1L;

    @Schema(description = "权限ID")
    @JsonSerialize(using = ToStringSerializer.class)
    private Long id;
    @Schema(description = "所属菜单ID")
    @JsonSerialize(using = ToStringSerializer.class)
    private Long menuId;
    @Schema(description = "权限名称")
    private String permName;
    @Schema(description = "权限编码")
    private String permCode;
    @Schema(description = "权限类型(0=页面,1=按钮)")
    private Integer permType;
    @Schema(description = "API请求路径")
    private String apiPath;
    @Schema(description = "权限描述")
    private String description;
    @Schema(description = "状态(0=禁用,1=正常)")
    private Integer status;
    @Schema(description = "创建时间")
    private LocalDateTime createTime;

    /**
     * 从实体对象转换
     */
    public static SysPermissionVO fromEntity(SysPermission permission) {
        if (permission == null) {
            return null;
        }
        SysPermissionVO vo = new SysPermissionVO();
        vo.setId(permission.getId());
        vo.setMenuId(permission.getMenuId());
        vo.setPermName(permission.getPermName());
        vo.setPermCode(permission.getPermCode());
        vo.setPermType(permission.getPermType());
        vo.setApiPath(permission.getApiPath());
        vo.setDescription(permission.getDescription());
        vo.setStatus(permission.getStatus());
        vo.setCreateTime(permission.getCreateTime());
        return vo;
    }
}
