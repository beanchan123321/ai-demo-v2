package com.aidemo.api.warehouse.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

import java.util.List;

/**
 * 数据集调用方携带的用户上下文
 * <p>用于 SQL 数据集的系统参数注入：当前用户 ID、账号、本部门、本部门及下级部门。
 * 调用方（如监控规则定时任务、报表调度）没有登录会话，需要显式携带该上下文。</p>
 */
//@AI-GEN:2026-10-22 [NEW] by [GLM] CHB
@Data
@Schema(description = "数据集调用的用户上下文（系统参数注入）")
public class DatasetUserContext {

    @com.fasterxml.jackson.annotation.JsonAlias("CURRENT_USER_ID")
    @Schema(description = "用户 ID（CURRENT_USER_ID）")
    private Long userId;

    @com.fasterxml.jackson.annotation.JsonAlias("CURRENT_USER_NAME")
    @Schema(description = "用户账号（CURRENT_USER_NAME）")
    private String username;

    @Schema(description = "用户姓名")
    private String realName;

    @com.fasterxml.jackson.annotation.JsonAlias("CURRENT_USER_DEPT")
    @Schema(description = "所属部门 ID（CURRENT_USER_DEPT）")
    private Long deptId;

    @com.fasterxml.jackson.annotation.JsonAlias("CURRENT_DEPT_AND_CHILDREN")
    @Schema(description = "本部门及全部下级部门 ID（CURRENT_DEPT_AND_CHILDREN），调用方已算好则直接使用")
    private List<String> deptIds;
}
