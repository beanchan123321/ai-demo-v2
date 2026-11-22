//@AI-GEN:2026-11-11 [FIX] by [GLM] CHB SEC-017：公开链接图表取数由 GET query 迁移为 POST body，
// 密码不再出现在 URL/访问日志/网关审计中。字段名 linkId、chartId、pwd、customFilter 与前端契约严格一致。
package com.aidemo.api.bi.vo;

import lombok.Data;

/**
 * 公开链接免登录图表数据查询请求体（POST /api/bi/panel/view/chart-data）。
 * <p>原 GET /view/chart-data?linkId=&amp;chartId=&amp;pwd=&amp;customFilter= 的 query 参数整体迁入 body；
 * customFilter 与原 @RequestParam 同型（JSON 过滤条件字符串）。
 */
@Data
public class PanelViewChartRequest {

    /** 公开链接 ID（即链接 token） */
    private String linkId;

    /** 图表 ID，必须属于该公开链接看板 */
    private Long chartId;

    /** 访问密码明文（链接未开启密码保护时可不传） */
    private String pwd;

    /** 前端过滤条件（JSON 字符串），与编辑器「应用过滤」后口径一致 */
    private String customFilter;
}
