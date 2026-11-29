package com.aidemo.api.bi.vo;
import com.aidemo.api.bi.entity.BiChartView;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import lombok.Data;
import org.springframework.beans.BeanUtils;
import java.time.LocalDateTime;
/**
 * ChartVO：视图对象。
 */
@Data
public class ChartVO {
    @JsonSerialize(using = ToStringSerializer.class)
    private Long id;
    private String name;
    private String title;
    @JsonSerialize(using = ToStringSerializer.class)
    private Long panelId;
    @JsonSerialize(using = ToStringSerializer.class)
    private Long tableId;
    private String type;
    private String render;
    private String xAxis;
    private String xAxisExt;
    private String yAxis;
    private String yAxisExt;
    private String customAttr;
    private String customStyle;
    private String customFilter;
    private Integer resultCount;
    private Integer refreshEnable;
    private Integer refreshTime;
    private String linkageConfig;
    private String jumpConfig;
    private String drillConfig;
    private String advancedConfig;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
    /** 数据集名称（展示用） */
    private String datasetName;
    /**
    * 处理从Entity。
     *
    * @return 结果。
     */
    public static ChartVO fromEntity(BiChartView entity) {
        ChartVO vo = new ChartVO();
        BeanUtils.copyProperties(entity, vo);
        return vo;
    }
}
