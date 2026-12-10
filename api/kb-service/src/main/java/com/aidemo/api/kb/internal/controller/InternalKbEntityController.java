package com.aidemo.api.kb.internal.controller;

import com.aidemo.api.kb.common.tenant.TenantContext;
import com.aidemo.api.kb.retrieval.dto.EntityRecallDtos;
import com.aidemo.api.kb.retrieval.mapper.KbChunkEntityMapper;
import com.aidemo.api.kb.retrieval.pipeline.KbEntityRecallService;
import com.aidemo.common.annotation.OperationLog;
import com.aidemo.common.auth.InternalAuthToken;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.id.SnowflakeIdGenerator;
import com.aidemo.common.result.Result;
import com.aidemo.common.util.ServletRequestUtil;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 实体主键召回内部接口（供 ai-agent-service DAG 的 KB 节点调用）。
 * <p>身份沿用网关/内部签名；检索按调用者的租户与 ACL 角色做可见性过滤。
 */
@Slf4j
@RestController
@RequestMapping("/internal/kb")
@RequiredArgsConstructor
@OperationLog(module = "知识库内部接口", operation = "实体主键召回")
public class InternalKbEntityController {

    private static final String ID_KIND_PRIMARY_KEY = EntityRecallDtos.ID_KIND_PRIMARY_KEY;
    private static final int MAX_UPSERT_ROWS = 2000;

    private final KbEntityRecallService entityRecallService;
    private final KbChunkEntityMapper chunkEntityMapper;
    private final SnowflakeIdGenerator idGenerator;

    @Value("${kb.tenant.default-id:1}")
    private long defaultTenantId;

    @OperationLog(module = "知识库内部接口", operation = "实体主键召回", description = "ENTITY_RECALL_MODE：Wiki+BM25+Milvus 三路并集召回并去重实体主键")
    @PostMapping("/entity-recall")
    public Result<EntityRecallDtos.EntityRecallResult> entityRecall(@Valid @RequestBody EntityRecallReq req,
                                                                    HttpServletRequest request) {
        Long operatorId = verifyInternalCaller(request);
        long tenantId = resolveTenantId(request);
        Set<String> roles = parseRoles(request.getHeader("X-Acl-Roles"));
        TenantContext.set(new TenantContext.Ctx(tenantId, operatorId, roles));
        try {
            return Result.success(entityRecallService.recall(tenantId, roles,
                    new EntityRecallDtos.EntityRecallRequest(req.getKbId(), req.getQuery(), req.getEntityType(),
                            req.getTopK(), req.getBizEntity(), req.getIdKindHint())));
        } finally {
            TenantContext.clear();
        }
    }

    @OperationLog(module = "知识库内部接口", operation = "写入chunk实体映射", description = "由结构化数据源/摄取适配器推送 chunk 与实体主键的映射")
    @PostMapping("/chunk-entities/upsert")
    public Result<Integer> upsertChunkEntities(@Valid @RequestBody UpsertReq req, HttpServletRequest request) {
        verifyInternalCaller(request);
        long tenantId = resolveTenantId(request);
        List<KbChunkEntityMapper.InsertRow> rows = new ArrayList<>(req.getRows().size());
        for (UpsertRow r : req.getRows()) {
            rows.add(new KbChunkEntityMapper.InsertRow(idGenerator.nextId(), r.getKbId(), r.getDocId(), r.getChunkId(),
                    r.getEntityType().trim(), r.getEntityId().trim(),
                    r.getIdKind() == null || r.getIdKind().isBlank() ? ID_KIND_PRIMARY_KEY : r.getIdKind().trim()));
        }
        return Result.success(chunkEntityMapper.insertBatch(tenantId, rows));
    }

    private Long verifyInternalCaller(HttpServletRequest request) {
        if (InternalAuthToken.isConfigured() && !InternalAuthToken.matches(request.getHeader("X-Internal-Token"))) {
            throw new BusinessException(401, "缺少或无效的内部服务令牌");
        }
        Long operatorId = ServletRequestUtil.getOperatorId(request);
        if (operatorId == null) {
            throw new BusinessException(401, "缺少或无效的内部身份签名");
        }
        return operatorId;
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

    private static Set<String> parseRoles(String header) {
        if (header == null || header.isBlank()) {
            return Set.of();
        }
        Set<String> roles = new LinkedHashSet<>();
        Arrays.stream(header.split(",")).map(String::trim).filter(s -> !s.isEmpty()).forEach(roles::add);
        return Set.copyOf(roles);
    }

    @Data
    public static class EntityRecallReq {
        private Long kbId;
        @NotBlank(message = "query 不能为空")
        private String query;
        @NotBlank(message = "entityType 不能为空")
        private String entityType;
        @Min(value = 1, message = "topK 最小为 1")
        @Max(value = 1000, message = "topK 过大")
        private Integer topK;
        private String bizEntity;
        private String idKindHint;
    }

    @Data
    public static class UpsertReq {
        @NotEmpty(message = "rows 不能为空")
        @Size(max = MAX_UPSERT_ROWS, message = "单次最多 2000 行")
        @Valid
        private List<UpsertRow> rows;
    }

    @Data
    public static class UpsertRow {
        @NotNull(message = "kbId 不能为空")
        private Long kbId;
        @NotNull(message = "docId 不能为空")
        private Long docId;
        @NotNull(message = "chunkId 不能为空")
        private Long chunkId;
        @NotBlank(message = "entityType 不能为空")
        private String entityType;
        @NotBlank(message = "entityId 不能为空")
        private String entityId;
        private String idKind;
    }
}
