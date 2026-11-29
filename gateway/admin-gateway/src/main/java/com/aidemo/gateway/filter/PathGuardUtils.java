//@AI-GEN:2026-11-29 [NEW] by [GLM] CHB ADV-152 Sonar 存量修复：从 AuthFilter 抽出路径规整防御（多重编码还原 + 可疑路径判定），降低 S1200 类耦合
package com.aidemo.gateway.filter;

import org.springframework.web.util.UriUtils;

import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

/**
 * 路径规整防御工具（等保 2.0 B4-4）：多重编码还原与可疑路径判定。
 * 供 AuthFilter、Sm4DecryptFilter 与路径回归测试共用。
 */
final class PathGuardUtils {

    /** 路径中残留的百分号编码（用于多重编码还原，见 decodePath） */
    private static final Pattern ENCODED_SEQUENCE = Pattern.compile("%[0-9a-fA-F]{2}");

    /** 最大解码轮数：防恶意超长编码链拖垮网关 */
    private static final int MAX_DECODE_ROUNDS = 3;

    private PathGuardUtils() {
    }

    /**
     * 反复解码直到不再含 %XX（最多 MAX_DECODE_ROUNDS 次），用于把 %2e%2e / %252e 这类双重编码还原后再判断。
     * 非法编码抛 IllegalArgumentException，由调用方转 400。
     */
    static String decodePath(String rawPath) {
        if (rawPath == null) {
            return null;
        }
        String current = rawPath;
        for (int i = 0; i < MAX_DECODE_ROUNDS && ENCODED_SEQUENCE.matcher(current).find(); i++) {
            String decoded = UriUtils.decode(current, StandardCharsets.UTF_8);
            if (decoded.equals(current)) {
                break;
            }
            current = decoded;
        }
        return current;
    }

    /**
     * 解码后路径含点段（./ ../）、双斜杠、反斜杠即视为可疑。
     * 这类路径可能骗过白名单 startsWith 前缀匹配后被下游容器 normalize 成受保护路径。
     *
     * <p>两道补充防线：
     * <ul>
     *   <li>Tomcat 参数消除：每个 segment 先按第一个 {@code ';'} 截断再判断，
     *       {@code ..;jsessionid=xxx} 这类「点段+路径参数」不再漏判（Tomcat 会把
     *       {@code ;} 后内容当路径参数消除，规整出 {@code ..} 目录穿越）；</li>
     *   <li>{@code '..'} 前缀段（如 {@code ..;x}、{@code ..foo}）一律判可疑，
     *       覆盖截断前后各种变体。</li>
     * </ul>
     * 保留 {@code //} 与 {@code \\} 检查。
     */
    static boolean isSuspiciousPath(String path) {
        boolean suspicious = false;
        if (path != null) {
            if (path.contains("//") || path.contains("\\")) {
                suspicious = true;
            } else {
                suspicious = hasSuspiciousSegment(path);
            }
        }
        return suspicious;
    }

    /** 逐段判定：点段（含 Tomcat 分号路径参数消除）即可疑 */
    private static boolean hasSuspiciousSegment(String path) {
        for (String segment : path.split("/")) {
            // Tomcat 参数消除：分号后为路径参数（;jsessionid=...），先截断再判定
            int semicolon = segment.indexOf(';');
            String effective;
            if (semicolon >= 0) {
                effective = segment.substring(0, semicolon);
            } else {
                effective = segment;
            }
            if (".".equals(effective) || effective.startsWith("..")) {
                return true;
            }
        }
        return false;
    }
}