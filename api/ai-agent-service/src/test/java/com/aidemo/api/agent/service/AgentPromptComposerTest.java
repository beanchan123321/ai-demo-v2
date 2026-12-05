package com.aidemo.api.agent.service;

import com.aidemo.api.agent.config.AiAgentProperties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 提示词片段组装：规则正文一份，追加与否由「实际可用工具」决定。
 */
class AgentPromptComposerTest {

    private static final String BASE = "You are a specialist.";
    private static final String FRAGMENT = "When unsure, list classes first.";

    private AgentPromptComposer composer(AiAgentProperties.PromptFragment fragment) {
        AiAgentProperties properties = new AiAgentProperties();
        properties.setPromptFragments(Map.of("sample", fragment));
        return new AgentPromptComposer(properties);
    }

    private AiAgentProperties.PromptFragment fragment(String text, String... whenTools) {
        AiAgentProperties.PromptFragment fragment = new AiAgentProperties.PromptFragment();
        fragment.setText(text);
        fragment.setWhenTools(List.of(whenTools));
        return fragment;
    }

    @Test
    @DisplayName("绑定了 when-tools 全部工具时追加片段")
    void appendsWhenAllRequiredToolsAvailable() {
        String composed = composer(fragment(FRAGMENT, "tool_a", "tool_b"))
                .appendFragments(BASE, List.of("tool_a", "tool_b", "tool_c"));

        assertEquals(BASE + "\n\n" + FRAGMENT, composed);
    }

    @Test
    @DisplayName("缺少任一 when-tools 工具时不追加")
    void skipsWhenAnyRequiredToolMissing() {
        String composed = composer(fragment(FRAGMENT, "tool_a", "tool_b"))
                .appendFragments(BASE, List.of("tool_a"));

        assertEquals(BASE, composed);
    }

    @Test
    @DisplayName("when-tools 留空表示无条件追加")
    void emptyWhenToolsAlwaysAppends() {
        String composed = composer(fragment(FRAGMENT)).appendFragments(BASE, List.of());

        assertTrue(composed.contains(FRAGMENT));
    }

    @Test
    @DisplayName("提示词里已含同一片段时不再追加，避免配置化与存量数据清理之间出现重复")
    void doesNotDuplicateExistingFragment() {
        String already = BASE + "\n\n" + FRAGMENT;

        String composed = composer(fragment(FRAGMENT, "tool_a"))
                .appendFragments(already, List.of("tool_a"));

        assertEquals(already, composed);
        assertEquals(1, countOccurrences(composed, FRAGMENT));
    }

    @Test
    @DisplayName("未配置片段或片段正文为空时原样返回")
    void returnsBaseWhenNothingConfigured() {
        AiAgentProperties empty = new AiAgentProperties();
        assertEquals(BASE, new AgentPromptComposer(empty).appendFragments(BASE, List.of("tool_a")));

        String composed = composer(fragment("   ", "tool_a")).appendFragments(BASE, List.of("tool_a"));
        assertEquals(BASE, composed);
    }

    @Test
    @DisplayName("空基础提示词也能安全追加，且去掉尾部多余空行")
    void handlesBlankBasePrompt() {
        String composed = composer(fragment(FRAGMENT, "tool_a"))
                .appendFragments(null, List.of("tool_a"));
        assertEquals(FRAGMENT, composed);

        String trimmed = composer(fragment(FRAGMENT, "tool_a"))
                .appendFragments("Base\n\n", List.of("tool_a"));
        assertEquals("Base\n\n" + FRAGMENT, trimmed);
    }

    private int countOccurrences(String text, String needle) {
        int count = 0;
        int index = text.indexOf(needle);
        while (index >= 0) {
            count++;
            index = text.indexOf(needle, index + needle.length());
        }
        return count;
    }
}
