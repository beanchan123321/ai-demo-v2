package com.aidemo.api.agent.audit;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * 中文字面量审计闸门：main 源码里出现的每一段中文，要么被扫描器自动归类（日志 / 接口文档 / 审计元数据），
 * 要么必须在台账 {@code src/test/resources/agent-audit/chinese-literals.txt} 里登记。
 *
 * <p>台账是「只减不增」的债务清单：
 * <ul>
 *   <li>源码新增中文 → 测试失败，提示文件与行号；</li>
 *   <li>源码删除中文但台账未同步 → 测试失败，要求删除失效条目；</li>
 *   <li>同一条文案多复制一份 → 计数不符，测试失败；</li>
 *   <li>台账把业务话术标成可接受类型 → 归属策略校验失败。</li>
 * </ul>
 *
 * <p>维护方式：确认改动合理后，用 {@code -Dagent.audit.write=true} 重跑本测试重新生成台账，
 * 再人工检查 diff——生成器只按 {@link ChineseLiteralPolicy} 归类，不会替你把债务洗白。
 */
class ChineseLiteralAuditTest {

    private static final String LEDGER = "src/test/resources/agent-audit/chinese-literals.txt";
    private static final String WRITE_FLAG = "agent.audit.write";
    private static final String SEP = "\u0000";

    @Test
    void ledgerMatchesMainSources() throws IOException {
        Path root = moduleRoot();
        ScanResult actual = scanMain(root.resolve("src/main/java"));
        Path ledgerPath = root.resolve(LEDGER);

        if (Boolean.getBoolean(WRITE_FLAG)) {
            writeLedger(ledgerPath, actual);
            System.out.println("[agent-audit] 台账已重写：" + ledgerPath + "，候选字面量 " + actual.entries().size() + " 条");
            return;
        }

        assertTrue(Files.isRegularFile(ledgerPath), "台账缺失：" + ledgerPath);
        Map<String, Entry> ledger = readLedger(ledgerPath);
        List<String> problems = compare(actual, ledger);

        if (!problems.isEmpty()) {
            problems.sort(String::compareTo);
            fail("中文字面量审计未通过（" + problems.size() + " 项）：\n  "
                    + String.join("\n  ", problems)
                    + "\n\n处理方式：把业务话术抽到配置/提示词；确属通用语言形状或存量债务的，"
                    + "确认后运行 mvn test -Dtest=ChineseLiteralAuditTest -Dagent.audit.write=true 重新生成台账并人工复核 diff。\n"
                    + summary(actual, ledger));
        }
    }

    @Test
    void unregisteredBusinessTextFailsGate(@TempDir Path tempDir) throws IOException {
        Path pkg = tempDir.resolve("com/aidemo/api/agent/service");
        Files.createDirectories(pkg);
        Files.writeString(pkg.resolve("NewFeatureService.java"), """
                package com.aidemo.api.agent.service;

                class NewFeatureService {
                    String run() {
                        return "这是一句新的业务提示，还没有登记";
                    }
                }
                """, StandardCharsets.UTF_8);

        List<String> problems = compare(scanMain(tempDir), Map.of());

        assertTrue(problems.stream().anyMatch(p -> p.startsWith("未登记字面量")
                        && p.contains("NewFeatureService.java:")
                        && p.contains("这是一句新的业务提示，还没有登记")),
                "闸门必须报出未登记字面量并带文件:行号，实际：" + problems);
    }

    @Test
    void newBusinessTextIsReported() {
        String source = """
                package demo;

                class DemoService {
                    private static final org.slf4j.Logger log = null;

                    @OperationLog(module = "订单中心", operation = "创建订单")
                    public String run() {
                        log.info("开始处理订单");
                        return "订单创建成功，请稍候查看";
                    }
                }
                """;
        List<ChineseLiteralScanner.Hit> hits = ChineseLiteralScanner.scan(source);

        assertEquals(ChineseLiteralScanner.Category.INTERNAL_LOG, category(hits, "开始处理订单"), "日志内中文应自动放行");
        assertEquals(ChineseLiteralScanner.Category.AUDIT_META, category(hits, "订单中心"), "审计注解内中文应自动放行");
        assertEquals(ChineseLiteralScanner.Category.AUDIT_META, category(hits, "创建订单"), "审计注解内中文应自动放行");
        assertEquals(ChineseLiteralScanner.Category.CANDIDATE, category(hits, "订单创建成功，请稍候查看"),
                "业务话术必须成为候选，不能自动放行");
    }

    @Test
    void swaggerTextIsAutoAllowed() {
        String source = """
                package demo;

                class DemoController {
                    @Operation(summary = "查询订单详情", description = "按订单号查询")
                    public String detail() {
                        return "ok";
                    }
                }
                """;
        List<ChineseLiteralScanner.Hit> hits = ChineseLiteralScanner.scan(source);

        assertEquals(ChineseLiteralScanner.Category.API_DOC, category(hits, "查询订单详情"));
        assertEquals(ChineseLiteralScanner.Category.API_DOC, category(hits, "按订单号查询"));
    }

    @Test
    void policyNeverAcceptsBusinessSentenceAsLanguageShape() {
        ChineseLiteralPolicy.Rule rule = ChineseLiteralPolicy.classify(
                "com/aidemo/api/agent/service/AgentOrchestratorService.java", "订单创建成功，请稍候查看");
        assertEquals(ChineseLiteralPolicy.Kind.DEBT, rule.kind(), "编排层新增业务话术必须记债务，不能混入语言形状");
        assertEquals(ChineseLiteralPolicy.CONSOLIDATE_TARGET, rule.target());
    }

    private static ChineseLiteralScanner.Category category(List<ChineseLiteralScanner.Hit> hits, String literal) {
        return hits.stream()
                .filter(h -> h.literal().equals(literal))
                .map(ChineseLiteralScanner.Hit::category)
                .findFirst()
                .orElseThrow(() -> new AssertionError("未扫描到字面量：" + literal));
    }

    private static List<String> compare(ScanResult actual, Map<String, Entry> ledger) {
        List<String> problems = new ArrayList<>();
        for (Map.Entry<String, Counted> e : actual.entries().entrySet()) {
            Entry registered = ledger.get(e.getKey());
            if (registered == null) {
                problems.add("未登记字面量 " + e.getValue().where() + "  「" + e.getValue().literal() + "」");
                continue;
            }
            if (registered.count() != e.getValue().count()) {
                problems.add("计数不符 " + e.getValue().where() + "  「" + e.getValue().literal()
                        + "」 源码=" + e.getValue().count() + " 台账=" + registered.count());
            }
            ChineseLiteralPolicy.Rule rule = ChineseLiteralPolicy.classify(e.getValue().file(), e.getValue().literal());
            if (!rule.kind().name().equals(registered.kind())) {
                problems.add("归属类型不符 " + e.getValue().where() + "  「" + e.getValue().literal()
                        + "」 策略=" + rule.kind() + " 台账=" + registered.kind());
            }
            if (rule.kind() == ChineseLiteralPolicy.Kind.DEBT
                    && !ChineseLiteralPolicy.CONSOLIDATE_TARGET.equals(registered.target())) {
                problems.add("债务缺少收敛批次 " + e.getValue().where() + "  「" + e.getValue().literal()
                        + "」 target=" + registered.target());
            }
        }
        for (Map.Entry<String, Entry> e : ledger.entrySet()) {
            if (!actual.entries().containsKey(e.getKey())) {
                problems.add("失效台账条目 " + e.getValue().file() + "  「" + e.getValue().literal() + "」（源码已无此字面量，请删除）");
            }
        }
        return problems;
    }

    private static ScanResult scanMain(Path mainDir) throws IOException {
        List<Path> files;
        try (Stream<Path> stream = Files.walk(mainDir)) {
            files = stream.filter(p -> p.toString().endsWith(".java")).sorted().toList();
        }
        Map<String, Counted> entries = new TreeMap<>();
        for (Path file : files) {
            String rel = mainDir.relativize(file).toString().replace('\\', '/');
            String source = Files.readString(file, StandardCharsets.UTF_8);
            for (ChineseLiteralScanner.Hit hit : ChineseLiteralScanner.scan(source)) {
                if (hit.category() != ChineseLiteralScanner.Category.CANDIDATE) {
                    continue;
                }
                String key = rel + SEP + hit.literal();
                Counted current = entries.get(key);
                entries.put(key, current == null
                        ? new Counted(rel, hit.literal(), 1, rel + ":" + hit.line())
                        : current.increment());
            }
        }
        return new ScanResult(entries);
    }

    private static Map<String, Entry> readLedger(Path ledgerPath) throws IOException {
        Map<String, Entry> entries = new LinkedHashMap<>();
        for (String line : Files.readAllLines(ledgerPath, StandardCharsets.UTF_8)) {
            if (line.isBlank() || line.startsWith("#")) {
                continue;
            }
            String[] parts = line.split("\t", 5);
            if (parts.length != 5) {
                throw new IllegalStateException("台账行格式错误（应为 kind/target/count/file/literal）：" + line);
            }
            String literal = unescape(parts[4]);
            Entry entry = new Entry(parts[0], parts[1], Integer.parseInt(parts[2]), parts[3], literal);
            entries.put(parts[3] + SEP + literal, entry);
        }
        return entries;
    }

    private static void writeLedger(Path ledgerPath, ScanResult actual) throws IOException {
        Files.createDirectories(ledgerPath.getParent());
        List<String> lines = new ArrayList<>();
        lines.add("# ai-agent-service 中文字面量台账（机器生成，请勿手改顺序）");
        lines.add("# 格式：kind<TAB>target<TAB>count<TAB>file<TAB>literal");
        lines.add("# LANGUAGE_SHAPE=跨业务通用语言形状；DEBT=已登记业务话术债务（只减不增）；target=- 表示无需收敛");
        lines.add("# 重生成：mvn -pl api/ai-agent-service test -Dtest=ChineseLiteralAuditTest -Dagent.audit.write=true");
        for (Counted counted : actual.entries().values()) {
            ChineseLiteralPolicy.Rule rule = ChineseLiteralPolicy.classify(counted.file(), counted.literal());
            lines.add(String.join("\t",
                    rule.kind().name(),
                    rule.target(),
                    String.valueOf(counted.count()),
                    counted.file(),
                    escape(counted.literal())));
        }
        Files.write(ledgerPath, lines, StandardCharsets.UTF_8);
    }

    private static String summary(ScanResult actual, Map<String, Entry> ledger) {
        Map<String, Integer> debtByFile = new TreeMap<>();
        for (Entry e : ledger.values()) {
            if (ChineseLiteralPolicy.Kind.DEBT.name().equals(e.kind())) {
                debtByFile.merge(e.file(), e.count(), Integer::sum);
            }
        }
        StringBuilder sb = new StringBuilder("当前台账：候选 ").append(actual.entries().size()).append(" 条；债务分布：\n");
        debtByFile.forEach((file, count) -> sb.append("  ").append(file).append(" = ").append(count).append('\n'));
        return sb.toString();
    }

    private static String escape(String literal) {
        StringBuilder sb = new StringBuilder(literal.length() + 8);
        for (char c : literal.toCharArray()) {
            switch (c) {
                case '\\' -> sb.append("\\\\");
                case '\t' -> sb.append("\\t");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                default -> sb.append(c);
            }
        }
        return sb.toString();
    }

    private static String unescape(String text) {
        StringBuilder sb = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c != '\\' || i + 1 >= text.length()) {
                sb.append(c);
                continue;
            }
            char next = text.charAt(++i);
            switch (next) {
                case '\\' -> sb.append('\\');
                case 't' -> sb.append('\t');
                case 'n' -> sb.append('\n');
                case 'r' -> sb.append('\r');
                default -> sb.append('\\').append(next);
            }
        }
        return sb.toString();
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

    private record ScanResult(Map<String, Counted> entries) {
    }

    private record Counted(String file, String literal, int count, String where) {
        Counted increment() {
            return new Counted(file, literal, count + 1, where);
        }
    }

    private record Entry(String kind, String target, int count, String file, String literal) {
    }
}
