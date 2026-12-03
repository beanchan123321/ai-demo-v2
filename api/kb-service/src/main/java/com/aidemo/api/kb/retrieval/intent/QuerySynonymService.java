package com.aidemo.api.kb.retrieval.intent;

import com.aidemo.api.kb.retrieval.mapper.KbKnowledgeGapMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 企业同义词与黑话别名扩展服务（#4 弥合内部黑话与标准文档名称鸿沟）。
 */
@Slf4j
@Service
public class QuerySynonymService {

    private static final Map<String, List<String>> DEFAULT_SYNONYMS = Map.of(
            "年假", List.of("带薪年休假", "年休假"),
            "报销", List.of("费用报销", "差旅报销"),
            "OKR", List.of("目标与关键成果", "绩效目标"),
            "发版", List.of("上线", "版本发布", "生产发布"),
            "OA", List.of("办公自动化系统", "协同办公"),
            "花名", List.of("员工工号", "人员花名册")
    );

    private KbKnowledgeGapMapper gapMapper;

    @Autowired(required = false)
    public void setGapMapper(KbKnowledgeGapMapper gapMapper) {
        this.gapMapper = gapMapper;
    }

    public String expandQuery(long tenantId, Long kbId, String query) {
        if (!StringUtils.hasText(query)) {
            return "";
        }
        Map<String, List<String>> dict = loadDictionary(tenantId, kbId);
        String lower = query.toLowerCase(Locale.ROOT);
        Set<String> extra = new LinkedHashSet<>();
        for (Map.Entry<String, List<String>> entry : dict.entrySet()) {
            String term = entry.getKey();
            if (lower.contains(term.toLowerCase(Locale.ROOT))) {
                for (String syn : entry.getValue()) {
                    if (StringUtils.hasText(syn) && !lower.contains(syn.toLowerCase(Locale.ROOT))) {
                        extra.add(syn.trim());
                    }
                }
            }
        }
        if (extra.isEmpty()) {
            return query;
        }
        return query + " " + String.join(" ", extra);
    }

    private Map<String, List<String>> loadDictionary(long tenantId, Long kbId) {
        Map<String, List<String>> dict = new LinkedHashMap<>(DEFAULT_SYNONYMS);
        if (gapMapper == null) {
            return dict;
        }
        try {
            List<Map<String, Object>> rows = gapMapper.selectSynonyms(tenantId, kbId);
            if (rows != null) {
                for (Map<String, Object> row : rows) {
                    Object termObj = row.get("term");
                    Object synObj = row.get("synonyms");
                    if (termObj != null && synObj != null) {
                        String term = String.valueOf(termObj).trim();
                        List<String> syns = java.util.Arrays.stream(String.valueOf(synObj).split(","))
                                .map(String::trim)
                                .filter(StringUtils::hasText)
                                .toList();
                        if (!term.isEmpty() && !syns.isEmpty()) {
                            dict.put(term, syns);
                        }
                    }
                }
            }
        } catch (Exception ex) {
            log.debug("加载企业同义词表降级使用默认字典: {}", ex.getMessage());
        }
        return dict;
    }
}
