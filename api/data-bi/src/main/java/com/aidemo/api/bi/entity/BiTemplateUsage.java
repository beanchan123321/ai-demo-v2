//@AI-GEN:2026-10-12 [NEW] by [GLM] ZR
package com.aidemo.api.bi.entity;

import lombok.Data;
import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 模板使用记录实体 — 对应表 bi_template_usage。
 *
 * <p>用户通过【使用模板】从模板创建驾驶舱时写入一条记录，
 * 用于模板详情展示"使用该模板发布驾驶舱"的用户列表。
 *
 * @see bi_template_usage
 * @see BiPanelTemplate 被使用的模板
 * @see BiPanelGroup 由模板创建的大屏
 */
@Data
public class BiTemplateUsage implements Serializable {
    private static final long serialVersionUID = 1L;

    /** 主键 ID */
    private Long id;

    /** 模板 ID */
    private Long templateId;

    /** 由模板创建的大屏 ID */
    private Long panelId;

    /** 使用者用户 ID */
    private Long userId;

    /** 使用者用户名（网关注入） */
    private String username;

    /** 使用者姓名（网关注入） */
    private String realName;

    /** 使用时间 */
    private LocalDateTime createTime;
}
