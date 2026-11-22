package com.aidemo.api.warehouse.vo;

import com.aidemo.api.warehouse.entity.DwDatasetTable;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import lombok.Data;
import java.time.LocalDateTime;

@Data
public class DatasetTableVO {
    @JsonSerialize(using = ToStringSerializer.class)
    private Long id;
    private String name;
    @JsonSerialize(using = ToStringSerializer.class)
    private Long groupId;
    @JsonSerialize(using = ToStringSerializer.class)
    private Long datasourceId;
    private String type;
    private String info;
    private String datasourceName;
    private String dorisTable;
    /** 是否已同步 Doris: 0/1 //@AI-GEN:2026-10-20 [NEW] by [GLM] ZR */
    private Integer dorisSync;
    private String createBy;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;

    public static DatasetTableVO fromEntity(DwDatasetTable t) {
        DatasetTableVO vo = new DatasetTableVO();
        vo.setId(t.getId());
        vo.setName(t.getName());
        vo.setGroupId(t.getGroupId());
        vo.setDatasourceId(t.getDatasourceId());
        vo.setType(t.getType());
        vo.setInfo(t.getInfo());
        vo.setDorisTable(t.getDorisTable());
        vo.setDorisSync(t.getDorisSync());
        vo.setCreateBy(t.getCreateBy());
        vo.setCreateTime(t.getCreateTime());
        vo.setUpdateTime(t.getUpdateTime());
        return vo;
    }
}
