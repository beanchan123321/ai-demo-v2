package com.aidemo.api.kb.ingestion.parser;

import com.aidemo.api.kb.ingestion.client.AiGatewayClient;
import com.aidemo.api.kb.ingestion.config.IngestionProperties;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Base64;
import java.util.Map;

/**
 * 外置布局解析适配器：
 * - 模式 A（EXTERNAL_OCR）：调用自托管 MinerU / Docling HTTP 服务，传入 PDF/图片返回结构化 Markdown；
 * - 模式 B（VLM_FALLBACK）：通过 AiGatewayClient 调用视觉模型（VLM）通道，将复杂图表/扫描页转写为 Markdown。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ExternalLayoutParser {

    public static final String PARSER_TYPE_EXTERNAL_OCR = "EXTERNAL_OCR";
    public static final String PARSER_TYPE_VLM = "VLM_FALLBACK";
    private static final String BIZ_SCENE_VLM_PARSE = "kb-vlm-parse";

    private final IngestionProperties properties;
    private final AiGatewayClient aiGatewayClient;
    private final ObjectMapper objectMapper;

    public boolean isExternalEnabled() {
        IngestionProperties.Parser cfg = properties.getParser();
        return cfg != null && cfg.getMode() != IngestionProperties.ParserMode.LOCAL_ONLY;
    }

    public ParsedDocument parse(byte[] bytes, ParseContext ctx, int pageCount) {
        IngestionProperties.Parser cfg = properties.getParser();
        if (cfg == null || cfg.getMode() == IngestionProperties.ParserMode.LOCAL_ONLY) {
            throw new IllegalStateException("外置解析通道未开启（parser.mode=LOCAL_ONLY）");
        }
        if (cfg.getMode() == IngestionProperties.ParserMode.EXTERNAL_OCR) {
            return callExternalOcr(bytes, ctx, pageCount, cfg);
        }
        return callVlmFallback(bytes, ctx, pageCount, cfg);
    }

    protected ParsedDocument callExternalOcr(byte[] bytes,
                                             ParseContext ctx,
                                             int pageCount,
                                             IngestionProperties.Parser cfg) {
        if (!StringUtils.hasText(cfg.getExternalUrl())) {
            throw new IllegalStateException("未配置外置 OCR/Docling 服务地址 (kb.parser.external-url)");
        }
        try {
            long timeoutMs = Math.max(1000L, cfg.getTimeoutMs());
            String base64 = Base64.getEncoder().encodeToString(bytes);
            String filename = ctx != null && StringUtils.hasText(ctx.filename()) ? ctx.filename() : "document.pdf";
            String bodyJson = objectMapper.writeValueAsString(Map.of(
                    "filename", filename,
                    "extension", ctx != null && ctx.extension() != null ? ctx.extension() : "",
                    "content_base64", base64
            ));
            HttpClient client = HttpClient.newBuilder()
                    .connectTimeout(Duration.ofMillis(timeoutMs))
                    .build();
            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(cfg.getExternalUrl().trim()))
                    .timeout(Duration.ofMillis(timeoutMs))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(bodyJson, StandardCharsets.UTF_8))
                    .build();
            HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
            if (response.statusCode() >= 400) {
                throw new IllegalStateException("外置解析服务返回异常状态码: HTTP " + response.statusCode());
            }
            String markdown = extractMarkdownFromResponse(response.body());
            if (!StringUtils.hasText(markdown)) {
                throw new IllegalStateException("外置解析服务返回空 Markdown 内容");
            }
            return new ParsedDocument(markdown.trim(), PARSER_TYPE_EXTERNAL_OCR,
                    Math.max(1, pageCount), MarkdownMetadataExtractor.inspect(markdown, 0));
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("调用外置解析服务被中断: " + ex.getMessage(), ex);
        } catch (RuntimeException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IllegalStateException("调用外置解析服务失败: " + ex.getMessage(), ex);
        }
    }

    protected ParsedDocument callVlmFallback(byte[] bytes,
                                             ParseContext ctx,
                                             int pageCount,
                                             IngestionProperties.Parser cfg) {
        long tenantId = ctx != null ? ctx.tenantId() : 1L;
        String filename = ctx != null && StringUtils.hasText(ctx.filename()) ? ctx.filename() : "document";
        String title = ctx != null && StringUtils.hasText(ctx.docTitle()) ? ctx.docTitle() : filename;
        String base64Preview = Base64.getEncoder().encodeToString(bytes);
        if (base64Preview.length() > 16000) {
            base64Preview = base64Preview.substring(0, 16000);
        }
        String systemPrompt = """
                你是企业知识库多模态文档转写专家。请将输入的扫描件、PDF 版面、纯图或流程图转写为标准 Markdown 文档：
                1. 保留标题层级（# ~ ######）与标准 Markdown 表格（| col |）。
                2. 若包含流程图、架构图、审批流、泳道图或状态流转图，必须先输出标准 ```mermaid ... ``` 代码块还原拓扑结构，紧接着输出「步骤说明」编号列表（写明每步触发条件、角色与流转结果）。
                3. 仅输出 Markdown 正文，不要额外寒暄。""";
        String userPrompt = "文件名: " + filename + "\n标题: " + title + "\n页数: " + Math.max(1, pageCount)
                + "\nBase64载荷片段:\n" + base64Preview;
        String logicCode = StringUtils.hasText(cfg.getVlmLogicCode())
                ? cfg.getVlmLogicCode()
                : properties.getAiGateway().getChatStrongLogicCode();
        AiGatewayClient.ChatResult result = aiGatewayClient.chatCompletion(
                tenantId, BIZ_SCENE_VLM_PARSE, logicCode, systemPrompt, userPrompt, 0.1, null);
        String markdown = result != null ? result.getContent() : null;
        if (!StringUtils.hasText(markdown)) {
            throw new IllegalStateException("VLM 多模态通道返回空 Markdown 内容");
        }
        return new ParsedDocument(markdown.trim(), PARSER_TYPE_VLM,
                Math.max(1, pageCount), MarkdownMetadataExtractor.inspect(markdown, 1));
    }

    private String extractMarkdownFromResponse(String body) {
        if (!StringUtils.hasText(body)) {
            return "";
        }
        String trimmed = body.trim();
        if (!trimmed.startsWith("{")) {
            return trimmed;
        }
        JsonNode root = objectMapper.readTree(trimmed);
        for (String key : new String[]{"markdown", "md_content", "content", "text"}) {
            JsonNode node = root.get(key);
            if (node != null && !node.isNull() && StringUtils.hasText(node.asString())) {
                return node.asString();
            }
        }
        JsonNode docNode = root.get("document");
        if (docNode != null && docNode.isObject()) {
            JsonNode md = docNode.get("md_content");
            if (md != null && StringUtils.hasText(md.asString())) {
                return md.asString();
            }
        }
        return "";
    }
}
