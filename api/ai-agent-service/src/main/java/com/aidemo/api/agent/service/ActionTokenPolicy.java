package com.aidemo.api.agent.service;

/**
 * 业务动作词的查询策略，全部来自配置（{@code ai-agent.action-uri-tokens}），代码只负责解释。
 *
 * @param term             问句里出现的动作词，如「登录」
 * @param uri              该动作对应的访问路径片段，如 login
 * @param fallbackWhenEmpty 动作过滤命中 0 条时的口径策略；目前支持 ACTIVE_USERS
 *                          （回退到「时间范围内有访问记录的用户」并披露口径差异），
 *                          为空表示不做回退、如实回答没有匹配记录
 * @param disclosure       回退时追加给用户的口径说明；为空则使用通用说明
 */
public record ActionTokenPolicy(String term, String uri, String fallbackWhenEmpty, String disclosure) {

    /** 动作过滤为空时回退到「活跃用户」口径 */
    public static final String FALLBACK_ACTIVE_USERS = "ACTIVE_USERS";

    public boolean fallbackToActiveUsers() {
        return FALLBACK_ACTIVE_USERS.equalsIgnoreCase(fallbackWhenEmpty == null ? "" : fallbackWhenEmpty.trim());
    }
}
