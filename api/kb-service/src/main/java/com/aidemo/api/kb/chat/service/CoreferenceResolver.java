package com.aidemo.api.kb.chat.service;

import com.aidemo.api.kb.chat.entity.KbChatMessage;
import com.aidemo.api.kb.ingestion.client.AiGatewayClient;
import com.aidemo.api.kb.ingestion.config.IngestionProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 多轮对话指代消解器：结合最近 3~5 轮会话历史，使用 intent-fast 将含代词/省略的追问改写为独立完整问题。
 * 若检测到用户切换全新独立话题且无指代特征，直接透传原问句，严禁跨话题实体污染（B3-1）。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CoreferenceResolver {

    private static final String BIZ_SCENE = "kb-coreference-resolve";
    private static final Pattern ANAPHORA_PATTERN = Pattern.compile(
            "(?:它|其[中他余]|这[个些里次款种条项位]|那[个些里次款种条项位]|上述|前文|该[制度规范文档设备预案模型]|同样|另外|还有|顺便|怎么办|怎么处理|为什么这样|详细说说|[?？]?呢[?？]?$)");

    private final AiGatewayClient aiGatewayClient;
    private final IngestionProperties properties;

    /** 轻量门控：仅当存在指代/省略追问或与上一轮历史存在核心实词交集时才调用 LLM 改写。 */
    public boolean shouldResolve(List<KbChatMessage> recentMessages, String currentQuery) {
        if (!StringUtils.hasText(currentQuery) || recentMessages == null || recentMessages.isEmpty()) {
            return false;
        }
        String trimmed = currentQuery.trim();
        if (trimmed.length() <= 6 || ANAPHORA_PATTERN.matcher(trimmed).find()) {
            return true;
        }
        Set<String> queryTokens = extractContentTokens(trimmed);
        if (queryTokens.isEmpty()) {
            return true;
        }
        int start = Math.max(0, recentMessages.size() - 2);
        Set<String> prevTokens = new HashSet<>();
        for (int i = start; i < recentMessages.size(); i++) {
            String content = recentMessages.get(i).getContent();
            if (StringUtils.hasText(content)) {
                prevTokens.addAll(extractContentTokens(content));
            }
        }
        for (String t : queryTokens) {
            if (prevTokens.contains(t)) {
                return true;
            }
        }
        return false;
    }

    public String resolve(long tenantId, List<KbChatMessage> recentMessages, String currentQuery) {
        if (!shouldResolve(recentMessages, currentQuery)) {
            return currentQuery;
        }
        StringBuilder history = new StringBuilder();
        int start = Math.max(0, recentMessages.size() - 6); // 最近约 3 轮 (6条)
        for (int i = start; i < recentMessages.size(); i++) {
            KbChatMessage msg = recentMessages.get(i);
            String snippet = msg.getContent() == null ? "" : msg.getContent().trim();
            if (snippet.length() > 300) {
                snippet = snippet.substring(0, 300) + "...";
            }
            history.append(msg.getRole()).append(": ").append(snippet).append("\n");
        }
        String systemPrompt = """
                你是对话指代消解助手。根据历史对话，将用户的最新问题改写为语义完整、无指代歧义的独立检索问句。
                关键约束：当用户切换全新独立话题或最新问题本身已包含完整主语/对象、不依赖上文时，严禁将上轮实体拼入当前问句，必须原样输出当前问句！
                只输出改写后的问题文本，不要任何解释。
                """;
        String userPrompt = "【历史对话】\n" + history + "\n【最新问题】\n" + currentQuery;
        try {
            AiGatewayClient.ChatResult res = aiGatewayClient.chatCompletion(
                    tenantId, BIZ_SCENE, properties.getAiGateway().getIntentFastLogicCode(),
                    systemPrompt, userPrompt, 0.0, null);
            if (res != null && StringUtils.hasText(res.getContent())) {
                return res.getContent().trim();
            }
        } catch (Exception ex) {
            log.warn("多轮指代消解失败，回退原问题: {}", ex.getMessage());
        }
        return currentQuery;
    }

    private static Set<String> extractContentTokens(String text) {
        Set<String> tokens = new HashSet<>();
        String clean = text.toLowerCase(Locale.ROOT)
                .replaceAll("[\\s\\p{Punct}，。！？；：、“”‘’（）【】《》]+", " ")
                .trim();
        for (String part : clean.split("\\s+")) {
            if (part.isEmpty()) {
                continue;
            }
            if (part.matches(".*[a-z0-9].*")) {
                if (part.length() >= 2) {
                    tokens.add(part);
                }
            } else if (part.length() >= 2) {
                for (int i = 0; i <= part.length() - 2; i++) {
                    String bi = part.substring(i, i + 2);
                    if (!isStopBigram(bi)) {
                        tokens.add(bi);
                    }
                }
            }
        }
        return tokens;
    }

    private static boolean isStopBigram(String bi) {
        return "请问".equals(bi) || "如何".equals(bi) || "怎么".equals(bi)
                || "什么".equals(bi) || "多少".equals(bi) || "是否".equals(bi)
                || "可以".equals(bi) || "需要".equals(bi) || "规定".equals(bi);
    }
}
