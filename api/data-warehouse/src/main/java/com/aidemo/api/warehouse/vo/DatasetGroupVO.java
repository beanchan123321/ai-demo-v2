package com.aidemo.api.warehouse.vo;

import com.aidemo.api.warehouse.entity.DwDatasetGroup;
import com.aidemo.api.warehouse.entity.DwDatasetTable;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import lombok.Data;
import java.time.LocalDateTime;
import java.util.List;

@Data
public class DatasetGroupVO {
    @JsonSerialize(using = ToStringSerializer.class)
    private Long id;
    private String name;
    @JsonSerialize(using = ToStringSerializer.class)
    private Long pid;
    private Integer level;
    private String type;
    private LocalDateTime createTime;
    /** 子分组 */
    private List<DatasetGroupVO> children;
    /** 分组下的数据集列表 */
    private List<DatasetTableVO> datasets;

    public static DatasetGroupVO fromEntity(DwDatasetGroup g) {
        DatasetGroupVO vo = new DatasetGroupVO();
        vo.setId(g.getId());
        vo.setName(g.getName());
        vo.setPid(g.getPid());
        vo.setLevel(g.getLevel());
        vo.setType(g.getType());
        vo.setCreateTime(g.getCreateTime());
        return vo;
    }
}
