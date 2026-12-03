package com.aidemo.api.kb.internal.controller;

import com.aidemo.api.kb.internal.mapper.KbInternalAssetMapper;
import com.aidemo.common.annotation.OperationLog;
import com.aidemo.common.auth.InternalAuthToken;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.result.Result;
import com.aidemo.common.util.ServletRequestUtil;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Locale;

/**
 * 知识库服务内部协同接口（供 ontology-service 漂移检测调用）。
 */
@Slf4j
@RestController
@RequestMapping("/internal/kb")
@RequiredArgsConstructor
@OperationLog(module = "知识库内部接口", operation = "内部资产校验")
public class InternalKbController {

    private final KbInternalAssetMapper assetMapper;

    @Value("${kb.tenant.default-id:1}")
    private long defaultTenantId;

    @OperationLog(module = "知识库内部接口", operation = "校验知识资产有效性", description = "校验空间/文档/Wiki是否存在且处于有效状态")
    @PostMapping("/asset-exists")
    public Result<Boolean> checkAssetExists(@Valid @RequestBody AssetExistsReq req, HttpServletRequest request) {
        verifyInternalCaller(request);
        long tenantId = resolveTenantId(request);
        long targetId = req.getTargetId();
        if (targetId <= 0) {
            return Result.success(false);
        }
        String normalizedType = req.getTargetType().trim().toUpperCase(Locale.ROOT);
        boolean exists = switch (normalizedType) {
            case "KB_SPACE" -> assetMapper.countActiveBase(tenantId, targetId) > 0;
            case "KB_DOCUMENT" -> assetMapper.countActiveDocument(tenantId, targetId) > 0;
            case "KB_WIKI" -> assetMapper.countActiveWiki(tenantId, targetId) > 0;
            default -> false;
        };
        log.debug("知识资产漂移校验: tenantId={}, targetType={}, targetId={}, exists={}",
                tenantId, normalizedType, targetId, exists);
        return Result.success(exists);
    }

    private void verifyInternalCaller(HttpServletRequest request) {
        if (InternalAuthToken.isConfigured()) {
            String token = request.getHeader("X-Internal-Token");
            if (!InternalAuthToken.matches(token)) {
                throw new BusinessException(401, "缺少或无效的内部服务令牌");
            }
        }
        Long operatorId = ServletRequestUtil.getOperatorId(request);
        if (operatorId == null) {
            throw new BusinessException(401, "缺少或无效的内部身份签名");
        }
    }

    private long resolveTenantId(HttpServletRequest request) {
        String raw = request.getHeader("X-Tenant-Id");
        if (raw == null || raw.isBlank()) {
            return defaultTenantId > 0 ? defaultTenantId : 1L;
        }
        try {
            long parsed = Long.parseLong(raw.trim());
            if (parsed <= 0) {
                throw new BusinessException(400, "X-Tenant-Id 非法");
            }
            return parsed;
        } catch (NumberFormatException ex) {
            throw new BusinessException(400, "X-Tenant-Id 非法");
        }
    }

    @Data
    public static class AssetExistsReq {
        @NotBlank(message = "targetType 不能为空")
        private String targetType;
        @NotNull(message = "targetId 不能为空")
        private Long targetId;
    }
}
