// by [GLM] CHB URL去ID
package com.aidemo.api.warehouse.vo;
import lombok.Data;
/**
 * 数据集分页查询请求体：GET /api/warehouse/dataset/list（含 ID 类参数 groupId）
 * 翻转为 POST + JSON body 后的查询对象，字段名与原 query 参数一致（契约第 2 条）。
 * groupId/keyword 为可选筛选；pageNum/pageSize 默认 1/10，Service/Controller 侧继续钳制上限。
 */
// S9438 局部抑制：@Data 生成 setter 供 Jackson 反序列化请求体赋值，字段加 final 会破坏绑定；
// Sonar 未识别 Lombok 生成方法。
@SuppressWarnings("java:S9438")
@Data
public class DatasetPageQuery {
    /** 分组 ID（可选筛选；本端点因含该 ID 类参数而整体翻转） */
    private Long groupId;
    /** 名称关键字（可选筛选） */
    private String keyword;
    /** 页码，默认 1 */
    private int pageNum = 1;
    /** 每页条数，默认 10 */
    private int pageSize = 10;
}
