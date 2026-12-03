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

    public record ToolSaveReq(
            Long id,
            @NotBlank(message = "工具编码不能为空") String code,
            @NotBlank(message = "工具名称不能为空") String name,
            @NotBlank(message = "工具描述不能为空") String description,
            @NotBlank(message = "目标服务不能为空") String targetService,
            @NotBlank(message = "请求方法不能为空") String httpMethod,
            @NotBlank(message = "接口路径不能为空") String endpointPath,
            String inputSchemaJson,
            String riskLevel,
            String requiredPerm,
            String ontologyClassCode,
            Boolean enabled
    ) {}

    public record RunStreamReq(
            @NotNull(message = "agentId 不能为空") Long agentId,
            @NotBlank(message = "message 不能为空") String message,
            Long kbId,
            String sessionId
    ) {
        public RunStreamReq(Long agentId, String message, Long kbId) {
            this(agentId, message, kbId, null);
        }
    }

    public enum ResponseType {
        ANSWER,
        CLARIFY,
        CONFIRM_REQUIRED
    }

    public record ClarifyOption(
            String id,
            String label,
            String actionCode,
            String targetAgent,
            java.util.Map<String, Object> slots
    ) {
        public static ClarifyOption other() {
            return new ClarifyOption("OTHER", "其他（我来补充说明）", null, null, null);
        }
    }

    public record ActionPayload(
            java.util.List<ClarifyOption> options,
            String actionCode,
            String actionName,
            String target,
            java.util.Map<String, Object> params,
            String impact
    ) {
        public static ActionPayload clarify(java.util.List<ClarifyOption> options) {
            return new ActionPayload(options, null, null, null, null, null);
        }

        public static ActionPayload confirmRequired(String actionCode, String actionName, String target,
                                                    java.util.Map<String, Object> params, String impact) {
            return new ActionPayload(null, actionCode, actionName, target, params, impact);
        }
    }

    public record ChatTurnResponse(
            Long runId,
            String status,
            String answer,
            ResponseType responseType,
            ActionPayload actionPayload
    ) {
        public ChatTurnResponse {
            if (responseType == null) {
                responseType = ResponseType.ANSWER;
            }
        }
    }

    public record RunApproveReq(
            @NotNull(message = "runId 不能为空") Long runId,
            Long stepId,
            @NotNull(message = "approved 不能为空") Boolean approved,
            String comment
    ) {}

    public record RunQueryReq(Long agentId, String status, Integer pageNum, Integer pageSize) {}

    public record RunStepsReq(@NotNull(message = "runId 不能为空") Long runId) {}

    public record RunCancelReq(@NotNull(message = "runId 不能为空") Long runId) {}

    public record DispatchActionReq(
            @NotBlank(message = "targetType 不能为空") String targetType,
            @NotBlank(message = "targetCode 不能为空") String targetCode,
            java.util.Map<String, Object> params
    ) {}
}
