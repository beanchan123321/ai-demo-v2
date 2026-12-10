package com.aidemo.api.kb.internal.semantic;

import com.aidemo.common.annotation.OperationLog;
import com.aidemo.common.auth.InternalAuthToken;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.result.Result;
import com.aidemo.common.util.ServletRequestUtil;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 语义层混合检索内部接口（独立于 {@code bizScene=SEMANTIC_LAYER}）。
 *
 * <p>复用 {@code X-Internal-Token} + 身份签名头鉴权，底层操作独立 Collection/Index
 * （{@code sem_meta_vec} / {@code sem_meta_idx}），与知识库文档/Wiki 检索零耦合。
 */
@Slf4j
@RestController
@RequestMapping("/internal/kb/semantic-index")
@RequiredArgsConstructor
@OperationLog(module = "知识库内部接口", operation = "语义元数据混合索引")
public class InternalKbSemanticController {

    private final SemanticLayerStoreService storeService;

    @Value("${kb.tenant.default-id:1}")
    private long defaultTenantId;

    @OperationLog(module = "知识库内部接口", operation = "写入语义元数据索引", description = "SEMANTIC_LAYER 独立 Milvus/ES 批量 Upsert")
    @PostMapping("/upsert")
    public Result<Integer> upsert(@Valid @RequestBody SemanticIndexDtos.UpsertReq req,
                                  HttpServletRequest request) {
        verifyInternalCaller(request, req.bizScene());
        long tenantId = resolveTenantId(request);
        return Result.success(storeService.upsert(tenantId, req.docs()));
    }

    @OperationLog(module = "知识库内部接口", operation = "删除语义元数据索引", description = "SEMANTIC_LAYER 独立 Milvus/ES 批量 Delete")
    @PostMapping("/delete")
    public Result<Integer> delete(@Valid @RequestBody SemanticIndexDtos.DeleteReq req,
                                  HttpServletRequest request) {
        verifyInternalCaller(request, req.bizScene());
        return Result.success(storeService.delete(req.docIds()));
    }

    @OperationLog(module = "知识库内部接口", operation = "混合检索语义元数据", description = "SEMANTIC_LAYER Milvus+ES RRF 混合召回")
    @PostMapping("/search")
    public Result<SemanticIndexDtos.SearchResp> search(@Valid @RequestBody SemanticIndexDtos.SearchReq req,
                                                       HttpServletRequest request) {
        verifyInternalCaller(request, req.bizScene());
        long tenantId = resolveTenantId(request);
        return Result.success(storeService.search(tenantId, req));
    }

    private void verifyInternalCaller(HttpServletRequest request, String bizScene) {
        if (InternalAuthToken.isConfigured() && !InternalAuthToken.matches(request.getHeader("X-Internal-Token"))) {
            throw new BusinessException(401, "缺少或无效的内部服务令牌");
        }
        Long operatorId = ServletRequestUtil.getOperatorId(request);
        if (operatorId == null) {
            throw new BusinessException(401, "缺少或无效的内部身份签名");
        }
        if (bizScene == null || !SemanticIndexDtos.BIZ_SCENE_SEMANTIC_LAYER.equalsIgnoreCase(bizScene.trim())) {
            throw new BusinessException(400, "bizScene 必须为 SEMANTIC_LAYER");
        }
    }

    private long resolveTenantId(HttpServletRequest request) {
        String raw = request.getHeader("X-Tenant-Id");
        if (raw == null || raw.isBlank()) {
            return defaultTenantId > 0 ? defaultTenantId : 1L;
        }
        try {
            long parsed = Long.parseLong(raw.trim());
            return parsed > 0 ? parsed : (defaultTenantId > 0 ? defaultTenantId : 1L);
        } catch (NumberFormatException ex) {
            return defaultTenantId > 0 ? defaultTenantId : 1L;
        }
    }
}
