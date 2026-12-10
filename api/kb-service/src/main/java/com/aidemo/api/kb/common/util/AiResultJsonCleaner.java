package com.aidemo.api.kb.common.util;

/**
 * 本地/云端 LLM 结构化 JSON 输出清洗器（B6-2）：
 * 1. 剥离 Markdown 代码块围栏（```json ... ```）；
 * 2. 剥离 JSON 前后缀解释性文字，精确提取最外层 {...} 或 [...]；
 * 3. 修复小模型常见的尾随逗号（,} / ,]），降低解析降级率。
 */
public final class AiResultJsonCleaner {

    private AiResultJsonCleaner() {}

    public static String clean(String raw) {
        if (raw == null) {
            return "";
        }
        String s = raw.trim();
        if (s.startsWith("```")) {
            int firstNl = s.indexOf('\n');
            if (firstNl > 0) {
                s = s.substring(firstNl + 1);
            }
            if (s.endsWith("```")) {
                s = s.substring(0, s.length() - 3);
            }
            s = s.trim();
        }
        String extracted = extractOutermostJson(s);
        return stripTrailingCommas(extracted).trim();
    }

    private static String extractOutermostJson(String s) {
        int objStart = s.indexOf('{');
        int arrStart = s.indexOf('[');
        int start;
        char openCh;
        char closeCh;
        if (objStart >= 0 && (arrStart < 0 || objStart < arrStart)) {
            start = objStart;
            openCh = '{';
            closeCh = '}';
        } else if (arrStart >= 0) {
            start = arrStart;
            openCh = '[';
            closeCh = ']';
        } else {
            return s;
        }

        int depth = 0;
        boolean inString = false;
        boolean escaped = false;
        for (int i = start; i < s.length(); i++) {
            char c = s.charAt(i);
            if (escaped) {
                escaped = false;
                continue;
            }
            if (c == '\\' && inString) {
                escaped = true;
                continue;
            }
            if (c == '"') {
                inString = !inString;
                continue;
            }
            if (inString) {
                continue;
            }
            if (c == openCh) {
                depth++;
            } else if (c == closeCh) {
                depth--;
                if (depth == 0) {
                    return s.substring(start, i + 1);
                }
            }
        }
        int lastClose = s.lastIndexOf(closeCh);
        return lastClose > start ? s.substring(start, lastClose + 1) : s.substring(start);
    }

    private static String stripTrailingCommas(String s) {
        StringBuilder sb = new StringBuilder(s.length());
        boolean inString = false;
        boolean escaped = false;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (escaped) {
                sb.append(c);
                escaped = false;
                continue;
            }
            if (c == '\\' && inString) {
                sb.append(c);
                escaped = true;
                continue;
            }
            if (c == '"') {
                inString = !inString;
                sb.append(c);
                continue;
            }
            if (!inString && c == ',') {
                int j = i + 1;
                while (j < s.length() && Character.isWhitespace(s.charAt(j))) {
                    j++;
                }
                if (j < s.length() && (s.charAt(j) == '}' || s.charAt(j) == ']')) {
                    continue;
                }
            }
            sb.append(c);
        }
        return sb.toString();
    }
}
