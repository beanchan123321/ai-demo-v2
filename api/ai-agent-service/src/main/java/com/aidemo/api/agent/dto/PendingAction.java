package com.aidemo.api.agent.dto;

import java.util.List;
import java.util.Map;

/**
 * 跨轮次挂起动作模型（存储于 Redis chat:pending:{sessionId}，TTL 5 分钟）。
 */
public record PendingAction(
        Type type,
        String targetAgent,
        String actionCode,
        String actionName,
        String target,
        Map<String, Object> slots,
        List<ClarifyCandidate> candidates,
        String summary,
        String impact,
        long createdAt
) {
    public enum Type {
        CLARIFY,
        CONFIRM
    }

    public record ClarifyCandidate(
            String id,
            String label,
            String actionCode,
            String targetAgent,
            Map<String, Object> slots
    ) {}
}
