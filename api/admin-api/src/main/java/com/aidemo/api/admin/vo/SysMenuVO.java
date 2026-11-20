package com.aidemo.api.admin.vo;

import com.aidemo.api.admin.entity.SysMenu;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.List;

/**
 * 菜单视图对象
 */
@Data
@Schema(description = "菜单VO")
public class SysMenuVO implements Serializable {

    private static final long serialVersionUID = 1L;

    @Schema(description = "菜单ID")
    @JsonSerialize(using = ToStringSerializer.class)
    private Long id;
    @Schema(description = "父菜单ID")
    @JsonSerialize(using = ToStringSerializer.class)
    private Long parentId;
    @Schema(description = "菜单名称")
    private String menuName;
    @Schema(description = "菜单类型(0=菜单,1=按钮)")
    private Integer menuType;
    @Schema(description = "路由路径")
    private String path;
    @Schema(description = "组件路径")
    private String component;
    @Schema(description = "图标")
    private String icon;
    @Schema(description = "排序号")
    private Integer sortOrder;
    @Schema(description = "状态(0=禁用,1=正常)")
    private Integer status;
    @Schema(description = "可见性(0=隐藏,1=显示)")
    private Integer visible;
    @Schema(description = "子菜单列表")
    private List<SysMenuVO> children;

    /**
     * 从实体对象转换
     */
    public static SysMenuVO fromEntity(SysMenu menu) {
        if (menu == null) {
            return null;
        }
        SysMenuVO vo = new SysMenuVO();
        vo.setId(menu.getId());
        vo.setParentId(menu.getParentId());
        vo.setMenuName(menu.getMenuName());
        vo.setMenuType(menu.getMenuType());
        vo.setPath(menu.getPath());
        vo.setComponent(menu.getComponent());
        vo.setIcon(menu.getIcon());
        vo.setSortOrder(menu.getSortOrder());
        vo.setStatus(menu.getStatus());
        vo.setVisible(menu.getVisible());
        return vo;
    }
}
