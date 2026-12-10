package com.aidemo.api.kb.retrieval.pipeline;

import com.aidemo.api.kb.retrieval.dto.RetrievalDtos;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * MMR（Maximal Marginal Relevance）去重器与 Lost-in-the-Middle 首尾重排器：
 * 1. 防止高分相似副本霸占 Top-K；
 * 2. 将最高分切片置于首尾、中等相关性置于中间，缓解大模型“中间迷失”（#10）。
 */
@Component
public class MmrReranker {

    public List<RetrievalDtos.ChunkCandidate> selectWithMmr(
            List<RetrievalDtos.ChunkCandidate> candidates, int limit, double lambda) {
        if (candidates == null || candidates.isEmpty() || limit <= 0) {
            return List.of();
        }
        if (candidates.size() <= 1) {
            return candidates;
        }
        double effectiveLambda = Math.max(0.1, Math.min(1.0, lambda));
        List<RetrievalDtos.ChunkCandidate> remaining = new ArrayList<>(candidates);
        List<RetrievalDtos.ChunkCandidate> selected = new ArrayList<>(Math.min(limit, candidates.size()));
        List<SelectedRef> selectedRefs = new ArrayList<>();

        double maxRel = remaining.stream()
                .mapToDouble(RetrievalDtos.ChunkCandidate::score)
                .max().orElse(1.0);
        if (maxRel <= 0) {
            maxRel = 1.0;
        }

        while (!remaining.isEmpty() && selected.size() < limit) {
            int bestIdx = 0;
            double bestMmr = Double.NEGATIVE_INFINITY;
            for (int i = 0; i < remaining.size(); i++) {
                RetrievalDtos.ChunkCandidate cand = remaining.get(i);
                double rel = cand.score() / maxRel;
                double maxSim = 0.0;
                if (!selectedRefs.isEmpty()) {
                    Set<String> candTokens = tokenize(textOf(cand));
                    for (SelectedRef prev : selectedRefs) {
                        double sim = jaccard(candTokens, prev.tokens());
                        if (isDifferentClauseInSameDoc(cand, prev.candidate())) {
                            sim *= 0.5;
                        }
                        maxSim = Math.max(maxSim, sim);
                    }
                }
                double mmr = effectiveLambda * rel - (1.0 - effectiveLambda) * maxSim;
                if (mmr > bestMmr) {
                    bestMmr = mmr;
                    bestIdx = i;
                }
            }
            RetrievalDtos.ChunkCandidate picked = remaining.remove(bestIdx);
            selected.add(picked);
            selectedRefs.add(new SelectedRef(picked, tokenize(textOf(picked))));
        }
        return selected;
    }

    private record SelectedRef(RetrievalDtos.ChunkCandidate candidate, Set<String> tokens) {}

    private static boolean isDifferentClauseInSameDoc(RetrievalDtos.ChunkCandidate a, RetrievalDtos.ChunkCandidate b) {
        if (a.docId() <= 0 || a.docId() != b.docId() || a.chunkId() == b.chunkId()) {
            return false;
        }
        String pathA = a.sectionPath() != null ? a.sectionPath().trim() : "";
        String pathB = b.sectionPath() != null ? b.sectionPath().trim() : "";
        return pathA.isEmpty() || pathB.isEmpty() || !pathA.equals(pathB);
    }

    /** Lost-in-the-Middle 首尾高分重排：[1, 3, 5, ..., 6, 4, 2] */
    public List<RetrievalDtos.ChunkCandidate> reorderLostInMiddle(List<RetrievalDtos.ChunkCandidate> ranked) {
        if (ranked == null || ranked.size() <= 2) {
            return ranked == null ? List.of() : ranked;
        }
        List<RetrievalDtos.ChunkCandidate> head = new ArrayList<>();
        List<RetrievalDtos.ChunkCandidate> tail = new ArrayList<>();
        for (int i = 0; i < ranked.size(); i++) {
            if (i % 2 == 0) {
                head.add(ranked.get(i));
            } else {
                tail.add(0, ranked.get(i));
            }
        }
        head.addAll(tail);
        return head;
    }

    private static String textOf(RetrievalDtos.ChunkCandidate c) {
        return StringUtils.hasText(c.content()) ? c.content() : (c.windowContent() != null ? c.windowContent() : "");
    }

    private static Set<String> tokenize(String text) {
        Set<String> tokens = new HashSet<>();
        String clean = text.toLowerCase(Locale.ROOT).replaceAll("\\s+", "");
        for (int i = 0; i < clean.length() - 1; i++) {
            tokens.add(clean.substring(i, i + 2));
        }
        return tokens;
    }

    private static double jaccard(Set<String> a, Set<String> b) {
        if (a.isEmpty() || b.isEmpty()) {
            return 0.0;
        }
        int inter = 0;
        for (String t : a) {
            if (b.contains(t)) {
                inter++;
            }
        }
        int union = a.size() + b.size() - inter;
        return union == 0 ? 0.0 : (double) inter / union;
    }
}
