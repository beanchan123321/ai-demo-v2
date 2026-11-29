// by [GLM] ZR
package com.aidemo.api.bi.vo;
import com.aidemo.api.bi.entity.BiPanelHomeScope;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import lombok.Data;
import java.time.LocalDateTime;
/**
 * 首页驾驶舱作用域绑定展示 VO
 */
@Data
public class HomeScopeVO {
    @JsonSerialize(using = ToStringSerializer.class)
    private Long id;
    /** 作用域类型：ROLE_GROUP/USER */
    private String scopeType;
    @JsonSerialize(using = ToStringSerializer.class)
    private Long scopeId;
    /** 绑定的大屏 ID */
    @JsonSerialize(using = ToStringSerializer.class)
    private Long panelId;
    /** 大屏名称（冗余展示） */
    private String panelName;
    /** 更新人 */
    private String updateBy;
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime updateTime;
    /**
    * 处理从Entity。
     *
    * @param entity 参数。
    * @return 结果。
     */
    public static HomeScopeVO fromEntity(BiPanelHomeScope entity, String panelName) {
        HomeScopeVO vo = new HomeScopeVO();
        vo.setId(entity.getId());
        vo.setScopeType(entity.getScopeType());
        vo.setScopeId(entity.getScopeId());
        vo.setPanelId(entity.getPanelId());
        vo.setPanelName(panelName);
        vo.setUpdateBy(entity.getUpdateBy());
        vo.setUpdateTime(entity.getUpdateTime());
        return vo;
    }
}
