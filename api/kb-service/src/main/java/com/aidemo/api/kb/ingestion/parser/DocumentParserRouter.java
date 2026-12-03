package com.aidemo.api.kb.ingestion.parser;

import com.aidemo.common.exception.BusinessException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 多格式文档智能解析路由器：
 * 按文件扩展名与内容特征路由到对应解析器，统一输出标准 Markdown；
 * 当外置解析不可用或异常时自动降级到本地解析器并记录告警日志。
 */
@Slf4j
@Component
public class DocumentParserRouter {

    private static final Set<String> IMAGE_EXTS = Set.of("png", "jpg", "jpeg", "webp", "bmp", "tiff");

    private final List<DocumentParser> parsers;
    private final ExternalLayoutParser externalLayoutParser;

    public DocumentParserRouter(List<DocumentParser> parsers, ExternalLayoutParser externalLayoutParser) {
        this.parsers = parsers == null
                ? List.of()
                : parsers.stream().sorted(Comparator.comparingInt(DocumentParser::order)).toList();
        this.externalLayoutParser = externalLayoutParser;
    }

    public ParsedDocument parse(byte[] bytes, ParseContext ctx) {
        if (ctx == null) {
            throw new BusinessException(400, "ParseContext 不能为空");
        }
        String ext = ParseContext.normalizeExtension(ctx.filename(), ctx.extension());
        ParseContext normalizedCtx = new ParseContext(
                ctx.tenantId(), ctx.filename(), ext, ctx.docTitle(), ctx.forceExternal());

        if (IMAGE_EXTS.contains(ext.toLowerCase(Locale.ROOT))) {
            return parseImage(bytes, normalizedCtx);
        }

        DocumentParser localParser = findLocalParser(ext, normalizedCtx);
        if (normalizedCtx.forceExternal() && externalLayoutParser != null && externalLayoutParser.isExternalEnabled()) {
            try {
                return externalLayoutParser.parse(bytes, normalizedCtx, 1);
            } catch (RuntimeException ex) {
                log.warn("[PARSER_DEGRADED] 外置解析通道不可用或异常，自动降级至本地解析器: ext={}, err={}", ext, ex.getMessage());
                if (localParser != null) {
                    return localParser.parse(bytes, normalizedCtx)
                            .withDegraded("外置解析失败降级本地: " + ex.getMessage());
                }
                throw ex;
            }
        }

        if (localParser == null) {
            throw new BusinessException(400, "未找到支持该格式的文档解析器: " + ext);
        }
        return localParser.parse(bytes, normalizedCtx);
    }

    private ParsedDocument parseImage(byte[] bytes, ParseContext ctx) {
        if (externalLayoutParser == null || !externalLayoutParser.isExternalEnabled()) {
            throw new BusinessException(400, "图片格式解析需开启外置 OCR/VLM 模式 (kb.parser.mode)");
        }
        return externalLayoutParser.parse(bytes, ctx, 1);
    }

    private DocumentParser findLocalParser(String ext, ParseContext ctx) {
        for (DocumentParser parser : parsers) {
            if (parser.supports(ext, ctx)) {
                return parser;
            }
        }
        return null;
    }
}
