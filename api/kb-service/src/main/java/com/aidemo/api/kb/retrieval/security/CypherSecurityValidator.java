package com.aidemo.api.kb.retrieval.security;

import com.aidemo.common.exception.BusinessException;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Neo4j Cypher 只读安全校验器：
 * 1. 拦截所有写操作与过程调用关键字（CREATE/DELETE/DETACH/MERGE/SET/REMOVE/DROP/CALL/LOAD CSV/FOREACH）；
 * 2. 强制限制路径深度 <= 2 跳、LIMIT <= 50。
 */
public final class CypherSecurityValidator {

    public static final int MAX_HOPS = 2;
    public static final int MAX_LIMIT = 50;

    private static final Pattern FORBIDDEN_WRITE = Pattern.compile(
            "\\b(CREATE|DELETE|DETACH|MERGE|SET|REMOVE|DROP|CALL|FOREACH|LOAD\\s+CSV)\\b",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern LIMIT_PATTERN = Pattern.compile("\\bLIMIT\\s+(\\d+)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern VAR_HOP_PATTERN = Pattern.compile("\\*\\s*(?:\\d+\\s*\\.\\.\\s*)?(\\d+)");

    private CypherSecurityValidator() {}

    public static void validateReadOnly(String cypher) {
        if (cypher == null || cypher.isBlank()) {
            throw new BusinessException(400, "Cypher 查询不能为空");
        }
        Matcher writeMatcher = FORBIDDEN_WRITE.matcher(cypher);
        if (writeMatcher.find()) {
            throw new BusinessException(403, "禁止在只读图谱检索中执行写操作或过程调用: " + writeMatcher.group(1).toUpperCase(Locale.ROOT));
        }
        Matcher hopMatcher = VAR_HOP_PATTERN.matcher(cypher);
        while (hopMatcher.find()) {
            int hops = Integer.parseInt(hopMatcher.group(1));
            if (hops > MAX_HOPS) {
                throw new BusinessException(400, "图谱检索跳数超过安全上限(" + MAX_HOPS + "): " + hops);
            }
        }
        Matcher limitMatcher = LIMIT_PATTERN.matcher(cypher);
        if (!limitMatcher.find()) {
            throw new BusinessException(400, "图谱检索 Cypher 必须显式指定 LIMIT");
        }
        int limit = Integer.parseInt(limitMatcher.group(1));
        if (limit <= 0 || limit > MAX_LIMIT) {
            throw new BusinessException(400, "图谱检索 LIMIT 必须在 1.." + MAX_LIMIT + " 之间: " + limit);
        }
    }
}
