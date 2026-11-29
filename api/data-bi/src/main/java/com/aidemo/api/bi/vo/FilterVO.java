package com.aidemo.api.bi.vo;
import com.aidemo.api.bi.entity.BiPanelFilter;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import lombok.Data;
import org.springframework.beans.BeanUtils;
import java.time.LocalDateTime;
/**
 * FilterVO：视图对象。
 */
@Data
public class FilterVO {
    @JsonSerialize(using = ToStringSerializer.class)
    private Long id;
    @JsonSerialize(using = ToStringSerializer.class)
    private Long panelId;
    private String componentId;
    private String filterType;
    private String fieldName;
    @JsonSerialize(using = ToStringSerializer.class)
    private Long datasetId;
    private String label;
    private String defaultValue;
    private String optionsJson;
    private String styleJson;
    private Integer required;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
    /**
    * 处理从Entity。
     *
    * @return 结果。
     */
    public static FilterVO fromEntity(BiPanelFilter entity) {
        FilterVO vo = new FilterVO();
        BeanUtils.copyProperties(entity, vo);
        return vo;
    }
}
