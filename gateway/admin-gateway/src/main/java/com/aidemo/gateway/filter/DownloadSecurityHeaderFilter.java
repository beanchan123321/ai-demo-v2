// Content-Type 比较显式 Locale.ROOT：默认 locale（如土耳其语）下 I/i 折叠不一致，会导致下载类型匹配漂移
package com.aidemo.gateway.filter;

import lombok.extern.slf4j.Slf4j;
import org.springframework.cloud.gateway.filter.GatewayFilterChain;
import org.springframework.cloud.gateway.filter.GlobalFilter;
import org.springframework.core.Ordered;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.util.List;

/**
 * 【等保2.0 B2-B4】统一下载安全响应头。
 *
 * <p>风险：知识库/BI 的文件下载（xlsx/docx/pdf/zip）经网关直出时，浏览器按声明的
 * Content-Type 内联渲染；若对象存储里混入了可携带脚本的内容（历史脏数据、或上传侧被绕过），
 * 就成了存储型 XSS，可窃取同源会话。
 *
 * <p>措施：
 * <ul>
 *   <li>{@code X-Content-Type-Options: nosniff} —— 禁止浏览器嗅探改写类型；</li>
 *   <li>下载类 Content-Type 且响应未显式声明 disposition 时，补
 *       {@code Content-Disposition: attachment}，强制落盘而不是内联打开；</li>
 *   <li>{@code Content-Security-Policy: sandbox} —— 即便被内联，也剥夺脚本执行能力。</li>
 * </ul>
 *
 * <p>不放宽 JSON / SSE：接口响应与流式推送不受影响。
 */
//@AI-GEN:2026-11-29 [FIX] by [GLM] CHB ADV-152 Sonar：S109 魔法值常量化（过滤器优先级 -200）；S5612 空泛 catch 属 ADV-152 范围外跳过
@Slf4j
@Component
public class DownloadSecurityHeaderFilter implements GlobalFilter, Ordered {

    /** 需要强制落盘的响应类型 */
    private static final List<String> DOWNLOAD_TYPES = List.of(
            "application/pdf",
            "application/msword",
            "application/vnd.openxmlformats-officedocument",
            "application/vnd.ms-excel",
            "application/vnd.ms-powerpoint",
            "application/zip",
            "application/octet-stream",
            "application/x-yaml",
            "application/xml",
            "text/csv",
            "text/plain"
    );

    /** 过滤器优先级：在日志/加密过滤器之前设定头，保证 beforeCommit 顺序稳定（S109 常量化） */
    private static final int ORDER_BEFORE_LOG_AND_ENCRYPTION = -200;

    @Override
    public Mono<Void> filter(ServerWebExchange exchange, GatewayFilterChain chain) {
        HttpHeaders headers = exchange.getResponse().getHeaders();
        // nosniff 对所有响应生效（含错误响应），且不依赖具体类型
        headers.set("X-Content-Type-Options", "nosniff");

        exchange.getResponse().beforeCommit(() -> {
            MediaType contentType = exchange.getResponse().getHeaders().getContentType();
            if (contentType == null) {
                return Mono.empty();
            }
            String type = contentType.getType().toLowerCase(java.util.Locale.ROOT)
                    + "/" + contentType.getSubtype().toLowerCase(java.util.Locale.ROOT);
            boolean isDownload = DOWNLOAD_TYPES.stream().anyMatch(type::startsWith);
            if (isDownload) {
                HttpHeaders h = exchange.getResponse().getHeaders();
                if (h.getFirst(HttpHeaders.CONTENT_DISPOSITION) == null) {
                    h.set(HttpHeaders.CONTENT_DISPOSITION, "attachment");
                }
                if (h.getFirst("Content-Security-Policy") == null) {
                    h.set("Content-Security-Policy", "sandbox");
                }
            }
            return Mono.empty();
        });
        return chain.filter(exchange);
    }

    @Override
    public int getOrder() {
        return ORDER_BEFORE_LOG_AND_ENCRYPTION;
    }
}
