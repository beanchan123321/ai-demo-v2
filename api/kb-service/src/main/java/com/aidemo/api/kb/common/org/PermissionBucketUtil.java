package com.aidemo.api.kb.common.org;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Locale;
import java.util.stream.Collectors;

/**
 * 权限桶指纹计算工具：保证不同权限范围的文档绝不合入同一张 LLM Wiki 页。
 */
public final class PermissionBucketUtil {

    private PermissionBucketUtil() {
    }

    public static String computeBucketHash(long tenantId, String orgScope, String aclRoles) {
        String normOrg = normalizeCsv(orgScope, false);
        String normRoles = normalizeCsv(aclRoles, true);
        String raw = tenantId + "|" + normOrg + "|" + normRoles;
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (Exception ex) {
            throw new IllegalStateException("SHA-256 unavailable", ex);
        }
    }

    public static String normalizeCsv(String raw, boolean upper) {
        if (raw == null || raw.isBlank()) {
            return "";
        }
        return Arrays.stream(raw.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .map(s -> upper ? s.toUpperCase(Locale.ROOT) : s)
                .distinct()
                .sorted()
                .collect(Collectors.joining(","));
    }
}
