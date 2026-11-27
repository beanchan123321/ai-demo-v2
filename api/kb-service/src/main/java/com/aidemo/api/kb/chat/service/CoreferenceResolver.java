package com.aidemo.api.kb.chat.service;

import com.aidemo.api.kb.chat.entity.KbChatMessage;
import com.aidemo.api.kb.ingestion.client.AiGatewayClient;
import com.aidemo.api.kb.ingestion.config.IngestionProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.List;

/**
 * 多轮对话指代消解器：结合最近 3~5 轮会话历史，使用 intent-fast 将含代词/省略的追问改写为独立完整问题。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CoreferenceResolver {

    private static final String BIZ_SCENE = "kb-coreference-resolve";

    private final AiGatewayClient aiGatewayClient;
    private final IngestionProperties properties;

    public String resolve(long tenantId, List<KbChatMessage> recentMessages, String currentQuery) {
        if (!StringUtils.hasText(currentQuery) || recentMessages == null || recentMessages.isEmpty()) {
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
                如果最新问题本身已经完整、不依赖上文，请原样输出；只输出改写后的问题文本，不要任何解释。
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
}
