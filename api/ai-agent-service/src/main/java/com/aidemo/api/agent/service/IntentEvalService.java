package com.aidemo.api.agent.service;

import com.aidemo.api.agent.config.AiAgentProperties;
import com.aidemo.api.agent.dto.QueryRewriteResult;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/**
 * 意图判定评测：把同一套问句跑过指定模型别名链，输出准确率、混淆矩阵与失败明细。
 *
 * <p>本类只做机械比对（问句 → 判定 → 与期望值比较），问句与期望值全部来自调用方传入的用例；
 * 类里不含任何业务问句，换评测集只改 JSON。
 *
 * <p>判定走线上同一个 {@link AgentQueryRewriteService}，因此评测结果与线上行为同源。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class IntentEvalService {

    /** 单次评测最多用例数，防止一次请求打爆网关配额。 */
    public static final int MAX_CASES = 200;

    private final AgentQueryRewriteService rewriteService;
    private final AiAgentProperties properties;

    public EvalReport run(EvalRequest request, long tenantId) {
        List<EvalCase> cases = request == null || request.cases() == null ? List.of() : request.cases();
        if (cases.isEmpty()) {
            throw new IllegalArgumentException("Intent eval cases must not be empty");
        }
        if (cases.size() > MAX_CASES) {
            throw new IllegalArgumentException("Intent eval cases exceed limit " + MAX_CASES);
        }
        List<String> aliases = resolveAliases(request.modelAliases());

        List<CaseResult> results = new ArrayList<>(cases.size());
        for (EvalCase evalCase : cases) {
            results.add(evaluateOne(evalCase, aliases, tenantId));
        }

        int passed = (int) results.stream().filter(CaseResult::passed).count();
        double accuracy = results.isEmpty() ? 0d : round(passed * 100d / results.size());
        return new EvalReport(aliases, results.size(), passed, accuracy,
                byExpectedIntent(results), confusion(results), failures(results), results);
    }

    private CaseResult evaluateOne(EvalCase evalCase, List<String> aliases, long tenantId) {
        String id = evalCase == null ? "" : nullToEmpty(evalCase.id());
        String question = evalCase == null ? "" : nullToEmpty(evalCase.question());
        List<String> history = evalCase == null || evalCase.history() == null ? List.of() : evalCase.history();

        QueryRewriteResult result;
        try {
            result = rewriteService.rewriteWithAliases(
                    "intent-eval:" + id, history, question, tenantId, "", aliases);
        } catch (RuntimeException ex) {
            log.warn("意图评测用例执行异常: id={}, err={}", id, ex.getMessage());
            return new CaseResult(id, question, normalizeIntent(evalCase == null ? null : evalCase.expectedIntent()),
                    "", 0d, false, List.of(), "", false, List.of("EXCEPTION: " + ex.getMessage()));
        }
        if (result == null) {
            return new CaseResult(id, question, normalizeIntent(evalCase == null ? null : evalCase.expectedIntent()),
                    "", 0d, false, List.of(), "", false, List.of("NULL_RESULT"));
        }

        String expectedIntent = normalizeIntent(evalCase.expectedIntent());
        String actualIntent = result.domainIntent() == null ? "" : result.domainIntent().name();
        List<String> reasons = new ArrayList<>();
        if (!expectedIntent.isEmpty() && !expectedIntent.equals(actualIntent)) {
            reasons.add("INTENT_MISMATCH");
        }
        Boolean expectedAmbiguous = evalCase.expectedAmbiguous();
        if (expectedAmbiguous != null && expectedAmbiguous != result.ambiguous()) {
            reasons.add("AMBIGUOUS_MISMATCH");
        }
        List<String> mustContain = evalCase.expectedRewrittenContains() == null
                ? List.of() : evalCase.expectedRewrittenContains();
        String rewritten = nullToEmpty(result.rewrittenQuery());
        String rewrittenLower = rewritten.toLowerCase(Locale.ROOT);
        for (String token : mustContain) {
            if (token != null && !token.isBlank()
                    && !rewrittenLower.contains(token.trim().toLowerCase(Locale.ROOT))) {
                reasons.add("REWRITE_MISSING:" + token.trim());
            }
        }

        return new CaseResult(id, question, expectedIntent, actualIntent, round(result.confidence()),
                result.ambiguous(), result.candidateOptions() == null ? List.of() : result.candidateOptions(),
                rewritten, reasons.isEmpty(), reasons);
    }

    /** 请求未指定别名时回落到 {@code ai-agent.intent.rewrite-model-aliases}，与线上同一条链。 */
    private List<String> resolveAliases(List<String> requested) {
        List<String> normalized = normalizeAliases(requested);
        return normalized.isEmpty() ? normalizeAliases(properties.resolveRewriteModelAliases()) : normalized;
    }

    private static List<String> normalizeAliases(List<String> aliases) {
        List<String> normalized = new ArrayList<>();
        if (aliases == null) {
            return normalized;
        }
        for (String alias : aliases) {
            if (alias != null && !alias.isBlank()) {
                String trimmed = alias.trim();
                if (!normalized.contains(trimmed)) {
                    normalized.add(trimmed);
                }
            }
        }
        return normalized;
    }

    private static Map<String, Integer> byExpectedIntent(List<CaseResult> results) {
        Map<String, Integer> counts = new TreeMap<>();
        for (CaseResult result : results) {
            counts.merge(result.expectedIntent().isEmpty() ? "(missing)" : result.expectedIntent(), 1, Integer::sum);
        }
        return counts;
    }

    private static List<ConfusionRow> confusion(List<CaseResult> results) {
        Map<String, Integer> matrix = new LinkedHashMap<>();
        for (CaseResult result : results) {
            String key = result.expectedIntent() + " -> " + result.actualIntent();
            matrix.merge(key, 1, Integer::sum);
        }
        List<ConfusionRow> rows = new ArrayList<>(matrix.size());
        matrix.forEach((key, count) -> {
            int arrow = key.indexOf(" -> ");
            rows.add(new ConfusionRow(key.substring(0, arrow), key.substring(arrow + 4), count));
        });
        return rows;
    }

    private static List<CaseResult> failures(List<CaseResult> results) {
        return results.stream().filter(result -> !result.passed()).toList();
    }

    private static String normalizeIntent(String intent) {
        return intent == null ? "" : intent.trim().toUpperCase(Locale.ROOT);
    }

    private static String nullToEmpty(String value) {
        return Objects.requireNonNullElse(value, "");
    }

    private static double round(double value) {
        return Math.round(value * 100d) / 100d;
    }

    /** 单条评测用例。期望字段可选：未声明的维度不参与判定。 */
    public record EvalCase(String id, String question, List<String> history,
                           String expectedIntent, Boolean expectedAmbiguous,
                           List<String> expectedRewrittenContains) {
    }

    /** 评测请求：{@code modelAliases} 为空时回落到服务端配置的别名链。 */
    public record EvalRequest(List<String> modelAliases, List<EvalCase> cases) {
    }

    public record CaseResult(String id, String question, String expectedIntent, String actualIntent,
                             double confidence, boolean ambiguous, List<String> candidates,
                             String rewrittenQuery, boolean passed, List<String> reasons) {
    }

    public record ConfusionRow(String expected, String actual, int count) {
    }

    public record EvalReport(List<String> modelAliases, int total, int passed, double accuracy,
                             Map<String, Integer> byExpectedIntent, List<ConfusionRow> confusion,
                             List<CaseResult> failures, List<CaseResult> cases) {
    }
}
