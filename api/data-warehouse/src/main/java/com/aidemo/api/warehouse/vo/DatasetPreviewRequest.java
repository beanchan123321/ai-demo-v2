package com.aidemo.api.warehouse.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

@Data
@Schema(description = "数据集预览请求")
public class DatasetPreviewRequest {

    @Schema(description = "数据源ID（excel类型可为空）")
    private Long datasourceId;

    /** 数据集表 ID（发布接口按数据集打开时使用） */
    //@AI-GEN:2026-10-13 [NEW] by [GLM] ZR 
    private Long tableId;

    @Schema(description = "类型: db / sql / api / excel")
    private String type;

    @Schema(description = "数据信息(JSON)")
    private String info;

    @Schema(description = "Doris表名（excel类型必填）")
    private String dorisTable;

    @Schema(description = "预览行数, 默认100")
    private Integer limit = 100;

    @Schema(description = "页码（从1开始），用于分页预览")
    private Integer pageNum = 1;

    @Schema(description = "每页行数，默认100")
    private Integer pageSize = 100;

    /** 仅编辑时生效参数的运行值（编辑器预览传入） //@AI-GEN:2026-10-16 [NEW] by [GLM] ZR */
    private java.util.Map<String, String> params;

    /**
     * 调用方携带的用户上下文（无登录会话的定时任务/服务调用使用）
     * <p>一旦提供，优先于 X-User-Id 请求头解析结果，用于注入 CURRENT_USER_* 系统参数</p>
     */
    //@AI-GEN:2026-10-22 [NEW] by [GLM] CHB
    private DatasetUserContext userContext;
}
