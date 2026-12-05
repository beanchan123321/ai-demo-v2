package com.aidemo.api.agent.controller;

import com.aidemo.api.agent.config.AiAgentProperties;
import com.aidemo.api.agent.config.AiAgentProperties.ErrorMessages;
import com.aidemo.api.agent.service.AgentErrorMessages;
import com.aidemo.api.agent.service.IntentEvalService;
import com.aidemo.common.auth.InternalAuthToken;
import com.aidemo.common.result.Result;
import com.aidemo.common.util.ServletRequestUtil;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 意图判定评测端点（内部）：供 {@code quality/agent-intent-eval} 用同一套用例比较不同模型别名。
 *
 * <p>用例由调用方传入，服务端不含业务问句；鉴权与其它内部端点一致（{@code X-Internal-Token}）。
 */
@RestController
@RequestMapping("/internal/agent/intent-eval")
@RequiredArgsConstructor
public class InternalIntentEvalController {

    private final IntentEvalService intentEvalService;
    private final AiAgentProperties properties;
    private final AgentErrorMessages errors;

    @PostMapping("/run")
    public Result<IntentEvalService.EvalReport> run(HttpServletRequest request,
                                                    @RequestBody IntentEvalService.EvalRequest body) {
        if (!InternalAuthToken.isExplicitlyDisabled()
                && !InternalAuthToken.matches(request.getHeader("X-Internal-Token"))) {
            throw errors.error(403, ErrorMessages.INVALID_INTERNAL_TOKEN);
        }
        long tenantId = ServletRequestUtil.getTrustedTenantId(request, properties.getDefaultTenantId());
        return Result.success(intentEvalService.run(body, tenantId));
    }
}
