package com.aidemo.api.warehouse.semantic.metadata.service;

import com.aidemo.common.exception.BusinessException;

import java.util.Map;
import java.util.Set;

/**
 * 语义模型/指标轻量审批流状态机：
 * {@code DRAFT -> PENDING_APPROVAL -> PUBLISHED / REJECTED / OFFLINE}。
 */
public final class SemanticApprovalStatus {

    public static final String DRAFT = "DRAFT";
    public static final String PENDING_APPROVAL = "PENDING_APPROVAL";
    public static final String PUBLISHED = "PUBLISHED";
    public static final String REJECTED = "REJECTED";
    public static final String OFFLINE = "OFFLINE";

    private static final Map<String, Set<String>> ALLOWED_TRANSITIONS = Map.of(
            DRAFT, Set.of(PENDING_APPROVAL),
            PENDING_APPROVAL, Set.of(PUBLISHED, REJECTED, DRAFT),
            REJECTED, Set.of(DRAFT, PENDING_APPROVAL),
            PUBLISHED, Set.of(OFFLINE, DRAFT),
            OFFLINE, Set.of(DRAFT, PENDING_APPROVAL)
    );

    private SemanticApprovalStatus() {
    }

    /**
     * 校验状态流转是否合法；非法则抛出 400 BusinessException。
     */
    public static void assertTransitionAllowed(String current, String target) {
        String from = (current == null || current.isBlank()) ? DRAFT : current.trim().toUpperCase();
        String to = target == null ? "" : target.trim().toUpperCase();
        Set<String> allowed = ALLOWED_TRANSITIONS.get(from);
        if (allowed == null || !allowed.contains(to)) {
            throw new BusinessException(400, "非法审批状态流转: " + from + " -> " + to);
        }
    }
}
