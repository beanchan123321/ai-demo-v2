//@AI-GEN:2026-11-11 [FIX] by [GLM] CHB SEC-017：公开链接查看/过滤组件查询由 GET query 迁移为 POST body，
// 密码不再出现在 URL/访问日志/网关审计中。字段名 linkId、pwd 与前端约定契约严格一致。
package com.aidemo.api.bi.vo;

import lombok.Data;

/**
 * 公开链接免登录查看请求体（POST /api/bi/panel/view 与 /api/bi/panel/view/filters）。
 * <p>原 GET /view?linkId=&amp;pwd= 的 query 参数整体迁入 body；逻辑校验
 * （链接有效性/BCrypt 密码/有效期/失败限流）保持不变，端点仍在网关免登录白名单内。
 */
@Data
public class PanelViewRequest {

    /** 公开链接 ID（即链接 token） */
    private String linkId;

    /** 访问密码明文（链接未开启密码保护时可不传） */
    private String pwd;
}
