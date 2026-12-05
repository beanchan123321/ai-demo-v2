package com.aidemo.api.agent.service;

import com.aidemo.api.agent.config.AiAgentProperties;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 系统提示组装器：把「按能力追加的通用规则」从各条提示词里抽出来，统一在运行时拼装。
 *
 * <p>规则正文与追加条件都来自 {@code ai-agent.prompt-fragments.*} 配置：
 * <ul>
 *   <li>{@code text} 是规则正文；</li>
 *   <li>{@code when-tools} 是追加条件，只有实际可用工具包含其中全部编码时才追加。</li>
 * </ul>
 *
 * <p>三个刻意的行为约定：
 * <ol>
 *   <li><b>按可用工具判断，不按 Agent 编码判断</b>：换一个专家承接同一能力、或新增一个专家，
 *       只要绑定事实一致，规则自动生效，不需要改代码或再补一条提示词。</li>
 *   <li><b>已在正文中则不重复追加</b>：库里存量提示词若已带同一条规则，拼装结果不会出现两份，
 *       让「配置化」与「存量数据清理」可以分批上线而不产生中间态重复。</li>
 *   <li><b>保持配置顺序</b>：多条片段按 YAML 声明顺序追加，片段之间用空行分隔。</li>
 * </ol>
 */
public class AgentPromptComposer {

    private static final String PARAGRAPH_SEPARATOR = "\n\n";

    private final AiAgentProperties properties;

    public AgentPromptComposer(AiAgentProperties properties) {
        this.properties = properties;
    }

    /**
     * 在基础提示词末尾追加命中的通用片段。
     *
     * @param basePrompt          Agent 自身的系统提示词（数据库事实）
     * @param availableToolCodes  本次实际可用的工具编码（已过权限过滤）
     * @return 追加后的系统提示词；没有命中片段时原样返回
     */
    public String appendFragments(String basePrompt, Collection<String> availableToolCodes) {
        String base = basePrompt == null ? "" : basePrompt;
        Map<String, AiAgentProperties.PromptFragment> fragments = properties.getPromptFragments();
        if (fragments == null || fragments.isEmpty()) {
            return base;
        }
        Set<String> available = normalize(availableToolCodes);
        List<String> extra = new ArrayList<>();
        for (Map.Entry<String, AiAgentProperties.PromptFragment> entry : fragments.entrySet()) {
            AiAgentProperties.PromptFragment fragment = entry.getValue();
            if (fragment == null || fragment.getText() == null || fragment.getText().isBlank()) {
                continue;
            }
            if (!matches(fragment.getWhenTools(), available)) {
                continue;
            }
            String text = fragment.getText().strip();
            if (base.contains(text)) {
                continue;
            }
            extra.add(text);
        }
        if (extra.isEmpty()) {
            return base;
        }
        String trimmedBase = base.stripTrailing();
        String joined = String.join(PARAGRAPH_SEPARATOR, extra);
        return trimmedBase.isEmpty() ? joined : trimmedBase + PARAGRAPH_SEPARATOR + joined;
    }

    private boolean matches(List<String> requiredTools, Set<String> available) {
        if (requiredTools == null || requiredTools.isEmpty()) {
            return true;
        }
        for (String required : requiredTools) {
            if (required == null || required.isBlank()) {
                continue;
            }
            if (!available.contains(required.trim())) {
                return false;
            }
        }
        return true;
    }

    private Set<String> normalize(Collection<String> toolCodes) {
        Set<String> normalized = new LinkedHashSet<>();
        if (toolCodes == null) {
            return normalized;
        }
        toolCodes.stream()
                .filter(Objects::nonNull)
                .map(String::trim)
                .filter(code -> !code.isEmpty())
                .forEach(normalized::add);
        return normalized;
    }
}
