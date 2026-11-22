//@AI-GEN:2026-10-13 [NEW] by [GLM] ZR
package com.aidemo.api.warehouse.entity;

import lombok.Data;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 数据集发布接口实体 — 对应表 dw_published_api。
 *
 * <p>将数据集动态发布为对外 API：开放访问端点
 * GET /api/warehouse/open/{apiCode}?token={token}（免网关 JWT，走 token 鉴权），
 * status 控制启用/停用，停用后开放端点拒绝访问。
 *
 * @see dw_published_api
 */
@Data
public class DwPublishedApi implements Serializable {
    private static final long serialVersionUID = 1L;

    /** 主键 ID */
    private Long id;

    /** 接口名称 */
    private String name;

    /** 源数据集 ID */
    private Long datasetId;

    /** 接口编码（开放路径段） */
    private String apiCode;

    /**
     * 访问令牌（历史字段：明文或 ENCv1 密文）。
     *
     * <p>等保2.0 B2-C3 起新令牌一律写 {@link #tokenHash}/{@link #tokenSalt}，本字段置空串；
     * 仅历史行在完成哈希迁移前保留值。任何响应都必须剔除本字段。
     */
    private String token;

    /** 令牌摘要 SHA-256(salt + 明文)，B2-C3 起写库 */
    private String tokenHash;

    /** 令牌盐（32 位十六进制随机串） */
    private String tokenSalt;

    /**
     * 一次性明文令牌：仅在「发布」「重置令牌」的响应里返回，不落库、列表/详情接口必须为空。
     */
    private String plaintextToken;

    /** 描述 */
    private String description;

    /** 状态: 1=启用 0=停用 */
    private Integer status;

    /** 创建人 */
    private String createBy;

    /** 创建时间 */
    private LocalDateTime createTime;

    /** 更新时间 */
    private LocalDateTime updateTime;

    /** 逻辑删除标识: 0=未删除, 1=已删除 */
    private Integer deleted;
}
