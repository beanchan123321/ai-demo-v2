package com.aidemo.api.warehouse.vo;
import com.aidemo.api.warehouse.entity.DwDatasetField;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import lombok.Data;
@Data
public class DatasetFieldVO {
    @JsonSerialize(using = ToStringSerializer.class)
    private Long id;
    @JsonSerialize(using = ToStringSerializer.class)
    private Long tableId;
    private String originName;
    private String name;
    private String groupType;
    private String type;
    private Integer deType;
    private Integer checked;
    private Integer columnIndex;
    /** 是否计算字段: 0=物理字段, 1=计算字段 */
    // by [GLM] ZR
    private Integer extField;
    /** 字段长度（超长截断），null=不限 // by [GLM] ZR */
    private Integer fieldLength;
    /** 主键标记: 0/1 // by [GLM] ZR */
    private Integer isPrimary;
    /** 语义角色（人员列/路径列/模块列等），取值见 {@link com.aidemo.api.warehouse.enums.SemanticRole} */
    private String semanticRole;
    /** 语义角色来源：DECLARED=数据侧声明，INFERRED=按类型/名称推断 */
    private String roleSource;
    public static DatasetFieldVO fromEntity(DwDatasetField f) {
        DatasetFieldVO vo = new DatasetFieldVO();
        vo.setId(f.getId());
        vo.setTableId(f.getTableId());
        vo.setOriginName(f.getOriginName());
        vo.setName(f.getName());
        vo.setGroupType(f.getGroupType());
        vo.setType(f.getType());
        vo.setDeType(f.getDeType());
        vo.setChecked(f.getChecked());
        vo.setColumnIndex(f.getColumnIndex());
        // by [GLM] ZR
        vo.setExtField(f.getExtField());
        vo.setFieldLength(f.getFieldLength());
        vo.setIsPrimary(f.getIsPrimary());
        return vo;
    }
}
