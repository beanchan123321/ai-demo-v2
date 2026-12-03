package com.aidemo.api.kb.ingestion.parser;

import java.util.Locale;

/**
 * 文档解析上下文，携带租户、文件名、扩展名、标题与路由控制标记。
 */
public record ParseContext(
        long tenantId,
        String filename,
        String extension,
        String docTitle,
        boolean forceExternal
) {
    public static ParseContext of(long tenantId, String filename, String docTitle) {
        return new ParseContext(tenantId, filename, normalizeExtension(filename, null), docTitle, false);
    }

    public static ParseContext of(long tenantId, String filename, String extension, String docTitle, boolean forceExternal) {
        return new ParseContext(tenantId, filename, normalizeExtension(filename, extension), docTitle, forceExternal);
    }

    public static String normalizeExtension(String filename, String explicitExt) {
        if (explicitExt != null && !explicitExt.isBlank()) {
            String trimmed = explicitExt.trim().toLowerCase(Locale.ROOT);
            return trimmed.startsWith(".") ? trimmed.substring(1) : trimmed;
        }
        if (filename == null) {
            return "";
        }
        int dot = filename.lastIndexOf('.');
        if (dot < 0 || dot == filename.length() - 1) {
            return "";
        }
        return filename.substring(dot + 1).trim().toLowerCase(Locale.ROOT);
    }
}
