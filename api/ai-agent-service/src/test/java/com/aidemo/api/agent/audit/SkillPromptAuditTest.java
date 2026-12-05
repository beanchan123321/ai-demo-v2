package com.aidemo.api.agent.audit;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * Flyway 提示词文本闸门。
 *
 * <p>背景：B6-7 排查发现，早期迁移脚本用 SQL 字符串转义写提示词，MySQL 把 {@code \a}
 * 解释成 BEL(0x07)、{@code \r} 解释成 CR(0x0D)，连紧随其后的字母一起吞掉，数据库里留下
 * {@code dmin_role_list}、{@code ole:*}、{@code pprovalTicketId} 这类残词。控制字符肉眼不可见，
 * 评审和 Code Review 都拦不住，只能在提交前机械扫描。
 *
 * <p>闸门只描述「迁移脚本不该长什么样」，不含任何业务话术：
 * <ol>
 *   <li>不得出现除 TAB / LF / CR 以外的 C0 控制字符（含注释区）；</li>
 *   <li>可执行 SQL 中不得出现会静默产出非预期控制字符的转义写法。</li>
 * </ol>
 *
 * <p>第 2 条刻意放行 {@code \n}、{@code \t}、{@code \r\n}：这些是写迁移时明确想要的行内换行与缩进，
 * 历史上一直在用，禁掉只会逼出大范围豁免。真正危险的是 {@code \a}、{@code \b}、{@code \0}、
 * {@code \Z}，以及后面不跟 {@code \n} 的裸 {@code \r} —— 它们把「想写换行」变成「写入控制字符并吞掉下一个字母」。
 * 注释区不参与第 2 条判定：注释里本来就允许解释这些坑。
 */
class SkillPromptAuditTest {

    /** 允许出现在脚本里的空白控制字符：TAB / LF / CR。 */
    private static final String ALLOWED_CONTROL = "\t\n\r";

    @Test
    void migrationScriptsContainNoControlCharacters() throws IOException {
        List<String> problems = new ArrayList<>();
        for (Path file : migrationScripts()) {
            String text = Files.readString(file, StandardCharsets.UTF_8);
            for (int i = 0; i < text.length(); i++) {
                char c = text.charAt(i);
                if (c >= 0x20 || ALLOWED_CONTROL.indexOf(c) >= 0) {
                    continue;
                }
                problems.add(describe(file, text, i)
                        + " 出现控制字符 U+" + String.format("%04X", (int) c)
                        + "（多半是 SQL 转义写错，被吞掉的字母需要补回）");
            }
        }
        if (!problems.isEmpty()) {
            fail("Flyway 迁移脚本含控制字符（" + problems.size() + " 处）：\n  " + String.join("\n  ", problems));
        }
    }

    @Test
    void executableSqlContainsNoSilentControlEscapes() throws IOException {
        List<String> problems = new ArrayList<>();
        for (Path file : migrationScripts()) {
            String text = Files.readString(file, StandardCharsets.UTF_8);
            // 用空格遮蔽注释、保留原偏移，这样报错位置仍然能对回源文件的行列。
            char[] masked = maskSqlComments(text);
            String sql = new String(masked);
            for (int i = indexOfSilentEscape(sql, 0); i >= 0; i = indexOfSilentEscape(sql, i + 1)) {
                problems.add(describe(file, text, i)
                        + " 出现转义 \\" + text.charAt(i + 1)
                        + "（MySQL 会把它转成控制字符并吞掉后续字母，请改用真实换行或 CHAR(10)）");
            }
        }
        if (!problems.isEmpty()) {
            fail("Flyway 迁移脚本含会静默吞字的转义（" + problems.size() + " 处）：\n  "
                    + String.join("\n  ", problems));
        }
    }

    @Test
    void gateDetectsCorruptedPrompt() {
        assertTrue(containsControlCharacter("调用 ontology_preview_objects\u0007dmin_role_list"),
                "闸门必须能识别 BEL 这类不可见控制字符");
        assertTrue(indexOfSilentEscape("path \\a dmin", 0) >= 0, "闸门必须能识别 \\a 这类转义写法");
        assertTrue(indexOfSilentEscape("角色\\role:*", 0) >= 0, "裸 \\r 后跟字母必须被拦截");
        assertTrue(indexOfSilentEscape("第一行\\n第二行", 0) < 0, "\\n 是明确想要的换行，不应误报");
        assertTrue(indexOfSilentEscape("缩进\\t文本", 0) < 0, "\\t 是明确想要的制表，不应误报");
        assertTrue(indexOfSilentEscape("行尾\\r\\n下一行", 0) < 0, "\\r\\n 是合法 CRLF，不应误报");
        assertFalse(containsControlCharacter("调用 ontology_list_classes 与 role:*"), "正常文本不应误报");
    }

    @Test
    void commentMaskingKeepsOffsetsAndIgnoresCommentEscapes() {
        String text = "SELECT 1; -- 注释里的 \\a 不算\n/* 块注释 \\r 也不算 */ SELECT '\\n换行';";
        String masked = new String(maskSqlComments(text));

        assertTrue(masked.length() == text.length(), "遮蔽必须保持长度，否则行列号会对不上");
        assertTrue(masked.indexOf("\\a") < 0, "行注释里的转义应被遮蔽");
        assertTrue(masked.indexOf("\\r") < 0, "块注释里的转义应被遮蔽");
        assertTrue(masked.contains("'\\n换行'"), "字符串字面量必须原样保留，否则会漏掉真正的转义");
        assertTrue(indexOfSilentEscape(masked, 0) < 0, "只剩合法 \\n 时不应报告问题");
    }

    private static boolean containsControlCharacter(String text) {
        for (char c : text.toCharArray()) {
            if (c < 0x20 && ALLOWED_CONTROL.indexOf(c) < 0) {
                return true;
            }
        }
        return false;
    }

    /**
     * 找出会静默产出非预期控制字符的转义起点；没有则返回 -1。
     *
     * <p>放行 {@code \n}、{@code \t}、{@code \r\n}、{@code \\}、{@code \'}、{@code \"}。
     */
    private static int indexOfSilentEscape(String sql, int from) {
        for (int i = Math.max(from, 0); i + 1 < sql.length(); i++) {
            if (sql.charAt(i) != '\\') {
                continue;
            }
            char next = sql.charAt(i + 1);
            if (next == 'n' || next == 't') {
                continue;
            }
            if (next == 'r') {
                boolean crlf = isCrlfPair(sql, i);
                if (!crlf) {
                    return i;
                }
                continue;
            }
            if (next == 'a' || next == 'b' || next == '0' || next == 'Z') {
                return i;
            }
        }
        return -1;
    }

    /** {@code \r} 只有成对写成 CRLF 才算合法：{@code \r\n}（两个转义）或后面直接跟真实换行。 */
    private static boolean isCrlfPair(String sql, int backslashAt) {
        if (backslashAt + 2 >= sql.length()) {
            return false;
        }
        char third = sql.charAt(backslashAt + 2);
        if (third == '\n') {
            return true;
        }
        return third == '\\' && backslashAt + 3 < sql.length() && sql.charAt(backslashAt + 3) == 'n';
    }

    /**
     * 把 {@code --} / {@code #} 行注释与 {@code /* *}{@code /} 块注释替换成空格，保留换行与原偏移。
     *
     * <p>字符串字面量（{@code '}、{@code "}）与反引号标识符内的内容原样保留，转义只在里面才有意义。
     */
    private static char[] maskSqlComments(String text) {
        char[] out = text.toCharArray();
        int n = out.length;
        int i = 0;
        while (i < n) {
            char c = out[i];
            if (c == '\'' || c == '"' || c == '`') {
                i = skipQuoted(text, i, c);
                continue;
            }
            if (c == '-' && i + 1 < n && text.charAt(i + 1) == '-') {
                i = blankUntilLineEnd(out, i);
                continue;
            }
            if (c == '#') {
                i = blankUntilLineEnd(out, i);
                continue;
            }
            if (c == '/' && i + 1 < n && text.charAt(i + 1) == '*') {
                int end = text.indexOf("*/", i + 2);
                end = end < 0 ? n : end + 2;
                for (int k = i; k < end; k++) {
                    if (out[k] != '\n' && out[k] != '\r') {
                        out[k] = ' ';
                    }
                }
                i = end;
                continue;
            }
            i++;
        }
        return out;
    }

    private static int skipQuoted(String text, int start, char quote) {
        int i = start + 1;
        int n = text.length();
        while (i < n) {
            char d = text.charAt(i);
            if (quote != '`' && d == '\\') {
                i += 2;
                continue;
            }
            if (d == quote) {
                if (quote != '`' && i + 1 < n && text.charAt(i + 1) == quote) {
                    i += 2;
                    continue;
                }
                return i + 1;
            }
            i++;
        }
        return n;
    }

    private static int blankUntilLineEnd(char[] out, int start) {
        int i = start;
        while (i < out.length && out[i] != '\n') {
            out[i] = ' ';
            i++;
        }
        return i;
    }

    private static String describe(Path file, String text, int offset) {
        return file.getFileName() + ":" + lineOf(text, offset) + ":" + columnOf(text, offset);
    }

    private static List<Path> migrationScripts() throws IOException {
        Path dir = moduleRoot().resolve("src/main/resources/db/migration");
        try (Stream<Path> stream = Files.list(dir)) {
            List<Path> files = stream
                    .filter(p -> p.getFileName().toString().endsWith(".sql"))
                    .sorted()
                    .toList();
            assertTrue(!files.isEmpty(), "未找到迁移脚本：" + dir);
            return files;
        }
    }

    private static int lineOf(String text, int offset) {
        int line = 1;
        for (int i = 0; i < offset && i < text.length(); i++) {
            if (text.charAt(i) == '\n') {
                line++;
            }
        }
        return line;
    }

    private static int columnOf(String text, int offset) {
        int lastBreak = text.lastIndexOf('\n', Math.max(offset - 1, 0));
        return offset - lastBreak;
    }

    private static Path moduleRoot() {
        Path current = Path.of("").toAbsolutePath();
        for (int depth = 0; depth < 6 && current != null; depth++) {
            if (Files.isDirectory(current.resolve("src/main/java"))) {
                return current;
            }
            current = current.getParent();
        }
        throw new IllegalStateException("找不到模块根目录（src/main/java），当前工作目录=" + Path.of("").toAbsolutePath());
    }
}
