package com.aidemo.api.warehouse.vo;
import lombok.Data;
/** 游标分页 (Cursor Streaming) */
@Data
public class CursorSpec {
    /** 上次返回的游标值（首次不传） */
    private String after;
    /** 游标排序字段（必填） */
    private String field;
}
