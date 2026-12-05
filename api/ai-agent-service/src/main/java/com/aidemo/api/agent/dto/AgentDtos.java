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
            /** 请求体模板（JSON，支持 {{name}} / {{params}} / {{rest}} 占位符）；为空时透传剩余入参。 */
            String requestBodyTemplate,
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
        /** 澄清兜底项：id 是引擎协议常量，label 由配置下发。 */
        public static ClarifyOption other(String label) {
            return new ClarifyOption("OTHER", label, null, null, null);
        }
    }

    public record ActionPayload(
            java.util.List<ClarifyOption> options,
            String actionCode,
            String actionName,
            String target,
            java.util.Map<String, Object> params,
            String impact,
            String confirmReplyToken,
            String cancelReplyToken,
            String confirmButtonLabel,
            String cancelButtonLabel
    ) {
        public static ActionPayload clarify(java.util.List<ClarifyOption> options) {
            return new ActionPayload(options, null, null, null, null, null, null, null, null, null);
        }

        /**
         * 高危动作二次确认卡片。
         *
         * <p>按钮文案与回传 token 一并下发：前端不再持有第二份中文副本，
         * 改配置即可让「按钮上写的词」和「后端能识别的词」保持一致。
         */
        public static ActionPayload confirmRequired(String actionCode, String actionName, String target,
                                                    java.util.Map<String, Object> params, String impact,
                                                    String confirmReplyToken, String cancelReplyToken,
                                                    String confirmButtonLabel, String cancelButtonLabel) {
            return new ActionPayload(null, actionCode, actionName, target, params, impact,
                    confirmReplyToken, cancelReplyToken, confirmButtonLabel, cancelButtonLabel);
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
