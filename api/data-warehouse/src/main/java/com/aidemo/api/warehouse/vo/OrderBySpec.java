package com.aidemo.api.warehouse.vo;
import lombok.Data;
/** 排序 (ORDER BY) */
@Data
public class OrderBySpec {
    private String field;
    /** asc / desc，默认 asc */
    private String direction;
}
