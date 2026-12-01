package com.aidemo.api.agent.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/**
 * Agent / Skill / Tool / Run 通用请求体 DTO（统一 POST JSON Body）。
 */
public final class AgentDtos {

    private AgentDtos() {
    }

    public record IdReq(@NotNull(message = "id 不能为空") Long id) {}

    public record ToggleReq(@NotNull(message = "id 不能为空") Long id, @NotNull(message = "enabled 不能为空") Boolean enabled) {}

    public record AgentQueryReq(String keyword, String roleType, Boolean enabled) {}

    public record SkillQueryReq(String keyword, String status) {}

    public record SkillMdImportReq(@NotBlank(message = "markdown 不能为空") String markdown) {}

    public record ToolQueryReq(String targetService, String riskLevel, Boolean enabled) {}

    public record RunStreamReq(
            @NotNull(message = "agentId 不能为空") Long agentId,
            @NotBlank(message = "message 不能为空") String message,
            Long kbId
    ) {}

    public record RunApproveReq(
            @NotNull(message = "runId 不能为空") Long runId,
            Long stepId,
            @NotNull(message = "approved 不能为空") Boolean approved,
            String comment
    ) {}

    public record RunQueryReq(Long agentId, String status, Integer pageNum, Integer pageSize) {}

    public record RunStepsReq(@NotNull(message = "runId 不能为空") Long runId) {}

    public record RunCancelReq(@NotNull(message = "runId 不能为空") Long runId) {}
}
