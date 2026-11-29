package com.aidemo.gateway.handler;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.webflux.error.ErrorWebExceptionHandler;
import org.springframework.cloud.gateway.support.NotFoundException;
import org.springframework.core.annotation.Order;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Mono;

import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeoutException;

/**
 * 网关统一异常响应处理器（渗透测试-错误信息泄露整改）
 *
 * <p>网关默认的 {@code DefaultErrorWebExceptionHandler} 错误报文含 path/timestamp/requestId/
 * error 等内部信息，且负载均衡无实例时（{@code NotFoundException: "No servers available for
 * service: xxx"}）会泄露内部服务名。本处理器以 order=-2 优先接管所有未被捕获的异常，
 * 统一输出 Result 形状的友好 JSON（前端按 HTTP 状态码映射提示，亦可直接展示 message）：
 * <ul>
 *   <li>下游无实例 / 连接失败 → 503「服务暂时不可用，请稍后重试」；</li>
 *   <li>下游响应超时 → 504「服务响应超时，请稍后重试」；</li>
 *   <li>路由不存在 → 404「请求的资源不存在」；</li>
 *   <li>其余 → 500「系统繁忙，请稍后重试」。</li>
 * </ul>
 * 完整异常细节只进网关日志（routine 的无实例/超时打 WARN，避免告警噪声）。
 * 本处理器直接写响应、不经过滤链，响应保持明文，前端无加密头时按明文处理，天然兼容。
 */
//@AI-GEN:2026-11-29 [FIX] by [GLM] CHB ADV-152 Sonar：S1774 三元拆解 / S109 状态码常量化 / S2325 判定方法 static
@Slf4j
@Component
@Order(-2)
public class GatewayExceptionHandler implements ErrorWebExceptionHandler {

    /** ResponseStatusException 友好提示的状态码（S109 常量化） */
    private static final int STATUS_UNAUTHORIZED = 401;
    private static final int STATUS_FORBIDDEN = 403;
    private static final int STATUS_NOT_FOUND = 404;
    private static final int STATUS_METHOD_NOT_ALLOWED = 405;

    @Override
    public Mono<Void> handle(ServerWebExchange exchange, Throwable ex) {
        ServerHttpResponse response = exchange.getResponse();
        if (response.isCommitted()) {
            return Mono.error(ex);
        }

        String path = exchange.getRequest().getURI().getPath();
        HttpStatus status = HttpStatus.INTERNAL_SERVER_ERROR;
        String message = "系统繁忙，请稍后重试";

        if (isNoInstanceAvailable(ex)) {
            // LB 无实例：容器重启空窗/服务下线的 routine 场景，打 WARN。
            // 该场景的 NotFoundException 消息必含 "No servers available"/"Unable to find instance"，
            // 先于下方 NotFoundException 分支判定，保持 503 语义（返回 404 会让前端误判资源不存在）
            status = HttpStatus.SERVICE_UNAVAILABLE;
            message = "服务暂时不可用，请稍后重试";
            log.warn("网关转发失败(无可用实例): {} {}", ex.getMessage(), path);
        } else if (ex instanceof NotFoundException) {
            // 非 LB 语义的 NotFoundException（无匹配路由）回映射 404，
            // 不再无条件 503；完整异常细节只进网关日志，不回显内部服务名
            status = HttpStatus.NOT_FOUND;
            message = "请求的资源不存在";
            log.warn("网关路由不存在(NotFoundException): {} {}", ex.getMessage(), path);
        } else if (isTimeout(ex)) {
            status = HttpStatus.GATEWAY_TIMEOUT;
            message = "服务响应超时，请稍后重试";
            log.warn("网关转发超时: {} {}", ex.getMessage(), path);
        } else if (isConnectFailure(ex)) {
            status = HttpStatus.SERVICE_UNAVAILABLE;
            message = "服务暂时不可用，请稍后重试";
            log.warn("网关连接下游失败: {} {}", ex.getMessage(), path);
        } else if (ex instanceof ResponseStatusException rse) {
            // HttpStatus.resolve 只调一次（提升局部变量）；
            // 4xx 不再统一"请稍后重试"，401/403/405 给各自准确提示（404 在上方/此处均覆盖）
            int code = rse.getStatusCode().value();
            HttpStatus resolved = HttpStatus.resolve(code);
            if (resolved != null) {
                status = resolved;
            } else {
                status = HttpStatus.INTERNAL_SERVER_ERROR;
            }
            message = friendlyStatusMessage(code);
            log.warn("网关响应状态异常: status={} path={}", code, path);
        } else {
            // 未预期异常：细节只进网关日志
            log.error("网关未捕获异常: {}", path, ex);
        }

        response.setStatusCode(status);
        // 显式携带 charset=UTF-8：APPLICATION_JSON 默认不带 charset，
        // 个别客户端/中间盒按 ISO-8859-1 解码中文 message 会乱码
        response.getHeaders().setContentType(new MediaType(MediaType.APPLICATION_JSON, StandardCharsets.UTF_8));
        String body = String.format(
                "{\"code\":%d,\"message\":\"%s\",\"data\":null}", status.value(), message);
        DataBuffer buffer = response.bufferFactory().wrap(body.getBytes(StandardCharsets.UTF_8));
        return response.writeWith(Mono.just(buffer));
    }

    /**
     * 4xx 状态码 → 准确提示（400 以下/5xx 仍用通用文案，避免回显内部细节）。
     *
     * @param code 响应状态码
     * @return 该状态码对应的用户友好提示
     */
    private static String friendlyStatusMessage(int code) {
        return switch (code) {
            case STATUS_UNAUTHORIZED -> "未登录或登录已过期，请重新登录";
            case STATUS_FORBIDDEN -> "没有访问权限";
            case STATUS_NOT_FOUND -> "请求的资源不存在";
            case STATUS_METHOD_NOT_ALLOWED -> "请求方法不支持";
            default -> "请求处理失败，请稍后重试";
        };
    }

    /**
     * 判定是否负载均衡无可用实例（容器重启空窗/服务下线）
     *
     * @param ex 网关捕获的异常
     * @return true=LB 无实例场景
     */
    private static boolean isNoInstanceAvailable(Throwable ex) {
        String msg = ex.getMessage();
        return msg != null && (msg.contains("No servers available") || msg.contains("Unable to find instance"));
    }

    /**
     * 判定是否下游响应超时（TimeoutException 或消息含 timed out/timeout）
     *
     * @param ex 网关捕获的异常
     * @return true=超时场景
     */
    private static boolean isTimeout(Throwable ex) {
        if (ex instanceof TimeoutException) {
            return true;
        }
        String msg = ex.getMessage();
        return msg != null && (msg.contains("timed out") || msg.contains("timeout"));
    }

    /**
     * 判定是否连接下游失败（连接拒绝/连接重置）
     *
     * @param ex 网关捕获的异常
     * @return true=连接失败场景
     */
    private static boolean isConnectFailure(Throwable ex) {
        String msg = ex.getMessage();
        return msg != null && (msg.contains("Connection refused") || msg.contains("Connection reset"));
    }
}