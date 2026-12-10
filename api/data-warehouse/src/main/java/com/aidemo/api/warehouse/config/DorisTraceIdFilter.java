package com.aidemo.api.warehouse.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * 将请求头 {@code X-Trace-Id} 透传至 {@link DorisReadOnlyJdbcClient}，用于取消在途 Doris SQL 查询。
 */
@Component
public class DorisTraceIdFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(HttpServletRequest request,
                                    HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        String traceId = request.getHeader("X-Trace-Id");
        DorisReadOnlyJdbcClient.setTraceId(traceId);
        try {
            filterChain.doFilter(request, response);
        } finally {
            DorisReadOnlyJdbcClient.clearTraceId();
        }
    }
}
