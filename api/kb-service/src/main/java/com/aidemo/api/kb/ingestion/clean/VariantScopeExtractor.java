package com.aidemo.api.kb.ingestion.clean;

import com.aidemo.api.kb.base.entity.KbDocument;
import org.springframework.util.StringUtils;

import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 同族多变体 (topic_key, scope_key) 自动提取器（B1-7）：
 * 三层优先级：1) 显式元数据/本体标签；2) 近重复/同库标题交差集拆分；3) 首段或元信息表“适用范围/型号/级别”规则提取。
 */
public final class VariantScopeExtractor {

    private static final Pattern SCOPE_RULE_PATTERN = Pattern.compile(
            "(?:适用范围|适用型号|响应级别|适用对象|适用版本|适用区域|设备型号)[：:\\s]+([^\\n|；;。]{1,40})");
    private static final Pattern LEVEL_PREFIX_PATTERN = Pattern.compile(
            "^([一二三四五六七八九十]+级|[A-Za-z0-9]+[-_][A-Za-z0-9_-]+|[A-Za-z]{2,}\\d{2,}[A-Za-z0-9-]*|V\\d+(?:\\.\\d+)*)(?:\\s*[-—:：]\\s*|\\s*)(.+)$");

    private VariantScopeExtractor() {}

    public record TopicScope(String topicKey, String scopeKey) {}

    public record TitleSplit(String topicKey, String scopeA, String scopeB) {}

    public static TopicScope extract(KbDocument doc, String bodyText) {
        String explicitTopic = doc != null && StringUtils.hasText(doc.getTopicKey())
                ? doc.getTopicKey().trim() : "";
        String explicitScope = doc != null && StringUtils.hasText(doc.getScopeKey())
                ? doc.getScopeKey().trim() : "";

        String title = doc != null && StringUtils.hasText(doc.getTitle()) ? doc.getTitle().trim() : "";
        String bizEntity = doc != null && StringUtils.hasText(doc.getBizEntity()) ? doc.getBizEntity().trim() : "";

        String topic = StringUtils.hasText(explicitTopic) ? explicitTopic : bizEntity;
        String scope = explicitScope;

        if (!StringUtils.hasText(scope) && StringUtils.hasText(title)) {
            Matcher m = LEVEL_PREFIX_PATTERN.matcher(title);
            if (m.matches() && m.group(2).trim().length() >= 3) {
                scope = m.group(1).trim();
                if (!StringUtils.hasText(topic)) {
                    topic = m.group(2).trim();
                }
            }
        }
        if (!StringUtils.hasText(scope) && StringUtils.hasText(bodyText)) {
            String head = bodyText.length() > 600 ? bodyText.substring(0, 600) : bodyText;
            Matcher m = SCOPE_RULE_PATTERN.matcher(head);
            if (m.find()) {
                scope = m.group(1).trim();
            }
        }
        if (!StringUtils.hasText(topic) && StringUtils.hasText(title)) {
            topic = title;
        }
        return new TopicScope(topic, scope);
    }

    /**
     * 标题交/差集自动拆分（如“一级网络安全预案” vs “二级网络安全预案” -> topicKey=网络安全预案, scopeA=一级, scopeB=二级）。
     */
    private static final Pattern FILE_EXT_PATTERN = Pattern.compile(
            "\\.(?:txt|md|markdown|docx?|xlsx?|pptx?|pdf|csv|json|png|jpe?g|webp)$",
            Pattern.CASE_INSENSITIVE);
    private static final java.util.Set<String> DUPLICATE_MARKER_DIFFS = java.util.Set.of(
            "副本", "备份", "copy", "bak", "backup", "新建", "最终", "final", "1", "2", "(1)", "（1）"
    );

    public static Optional<TitleSplit> splitTitlePair(String titleA, String titleB) {
        if (!StringUtils.hasText(titleA) || !StringUtils.hasText(titleB)) {
            return Optional.empty();
        }
        String a = FILE_EXT_PATTERN.matcher(titleA.trim()).replaceFirst("").trim();
        String b = FILE_EXT_PATTERN.matcher(titleB.trim()).replaceFirst("").trim();
        if (a.isEmpty() || b.isEmpty() || a.equalsIgnoreCase(b)) {
            return Optional.empty();
        }
        Matcher mA = LEVEL_PREFIX_PATTERN.matcher(a);
        Matcher mB = LEVEL_PREFIX_PATTERN.matcher(b);
        if (mA.matches() && mB.matches()) {
            String scopeA = mA.group(1).trim();
            String topicA = mA.group(2).trim();
            String scopeB = mB.group(1).trim();
            String topicB = mB.group(2).trim();
            if (topicA.length() >= 3 && topicA.equalsIgnoreCase(topicB) && !scopeA.equalsIgnoreCase(scopeB)) {
                return Optional.of(new TitleSplit(topicA, scopeA, scopeB));
            }
        }
        int prefixLen = commonPrefixLen(a, b);
        int suffixLen = commonSuffixLen(a.substring(prefixLen), b.substring(prefixLen));

        String diffA = a.substring(prefixLen, a.length() - suffixLen).trim();
        String diffB = b.substring(prefixLen, b.length() - suffixLen).trim();
        String common = (a.substring(0, prefixLen) + a.substring(a.length() - suffixLen))
                .replaceAll("^[\\s\\-—:：]+|[\\s\\-—:：]+$", "")
                .trim();

        if (isCopyMarker(diffA) || isCopyMarker(diffB)) {
            return Optional.empty();
        }
        if (common.length() >= 3 && !diffA.isEmpty() && !diffB.isEmpty() && !diffA.equalsIgnoreCase(diffB)) {
            return Optional.of(new TitleSplit(common, diffA, diffB));
        }
        return Optional.empty();
    }

    private static boolean isCopyMarker(String diff) {
        if (!StringUtils.hasText(diff)) {
            return true;
        }
        String norm = diff.replaceAll("[\\s\\-—_（）()]+", "").toLowerCase(java.util.Locale.ROOT);
        return DUPLICATE_MARKER_DIFFS.contains(norm);
    }

    private static int commonPrefixLen(String a, String b) {
        int max = Math.min(a.length(), b.length());
        int i = 0;
        while (i < max && a.charAt(i) == b.charAt(i)) {
            i++;
        }
        return i;
    }

    private static int commonSuffixLen(String a, String b) {
        int max = Math.min(a.length(), b.length());
        int i = 0;
        while (i < max && a.charAt(a.length() - 1 - i) == b.charAt(b.length() - 1 - i)) {
            i++;
        }
        return i;
    }
}
