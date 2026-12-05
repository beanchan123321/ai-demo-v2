package com.aidemo.api.agent.audit;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 中文字面量扫描器：把 Java 源码里的中文串按「归属」分类，供审计测试比对台账。
 *
 * <p>只做机械识别，不做业务判断：
 * <ul>
 *   <li>{@link Category#INTERNAL_LOG} —— 位于 {@code log.info/warn/error/...} 调用内，属内部日志；</li>
 *   <li>{@link Category#API_DOC} —— 位于 Swagger 注解内，属接口文档元数据；</li>
 *   <li>{@link Category#AUDIT_META} —— 位于 {@code @OperationLog} 等审计注解内，属治理元数据；</li>
 *   <li>{@link Category#CANDIDATE} —— 其余，必须能在台账里找到归属。</li>
 * </ul>
 *
 * <p>实现要点：先把注释与字符串内容遮成空格得到 mask，再在 mask 上找日志/注解区间
 * （这样字符串里的括号不会干扰括号配对），最后用原始偏移判定每个字面量的归属。
 */
public final class ChineseLiteralScanner {

    public enum Category { INTERNAL_LOG, API_DOC, AUDIT_META, CANDIDATE }

    public record Hit(int line, String literal, Category category) {
    }

    private static final Pattern CJK = Pattern.compile("[\\u4e00-\\u9fff]");
    private static final Pattern LOG_CALL =
            Pattern.compile("\\blog\\.(trace|debug|info|warn|error)\\s*\\(");
    private static final Pattern DOC_ANNOTATION = Pattern.compile(
            "@(Operation|Schema|ArraySchema|Parameter|Tag|ApiResponse|ApiResponses|Hidden|Deprecated)\\b[^(]*\\(");
    private static final Pattern AUDIT_ANNOTATION = Pattern.compile(
            "@(OperationLog|AuditLog|LogRecord|SysLog)\\b[^(]*\\(");

    private ChineseLiteralScanner() {
    }

    public static List<Hit> scan(String source) {
        char[] mask = source.toCharArray();
        List<Raw> raws = new ArrayList<>();
        blankCommentsAndStringBodies(source, mask, raws);

        String masked = new String(mask);
        List<int[]> logRegions = regions(masked, LOG_CALL);
        List<int[]> docRegions = regions(masked, DOC_ANNOTATION);
        List<int[]> auditRegions = regions(masked, AUDIT_ANNOTATION);

        List<Hit> hits = new ArrayList<>();
        for (Raw raw : raws) {
            Category category = Category.CANDIDATE;
            if (inside(logRegions, raw.start())) {
                category = Category.INTERNAL_LOG;
            } else if (inside(docRegions, raw.start())) {
                category = Category.API_DOC;
            } else if (inside(auditRegions, raw.start())) {
                category = Category.AUDIT_META;
            }
            hits.add(new Hit(lineOf(source, raw.start()), raw.literal(), category));
        }
        hits.sort(Comparator.comparingInt(Hit::line));
        return hits;
    }

    private static void blankCommentsAndStringBodies(String src, char[] mask, List<Raw> raws) {
        int n = src.length();
        int i = 0;
        while (i < n) {
            char c = src.charAt(i);
            if (c == '/' && i + 1 < n && src.charAt(i + 1) == '/') {
                while (i < n && src.charAt(i) != '\n') {
                    mask[i] = ' ';
                    i++;
                }
                continue;
            }
            if (c == '/' && i + 1 < n && src.charAt(i + 1) == '*') {
                mask[i] = ' ';
                mask[i + 1] = ' ';
                i += 2;
                while (i < n - 1 && !(src.charAt(i) == '*' && src.charAt(i + 1) == '/')) {
                    if (src.charAt(i) != '\n') {
                        mask[i] = ' ';
                    }
                    i++;
                }
                if (i < n - 1) {
                    mask[i] = ' ';
                    mask[i + 1] = ' ';
                    i += 2;
                }
                continue;
            }
            if (c == '"' && i + 2 < n && src.charAt(i + 1) == '"' && src.charAt(i + 2) == '"') {
                int bodyStart = i + 3;
                i = bodyStart;
                while (i < n - 2 && !(src.charAt(i) == '"' && src.charAt(i + 1) == '"' && src.charAt(i + 2) == '"')) {
                    if (src.charAt(i) != '\n') {
                        mask[i] = ' ';
                    }
                    i++;
                }
                collect(src, bodyStart, i, raws);
                i += 3;
                continue;
            }
            if (c == '"') {
                int bodyStart = i + 1;
                i = bodyStart;
                while (i < n) {
                    char d = src.charAt(i);
                    if (d == '\\') {
                        mask[i] = ' ';
                        if (i + 1 < n) {
                            mask[i + 1] = ' ';
                        }
                        i += 2;
                        continue;
                    }
                    if (d == '"') {
                        break;
                    }
                    if (d != '\n') {
                        mask[i] = ' ';
                    }
                    i++;
                }
                collect(src, bodyStart, Math.min(i, n), raws);
                i++;
                continue;
            }
            if (c == '\'') {
                i++;
                while (i < n && src.charAt(i) != '\'') {
                    if (src.charAt(i) == '\\') {
                        i++;
                    }
                    i++;
                }
                i++;
                continue;
            }
            i++;
        }
    }

    private static void collect(String src, int start, int end, List<Raw> raws) {
        if (end <= start) {
            return;
        }
        String literal = src.substring(start, end);
        if (CJK.matcher(literal).find()) {
            raws.add(new Raw(start, literal));
        }
    }

    private static List<int[]> regions(String masked, Pattern pattern) {
        List<int[]> result = new ArrayList<>();
        Matcher matcher = pattern.matcher(masked);
        while (matcher.find()) {
            int open = matcher.end() - 1;
            int close = matchingParen(masked, open);
            result.add(new int[]{matcher.start(), close < 0 ? masked.length() : close});
        }
        return result;
    }

    private static int matchingParen(String masked, int open) {
        int depth = 0;
        for (int i = open; i < masked.length(); i++) {
            char c = masked.charAt(i);
            if (c == '(') {
                depth++;
            } else if (c == ')') {
                depth--;
                if (depth == 0) {
                    return i;
                }
            }
        }
        return -1;
    }

    private static boolean inside(List<int[]> regions, int offset) {
        for (int[] region : regions) {
            if (offset >= region[0] && offset <= region[1]) {
                return true;
            }
        }
        return false;
    }

    private static int lineOf(String source, int offset) {
        int line = 1;
        for (int i = 0; i < offset && i < source.length(); i++) {
            if (source.charAt(i) == '\n') {
                line++;
            }
        }
        return line;
    }

    private record Raw(int start, String literal) {
    }
}
