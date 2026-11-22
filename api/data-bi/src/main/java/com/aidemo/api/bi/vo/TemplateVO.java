package com.aidemo.api.bi.vo;

import com.aidemo.api.bi.entity.BiPanelTemplate;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import lombok.Data;
import org.springframework.beans.BeanUtils;

import java.time.LocalDateTime;

@Data
public class TemplateVO {

    @JsonSerialize(using = ToStringSerializer.class)
    private Long id;

    private String name;
    private String templateType;
    /** 模板分类: ops/overview/monitor，null=未分类 //@AI-GEN:2026-11-13 [NEW] by [GLM] CHB */
    private String category;
    private String panelStyle;
    private String panelData;
    /** 模板图表配置快照（JSON 数组） */
    //@AI-GEN:2026-10-12 [NEW] by [GLM] ZR 
    private String charts;
    private String snapshot;
    private String createBy;
    private LocalDateTime createTime;

    public static TemplateVO fromEntity(BiPanelTemplate entity) {
        TemplateVO vo = new TemplateVO();
        BeanUtils.copyProperties(entity, vo);
        return vo;
    }
}
