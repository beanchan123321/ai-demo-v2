package com.aidemo.api.kb.ingestion.chunk;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Markdown 结构感知切片器（Small-to-Big 契约兼容）：
 * 1. 按 Markdown 标题（# ~ ######）维护章节路径栈，并在切片检索文本头部注入面包屑；
 * 2. 章节内优先按自然段落聚合，仅单段超长时退化到句末软截断与重叠；
 * 3. 代码块与表格原子保护，超长表格按行拆分时自动补全原始表头与分隔线；
 * 4. 保持精确的 startOffset / endOffset / windowStart / windowEnd 偏移量，兼容 WindowIntervalMerger。
 */
@Component
@RequiredArgsConstructor
public class MarkdownStructureChunker {

    private static final Pattern HEADING_PATTERN = Pattern.compile("^(#{1,6})\\s+(.+)$");
    private static final Pattern LIST_ITEM_PATTERN = Pattern.compile("^(?:\\d+[.、)]\\s*|[一二三四五六七八九十]+、\\s*|[-*+]\\s+).+");
    private static final Pattern TABLE_SEP_PATTERN = Pattern.compile("^\\|?(\\s*:?-{3,}:?\\s*\\|)+(\\s*:?-{3,}:?\\s*)?\\|?$");
    private static final Set<Character> SENTENCE_ENDINGS = Set.of(
            '。', '！', '？', '；', '.', '!', '?', ';', '\n'
    );
    private static final Pattern CONTINUATION_CLAUSE_PATTERN = Pattern.compile(
            "^(?:但是|但|然而|否则|除非|不得|禁止|不可|不能|严禁|除外|不适用|except|unless|however|otherwise|never|not\\b)",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern CONDITION_LEAD_PATTERN = Pattern.compile(
            "(?:如果|若|当|除非|只要|只有|一旦|无论|即使|凡是|在.{1,16}情况下|if\\b|when\\b|unless\\b|provided\\s+that)[^。！？；.!?;\\n]{0,80}$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private final WindowTextChunker fallbackChunker;

    public MarkdownStructureChunker() {
        this(new WindowTextChunker());
    }

    public record Options(
            int chunkSize,
            int chunkOverlap,
            int windowExpandSize,
            boolean injectBreadcrumb,
            boolean preserveTableHeader,
            boolean adaptiveTier
    ) {
        public Options(int chunkSize, int chunkOverlap, int windowExpandSize,
                       boolean injectBreadcrumb, boolean preserveTableHeader) {
            this(chunkSize, chunkOverlap, windowExpandSize, injectBreadcrumb, preserveTableHeader, false);
        }

        public static Options defaults() {
            return new Options(300, 40, 300, false, true, true);
        }
    }

    private enum BlockType { HEADING, CODE_BLOCK, TABLE, LIST, PARAGRAPH }

    private record MdBlock(BlockType type, int start, int end, int headingLevel, String headingText) {}

    private record RawSlice(String content, int start, int end, String sectionPath) {}

    public List<WindowTextChunker.ChunkSlice> split(String text, String docTitle, Options options) {
        if (!StringUtils.hasText(text)) {
            return List.of();
        }
        Options opts = options != null ? options : Options.defaults();
        String normalized = text.replace("\r\n", "\n").replace('\r', '\n').trim();
        int len = normalized.length();
        int effectiveSize = Math.max(50, opts.chunkSize());
        int effectiveOverlap = Math.max(0, Math.min(opts.chunkOverlap(), effectiveSize / 2));
        int expand = Math.max(0, opts.windowExpandSize());

        List<MdBlock> blocks = parseBlocks(normalized);
        if (opts.adaptiveTier() && len <= 500) {
            String firstPath = extractFirstSectionPath(blocks, normalized);
            return List.of(new WindowTextChunker.ChunkSlice(normalized, normalized, 0, len, 0, len, firstPath));
        }

        int tierSize = effectiveSize;
        int paraSplitLimit = effectiveSize;
        if (opts.adaptiveTier()) {
            if (len <= 2000) {
                tierSize = 500;
                paraSplitLimit = 550;
            } else {
                tierSize = Math.max(effectiveSize, 300);
                paraSplitLimit = 550;
            }
        }

        if (blocks.isEmpty()) {
            return fallbackChunker.split(normalized, tierSize, effectiveOverlap, expand);
        }

        List<RawSlice> rawSlices = new ArrayList<>();
        String[] headingStack = new String[7];
        StringBuilder pendingText = new StringBuilder();
        int pendingStart = -1;
        int pendingEnd = -1;
        String lastIntroLead = "";

        for (MdBlock block : blocks) {
            if (block.type() == BlockType.HEADING) {
                pendingStart = flushPending(rawSlices, pendingText, pendingStart, pendingEnd, headingStack, normalized);
                pendingEnd = -1;
                lastIntroLead = "";
                updateHeadingStack(headingStack, block.headingLevel(), block.headingText());
                continue;
            }
            if (block.type() == BlockType.CODE_BLOCK || block.type() == BlockType.TABLE) {
                pendingStart = flushPending(rawSlices, pendingText, pendingStart, pendingEnd, headingStack, normalized);
                pendingEnd = -1;
                lastIntroLead = "";
                emitAtomicBlock(rawSlices, normalized, block, headingStack, tierSize, opts);
                continue;
            }
            if (block.type() == BlockType.LIST) {
                String leadBeforeList = extractTrailingLead(pendingText);
                if (!StringUtils.hasText(leadBeforeList)) {
                    leadBeforeList = lastIntroLead;
                }
                pendingStart = flushPending(rawSlices, pendingText, pendingStart, pendingEnd, headingStack, normalized);
                pendingEnd = -1;
                emitListBlock(rawSlices, normalized, block, headingStack, paraSplitLimit, leadBeforeList);
                lastIntroLead = "";
                continue;
            }
            // PARAGRAPH
            String para = normalized.substring(block.start(), block.end()).trim();
            if (para.isEmpty()) {
                continue;
            }
            lastIntroLead = extractLastLine(para);
            if (para.length() > paraSplitLimit) {
                pendingStart = flushPending(rawSlices, pendingText, pendingStart, pendingEnd, headingStack, normalized);
                pendingEnd = -1;
                emitOversizedParagraph(rawSlices, normalized, block.start(), block.end(),
                        paraSplitLimit, effectiveOverlap, headingStack);
            } else {
                int projected = pendingText.isEmpty() ? para.length() : pendingText.length() + 2 + para.length();
                if (projected > tierSize && !pendingText.isEmpty()) {
                    flushPending(rawSlices, pendingText, pendingStart, pendingEnd, headingStack, normalized);
                    pendingStart = -1;
                }
                if (pendingText.isEmpty()) {
                    pendingStart = block.start();
                    pendingText.append(para);
                } else {
                    pendingText.append("\n\n").append(para);
                }
                pendingEnd = block.end();
            }
        }
        flushPending(rawSlices, pendingText, pendingStart, pendingEnd, headingStack, normalized);

        return toWindowSlices(rawSlices, normalized, len, expand);
    }

    private static List<WindowTextChunker.ChunkSlice> toWindowSlices(List<RawSlice> rawSlices,
                                                                     String normalized,
                                                                     int len,
                                                                     int expand) {
        List<WindowTextChunker.ChunkSlice> result = new ArrayList<>(rawSlices.size());
        for (RawSlice raw : rawSlices) {
            int s = Math.max(0, Math.min(raw.start(), len));
            int e = Math.max(s, Math.min(raw.end(), len));
            int winStart = WindowTextChunker.snapWindowStart(normalized, s, expand);
            int winEnd = WindowTextChunker.snapWindowEnd(normalized, e, len, expand);
            result.add(new WindowTextChunker.ChunkSlice(
                    raw.content(),
                    normalized.substring(winStart, winEnd),
                    s, e, winStart, winEnd,
                    raw.sectionPath()
            ));
        }
        return result;
    }

    private static int flushPending(List<RawSlice> out,
                                    StringBuilder pendingText,
                                    int pendingStart,
                                    int pendingEnd,
                                    String[] headingStack,
                                    String normalized) {
        if (pendingText.isEmpty() || pendingStart < 0 || pendingEnd <= pendingStart) {
            pendingText.setLength(0);
            return -1;
        }
        String sectionPath = resolveSectionPath(headingStack, normalized, pendingStart);
        out.add(new RawSlice(pendingText.toString(), pendingStart, pendingEnd, sectionPath));
        pendingText.setLength(0);
        return -1;
    }

    private static void emitAtomicBlock(List<RawSlice> out,
                                        String normalized,
                                        MdBlock block,
                                        String[] headingStack,
                                        int effectiveSize,
                                        Options opts) {
        String rawBlock = normalized.substring(block.start(), block.end()).trim();
        String sectionPath = resolveSectionPath(headingStack, normalized, block.start());
        if (block.type() == BlockType.CODE_BLOCK || rawBlock.length() <= effectiveSize || !opts.preserveTableHeader()) {
            out.add(new RawSlice(rawBlock, block.start(), block.end(), sectionPath));
            return;
        }
        // 超长 Markdown 表格按行拆分，并自动在每个分片顶部补全原始表头与分隔线
        String[] lines = rawBlock.split("\n");
        if (lines.length <= 2) {
            out.add(new RawSlice(rawBlock, block.start(), block.end(), sectionPath));
            return;
        }
        String header = lines[0];
        String separator = lines[1];
        String headerBlock = header + "\n" + separator;
        StringBuilder part = new StringBuilder(headerBlock);
        int partStart = block.start();
        int lineOffset = block.start() + header.length() + 1 + separator.length() + 1;

        for (int i = 2; i < lines.length; i++) {
            String row = lines[i];
            int rowLen = row.length() + (i < lines.length - 1 ? 1 : 0);
            if (part.length() + 1 + row.length() > effectiveSize && part.length() > headerBlock.length()) {
                int partEnd = Math.min(block.end(), Math.max(partStart + 1, lineOffset - 1));
                out.add(new RawSlice(part.toString(), partStart, partEnd, sectionPath));
                part.setLength(0);
                part.append(headerBlock);
                partStart = Math.min(block.end() - 1, lineOffset);
            }
            part.append('\n').append(row);
            lineOffset += rowLen;
        }
        if (part.length() > headerBlock.length()) {
            out.add(new RawSlice(part.toString(), partStart, block.end(), sectionPath));
        }
    }

    private static void emitListBlock(List<RawSlice> out,
                                      String normalized,
                                      MdBlock block,
                                      String[] headingStack,
                                      int maxChars,
                                      String leadLine) {
        String rawBlock = normalized.substring(block.start(), block.end()).trim();
        String sectionPath = resolveSectionPath(headingStack, normalized, block.start());
        if (rawBlock.length() <= maxChars) {
            out.add(new RawSlice(rawBlock, block.start(), block.end(), sectionPath));
            return;
        }
        String[] lines = rawBlock.split("\n");
        String prefix = StringUtils.hasText(leadLine) && (leadLine.endsWith("：") || leadLine.endsWith(":"))
                ? leadLine.trim() : "";
        StringBuilder part = new StringBuilder();
        int partStart = block.start();
        int offset = block.start();
        for (int i = 0; i < lines.length; i++) {
            String item = lines[i];
            int lineLen = item.length() + (i < lines.length - 1 ? 1 : 0);
            if (!part.isEmpty() && part.length() + 1 + item.length() > maxChars) {
                int partEnd = Math.min(block.end(), Math.max(partStart + 1, offset - 1));
                out.add(new RawSlice(part.toString(), partStart, partEnd, sectionPath));
                part.setLength(0);
                if (!prefix.isEmpty()) {
                    part.append(prefix);
                }
                partStart = Math.min(block.end() - 1, offset);
            }
            if (!part.isEmpty()) {
                part.append('\n');
            }
            part.append(item);
            offset += lineLen;
        }
        if (!part.isEmpty()) {
            out.add(new RawSlice(part.toString(), partStart, block.end(), sectionPath));
        }
    }

    private static void emitOversizedParagraph(List<RawSlice> out,
                                               String normalized,
                                               int blockStart,
                                               int blockEnd,
                                               int effectiveSize,
                                               int effectiveOverlap,
                                               String[] headingStack) {
        String sectionPath = resolveSectionPath(headingStack, normalized, blockStart);
        int start = blockStart;
        while (start < blockEnd) {
            int rawEnd = Math.min(blockEnd, start + effectiveSize);
            int end = rawEnd;
            if (rawEnd < blockEnd) {
                int floor = start + (int) (effectiveSize * 0.5);
                int brk = findLastSentenceBreak(normalized, floor, rawEnd);
                if (brk > start) {
                    end = adjustForConditionalAndNegation(normalized, start, brk, blockEnd, effectiveSize);
                }
            }
            if (end <= start) {
                end = rawEnd;
            }
            String piece = normalized.substring(start, end).trim();
            if (!piece.isEmpty()) {
                out.add(new RawSlice(piece, start, end, sectionPath));
            }
            if (end >= blockEnd) {
                break;
            }
            int nextStart = WindowTextChunker.backtrackSentenceOverlap(normalized, start, end, effectiveOverlap);
            start = nextStart > start ? nextStart : end;
        }
    }

    private static int findLastSentenceBreak(String text, int floor, int ceiling) {
        for (int i = ceiling - 1; i >= floor; i--) {
            if (SENTENCE_ENDINGS.contains(text.charAt(i))) {
                return i + 1;
            }
        }
        return -1;
    }

    /**
     * 否定词与条件句完整性保护：若断点后紧跟转折/否定/例外从句，或断点前为未完结条件分句，
     * 在允许弹性上限（+40%）内向后延伸至完整句末，避免条件与否定结论被切裂。
     */
    private static int adjustForConditionalAndNegation(String text, int start, int brk,
                                                       int blockEnd, int effectiveSize) {
        if (brk >= blockEnd) {
            return brk;
        }
        int flexMax = Math.min(blockEnd, start + effectiveSize + Math.max(80, (int) (effectiveSize * 0.4)));
        String tail = text.substring(brk, Math.min(blockEnd, brk + 24)).trim();
        String headTail = text.substring(Math.max(start, brk - 60), brk);
        boolean needExtend = CONTINUATION_CLAUSE_PATTERN.matcher(tail).find()
                || CONDITION_LEAD_PATTERN.matcher(headTail).find();
        if (!needExtend) {
            return brk;
        }
        for (int i = brk; i < flexMax; i++) {
            if (SENTENCE_ENDINGS.contains(text.charAt(i))) {
                return i + 1;
            }
        }
        return brk;
    }

    private static void updateHeadingStack(String[] stack, int level, String title) {
        int clamped = Math.max(1, Math.min(6, level));
        stack[clamped] = title;
        for (int i = clamped + 1; i <= 6; i++) {
            stack[i] = null;
        }
    }

    private static String extractFirstSectionPath(List<MdBlock> blocks, String normalized) {
        for (MdBlock block : blocks) {
            if (block.type() == BlockType.HEADING && StringUtils.hasText(block.headingText())) {
                return block.headingText().trim();
            }
        }
        return WindowTextChunker.extractPlainSectionPath(normalized, normalized.length());
    }

    private static String resolveSectionPath(String[] headingStack, String normalized, int offset) {
        List<String> parts = new ArrayList<>();
        for (int i = 1; i <= 6; i++) {
            if (StringUtils.hasText(headingStack[i])) {
                parts.add(headingStack[i].trim());
            }
        }
        if (!parts.isEmpty()) {
            return String.join(" > ", parts);
        }
        return WindowTextChunker.extractPlainSectionPath(normalized, offset);
    }

    private static String extractTrailingLead(StringBuilder pending) {
        if (pending == null || pending.isEmpty()) {
            return "";
        }
        return extractLastLine(pending.toString());
    }

    private static String extractLastLine(String text) {
        if (!StringUtils.hasText(text)) {
            return "";
        }
        int nl = text.lastIndexOf('\n');
        return (nl >= 0 ? text.substring(nl + 1) : text).trim();
    }

    private static List<MdBlock> parseBlocks(String text) {
        List<MdBlock> blocks = new ArrayList<>();
        int len = text.length();
        List<int[]> lineBounds = computeLineBounds(text, len);
        int i = 0;
        while (i < lineBounds.size()) {
            int lineStart = lineBounds.get(i)[0];
            int lineEnd = lineBounds.get(i)[1];
            String line = text.substring(lineStart, lineEnd);
            String trimmed = line.trim();

            if (trimmed.isEmpty()) {
                i++;
                continue;
            }
            if (trimmed.startsWith("```") || trimmed.startsWith("~~~")) {
                String fence = trimmed.startsWith("```") ? "```" : "~~~";
                int endIdx = findClosingFence(text, lineBounds, i + 1, fence);
                int blockEnd = lineBounds.get(endIdx)[1];
                blocks.add(new MdBlock(BlockType.CODE_BLOCK, lineStart, blockEnd, 0, null));
                i = endIdx + 1;
                continue;
            }
            Matcher headingMatcher = HEADING_PATTERN.matcher(trimmed);
            if (headingMatcher.matches()) {
                blocks.add(new MdBlock(BlockType.HEADING, lineStart, lineEnd,
                        headingMatcher.group(1).length(), headingMatcher.group(2).trim()));
                i++;
                continue;
            }
            if (isTableStart(text, lineBounds, i, trimmed)) {
                int endIdx = findTableEnd(text, lineBounds, i + 1);
                blocks.add(new MdBlock(BlockType.TABLE, lineStart, lineBounds.get(endIdx)[1], 0, null));
                i = endIdx + 1;
                continue;
            }
            if (LIST_ITEM_PATTERN.matcher(trimmed).matches()) {
                int listEndIdx = findListEnd(text, lineBounds, i);
                blocks.add(new MdBlock(BlockType.LIST, lineStart, lineBounds.get(listEndIdx)[1], 0, null));
                i = listEndIdx + 1;
                continue;
            }
            int paraEndIdx = findParagraphEnd(text, lineBounds, i);
            blocks.add(new MdBlock(BlockType.PARAGRAPH, lineStart, lineBounds.get(paraEndIdx)[1], 0, null));
            i = paraEndIdx + 1;
        }
        return blocks;
    }

    private static List<int[]> computeLineBounds(String text, int len) {
        List<int[]> bounds = new ArrayList<>();
        int pos = 0;
        while (pos <= len) {
            int nl = text.indexOf('\n', pos);
            if (nl < 0) {
                bounds.add(new int[]{pos, len});
                break;
            }
            bounds.add(new int[]{pos, nl});
            pos = nl + 1;
            if (pos == len) {
                break;
            }
        }
        return bounds;
    }

    private static int findClosingFence(String text, List<int[]> bounds, int startIdx, String fence) {
        for (int j = startIdx; j < bounds.size(); j++) {
            String t = text.substring(bounds.get(j)[0], bounds.get(j)[1]).trim();
            if (t.startsWith(fence)) {
                return j;
            }
        }
        return bounds.size() - 1;
    }

    private static boolean isTableStart(String text, List<int[]> bounds, int idx, String trimmedLine) {
        if (!trimmedLine.contains("|") || idx + 1 >= bounds.size()) {
            return false;
        }
        String nextTrimmed = text.substring(bounds.get(idx + 1)[0], bounds.get(idx + 1)[1]).trim();
        return TABLE_SEP_PATTERN.matcher(nextTrimmed).matches();
    }

    private static int findTableEnd(String text, List<int[]> bounds, int sepIdx) {
        int endIdx = sepIdx;
        for (int j = sepIdx + 1; j < bounds.size(); j++) {
            String t = text.substring(bounds.get(j)[0], bounds.get(j)[1]).trim();
            if (t.isEmpty() || !t.contains("|")) {
                break;
            }
            endIdx = j;
        }
        return endIdx;
    }

    private static int findListEnd(String text, List<int[]> bounds, int startIdx) {
        int endIdx = startIdx;
        for (int j = startIdx + 1; j < bounds.size(); j++) {
            String raw = text.substring(bounds.get(j)[0], bounds.get(j)[1]);
            String t = raw.trim();
            if (t.isEmpty() || t.startsWith("```") || t.startsWith("~~~")
                    || HEADING_PATTERN.matcher(t).matches()
                    || isTableStart(text, bounds, j, t)) {
                break;
            }
            if (LIST_ITEM_PATTERN.matcher(t).matches() || raw.startsWith("  ") || raw.startsWith("\t")) {
                endIdx = j;
                continue;
            }
            break;
        }
        return endIdx;
    }

    private static int findParagraphEnd(String text, List<int[]> bounds, int startIdx) {
        int endIdx = startIdx;
        for (int j = startIdx + 1; j < bounds.size(); j++) {
            String t = text.substring(bounds.get(j)[0], bounds.get(j)[1]).trim();
            if (t.isEmpty() || t.startsWith("```") || t.startsWith("~~~")
                    || HEADING_PATTERN.matcher(t).matches()
                    || LIST_ITEM_PATTERN.matcher(t).matches()
                    || isTableStart(text, bounds, j, t)) {
                break;
            }
            endIdx = j;
        }
        return endIdx;
    }
}
