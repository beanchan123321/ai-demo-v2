package com.aidemo.api.bi.vo;
import com.aidemo.api.bi.entity.BiPanelTemplate;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import lombok.Data;
import org.springframework.beans.BeanUtils;
import java.time.LocalDateTime;
/**
 * TemplateVO：视图对象。
 */
@Data
public class TemplateVO {
    @JsonSerialize(using = ToStringSerializer.class)
    private Long id;
    private String name;
    private String templateType;
    /** 模板分类: ops/overview/monitor，null=未分类 // by [GLM] CHB */
    private String category;
    private String panelStyle;
    private String panelData;
    /** 模板图表配置快照（JSON 数组） */
    // by [GLM] ZR
    private String charts;
    private String snapshot;
    private String createBy;
    private LocalDateTime createTime;
    /**
    * 处理从Entity。
     *
    * @return 结果。
     */
    public static TemplateVO fromEntity(BiPanelTemplate entity) {
        TemplateVO vo = new TemplateVO();
        BeanUtils.copyProperties(entity, vo);
        return vo;
    }
}
