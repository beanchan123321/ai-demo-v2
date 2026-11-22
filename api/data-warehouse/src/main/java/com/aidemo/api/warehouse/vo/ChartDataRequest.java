package com.aidemo.api.warehouse.vo;

import lombok.Data;

@Data
public class ChartDataRequest {
    /** 图表 ID（已保存的图表） */
    private Long chartId;
    /** 数据集 ID */
    private Long tableId;
    /** 图表类型 */
    private String type;
    /** X 轴字段 JSON (String or Array) */
    private Object xAxis;
    /** Y 轴字段 JSON (String or Array) */
    private Object yAxis;
    /** 过滤条件 JSON */
    private String customFilter;
    /** 最大返回行数 */
    private Integer resultCount;
    /** 分页偏移量（与 resultCount 配合实现 LIMIT n OFFSET m；null/<=0 时行为与旧版一致） //@AI-GEN:2026-10-25 [NEW] by [GLM] CHB */
    private Integer offset;
    /** 仅编辑时生效参数的运行值（图表链路一般不传） //@AI-GEN:2026-10-16 [NEW] by [GLM] ZR */
    private java.util.Map<String, String> params;
    /** 分享链接的创建者上下文；仅由 data-bi 服务端在验证 opaque token 后注入。 */
    private DatasetUserContext userContext;
}
