package com.aidemo.api.warehouse.entity;

import lombok.Data;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 数据集分组实体类，对应表 dw_dataset_group。
 * <p>用于数据集的目录树结构管理，支持多级分组，通过 pid 字段建立父子关系，
 * 便于数据集的分类组织和检索。</p>
 *
 * @see DwDatasetTable
 */
@Data
public class DwDatasetGroup implements Serializable {
    private static final long serialVersionUID = 1L;

    /** 主键ID */
    private Long id;
    
    /** 分组名称 */
    private String name;
    
    /** 父级分组ID，顶级分组为 0 */
    private Long pid;
    
    /** 层级深度，从 1 开始 */
    private Integer level;
    
    /** 分组类型 */
    private String type;
    
    /** 创建人 */
    private String createBy;
    
    /** 创建时间 */
    private LocalDateTime createTime;
}
