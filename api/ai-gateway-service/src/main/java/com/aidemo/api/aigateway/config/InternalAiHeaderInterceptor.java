package com.aidemo.api.aigateway.config;

import com.aidemo.common.exception.BusinessException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * 内部 AI 调用请求头校验拦截器：强制校验 X-Tenant-Id、X-Caller-Service、X-Biz-Scene。
 */
@Slf4j
@Component
public class InternalAiHeaderInterceptor implements HandlerInterceptor {

    private static final int ERR_CODE_BAD_REQUEST = 400;
    private static final String LOG_MISSING_HEADER = "内部AI调用缺少必填请求头: header={}, uri={}";

    public static final String HEADER_TENANT_ID = "X-Tenant-Id";
    public static final String HEADER_CALLER_SERVICE = "X-Caller-Service";
    public static final String HEADER_BIZ_SCENE = "X-Biz-Scene";

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        String tenantId = request.getHeader(HEADER_TENANT_ID);

        if (!StringUtils.hasText(tenantId)) {
            log.warn(LOG_MISSING_HEADER, HEADER_TENANT_ID, request.getRequestURI());
            throw new BusinessException(ERR_CODE_BAD_REQUEST, "缺少必填请求头: " + HEADER_TENANT_ID);
        }
        try {
            Long.parseLong(tenantId.trim());
        } catch (NumberFormatException ex) {
            log.warn("内部AI调用 X-Tenant-Id 格式非法: uri={}", request.getRequestURI());
            throw new BusinessException(ERR_CODE_BAD_REQUEST, "请求头 X-Tenant-Id 格式非法");
        }
        String callerService = request.getHeader(HEADER_CALLER_SERVICE);
        if (!StringUtils.hasText(callerService)) {
            log.warn(LOG_MISSING_HEADER, HEADER_CALLER_SERVICE, request.getRequestURI());
            throw new BusinessException(ERR_CODE_BAD_REQUEST, "缺少必填请求头: " + HEADER_CALLER_SERVICE);
        }
        String bizScene = request.getHeader(HEADER_BIZ_SCENE);
        if (!StringUtils.hasText(bizScene)) {
            log.warn(LOG_MISSING_HEADER, HEADER_BIZ_SCENE, request.getRequestURI());
            throw new BusinessException(ERR_CODE_BAD_REQUEST, "缺少必填请求头: " + HEADER_BIZ_SCENE);
        }
        return true;
    }
}
