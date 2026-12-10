package com.aidemo.api.kb.ingestion.clean;

import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * 64-bit SimHash 近似文档去重器：
 * 拦截改名、转格式（如 Word 转 PDF/MD）或微调标点后的重复文档副本，避免多副本霸榜。
 */
@Component
public class SimHashDeduplicator {

    public static final int DEFAULT_MAX_HAMMING_DISTANCE = 3;

    public record DocFingerprint(long docId, String title, Long simhash, String topicKey, String scopeKey) {
        public DocFingerprint(long docId, String title, Long simhash) {
            this(docId, title, simhash, "", "");
        }
    }

    /** 在已有文档指纹列表中查找首个汉明距离 <= 阈值的近似副本。 */
    public DocFingerprint findNearDuplicate(long candidateHash, List<DocFingerprint> existing, int maxDistance) {
        List<DocFingerprint> matches = findNearDuplicates(candidateHash, existing, maxDistance);
        return matches.isEmpty() ? null : matches.getFirst();
    }
    public long computeSimHash(String text) {
        if (!StringUtils.hasText(text)) {
            return 0L;
        }
        String normalized = normalizeForHash(text);
        if (normalized.isEmpty()) {
            return 0L;
        }
        List<String> shingles = extractTokens(normalized);
        if (shingles.isEmpty()) {
            return 0L;
        }
        int[] bits = new int[64];
        for (String token : shingles) {
            long h = fnv1a64(token);
            for (int b = 0; b < 64; b++) {
                if (((h >>> b) & 1L) == 1L) {
                    bits[b]++;
                } else {
                    bits[b]--;
                }
            }
        }
        long simhash = 0L;
        for (int b = 0; b < 64; b++) {
            if (bits[b] > 0) {
                simhash |= (1L << b);
            }
        }
        return simhash;
    }

    public int hammingDistance(long a, long b) {
        return Long.bitCount(a ^ b);
    }

    public boolean isNearDuplicate(long a, long b) {
        return isNearDuplicate(a, b, DEFAULT_MAX_HAMMING_DISTANCE);
    }

    public boolean isNearDuplicate(long a, long b, int maxDistance) {
        if (a == 0L || b == 0L) {
            return false;
        }
        return hammingDistance(a, b) <= Math.max(0, maxDistance);
    }

    /** 在已有文档指纹列表中查找所有汉明距离 <= 阈值的近似副本（供多变体放行判定）。 */
    public List<DocFingerprint> findNearDuplicates(long candidateHash, List<DocFingerprint> existing, int maxDistance) {
        if (candidateHash == 0L || existing == null || existing.isEmpty()) {
            return List.of();
        }
        List<DocFingerprint> matches = new ArrayList<>();
        for (DocFingerprint fp : existing) {
            if (fp != null && fp.simhash() != null && isNearDuplicate(candidateHash, fp.simhash(), maxDistance)) {
                matches.add(fp);
            }
        }
        return matches;
    }

    private static String normalizeForHash(String raw) {
        // 去除 Markdown 标记符号与多余空白，使同一内容不同格式（TXT/MD/Word）收敛到一致指纹
        return raw.toLowerCase(Locale.ROOT)
                .replaceAll("[#*`|>\\[\\]()\\-_~]", " ")
                .replaceAll("\\s+", " ")
                .trim();
    }

    private static List<String> extractTokens(String normalized) {
        List<String> tokens = new ArrayList<>();
        StringBuilder word = new StringBuilder();
        StringBuilder cjkBuf = new StringBuilder();

        for (int i = 0; i < normalized.length(); i++) {
            char c = normalized.charAt(i);
            if (isCjk(c)) {
                flushWord(word, tokens);
                cjkBuf.append(c);
            } else if (Character.isLetterOrDigit(c)) {
                flushCjk(cjkBuf, tokens);
                word.append(c);
            } else {
                flushWord(word, tokens);
                flushCjk(cjkBuf, tokens);
            }
        }
        flushWord(word, tokens);
        flushCjk(cjkBuf, tokens);
        return tokens;
    }

    private static void flushWord(StringBuilder word, List<String> tokens) {
        if (!word.isEmpty()) {
            tokens.add(word.toString());
            word.setLength(0);
        }
    }

    private static void flushCjk(StringBuilder cjk, List<String> tokens) {
        if (cjk.isEmpty()) {
            return;
        }
        if (cjk.length() == 1) {
            tokens.add(cjk.toString());
        } else {
            for (int i = 0; i < cjk.length() - 1; i++) {
                tokens.add(cjk.substring(i, i + 2));
            }
        }
        cjk.setLength(0);
    }

    private static boolean isCjk(char c) {
        Character.UnicodeBlock block = Character.UnicodeBlock.of(c);
        return block == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS
                || block == Character.UnicodeBlock.CJK_COMPATIBILITY_IDEOGRAPHS
                || block == Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS_EXTENSION_A;
    }

    private static long fnv1a64(String token) {
        long hash = 0xcbf29ce484222325L;
        for (byte b : token.getBytes(StandardCharsets.UTF_8)) {
            hash ^= (b & 0xffL);
            hash *= 0x100000001b3L;
        }
        return hash;
    }
}
