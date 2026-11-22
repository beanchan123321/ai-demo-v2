//@AI-GEN:2026-10-23 [MOD] by [GLM] CHB
package com.aidemo.api.bi.entity;

import lombok.Data;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 大屏公开链接实体 — 对应表 bi_panel_link。
 *
 * <p>管理大屏的公开访问链接，支持链接有效性控制和密码保护。
 * 每个大屏最多对应一条公开链接记录，可通过 enable_pwd 开启密码访问模式。
 *
 * <p>状态说明:
 * <ul>
 *   <li>valid: 0=链接已禁用, 1=链接有效</li>
 *   <li>enablePwd: 0=无需密码, 1=需要输入密码才能访问</li>
 * </ul>
 *
 * @see bi_panel_link
 * @see BiPanelGroup#id 所属大屏
 */
@Data
public class BiPanelLink implements Serializable {
    private static final long serialVersionUID = 1L;

    /** 主键 ID */
    private Long id;

    /** 所属大屏 ID，关联 bi_panel_group.id */
    private Long panelId;

    /** 分享 URL 中使用的不可预测令牌 */
    private String token;

    /** 创建分享时的用户上下文快照（userId、username、realName、deptId） */
    private String contextSnapshot;

    /** 链接是否有效: 0=已禁用, 1=有效 */
    private Integer valid;

    /** 是否启用密码保护: 0=无需密码, 1=需要密码访问 */
    private Integer enablePwd;

    /**
     * 访问密码：以 BCrypt 哈希存储（历史明文在首次校验通过后透明升级为哈希），
     * 仅在 enablePwd=1 时生效。
     */
    private String pwd;

    /** 链接过期时间；到期后公开访问拒绝（【等保2.0】链接须有时效性，杜绝永久有效链接） */
    private LocalDateTime expireTime;

    /** 创建时间 */
    private LocalDateTime createTime;
}
