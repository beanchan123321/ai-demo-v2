//@AI-GEN:2026-10-23 [FIX] by [GLM] CHB
package com.aidemo.api.log.entity;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * 审计日志实体 - 防篡改哈希链
 * 等保2.0三级 - 安全审计要求：审计记录应受到完整性保护，防止篡改和删除
 *
 * 哈希链机制：每条记录的 currentHash = SHA-256(id + userId + username + action +
 *   resource + ipAddress + userAgent + requestBody + responseCode + timestamp + prevHash)，
 *   形成不可篡改的链式结构。
 */
@Data
public class AdminAuditLog {

    /** 主键ID (雪花ID) */
    private Long id;

    /** 操作用户ID */
    private Long userId;

    /** 操作用户名 */
    private String username;

    /** 操作类型（LOGIN/LOGOUT/CREATE/UPDATE/DELETE/PERMISSION_CHANGE等） */
    private String action;

    /** 操作资源（如用户管理、角色管理等） */
    private String resource;

    /** 操作IP地址 */
    private String ipAddress;

    /** 用户代理 */
    private String userAgent;

    /** 请求体摘要（仅记录关键信息，避免存储过多数据） */
    private String requestBody;

    /** 响应状态码 */
    private Integer responseCode;

    /** 操作时间 */
    private LocalDateTime timestamp;

    /**
     * 上一条审计日志的hash值（形成hash链）
     * 第一条记录的prevHash为固定值 "GENESIS"
     */
    private String prevHash;

    /**
     * 当前记录的SHA-256哈希值
     * 计算方式: SHA-256(id + userId + username + action + resource + ipAddress + userAgent +
     *   requestBody + responseCode + timestamp(截断到秒) + prevHash)
     */
    private String currentHash;
}