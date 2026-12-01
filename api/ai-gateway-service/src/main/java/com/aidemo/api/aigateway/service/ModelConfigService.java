package com.aidemo.api.aigateway.service;

import com.aidemo.api.aigateway.dto.ModelConfigReq;
import com.aidemo.api.aigateway.dto.ModelConfigVO;
import com.aidemo.api.aigateway.entity.AiModelConfig;
import com.aidemo.api.aigateway.mapper.AiModelConfigMapper;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.id.SnowflakeIdGenerator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.net.HttpURLConnection;
import java.net.URI;
import java.util.List;
import java.util.Map;

/**
 * 动态模型配置管理服务（增删改查、启停、API Key 加密与脱敏、缓存失效）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ModelConfigService {

    private static final int ERR_CODE_CONFLICT = 409;
    private static final int ERR_CODE_BAD_REQUEST = 400;
    private static final int ERR_CODE_NOT_FOUND = 404;
    private static final int DEFAULT_TIMEOUT_MS = 30000;

    private final AiModelConfigMapper modelConfigMapper;
    private final AesCryptoService aesCryptoService;
    private final DynamicModelFactory dynamicModelFactory;
    private final SnowflakeIdGenerator idGenerator;

    /**
     * 分页查询模型配置列表（按租户隔离，支持类型与关键字过滤）。
     *
     * @param tenantId 租户 ID
     * @param modelType 模型类型过滤（可空）
     * @param keyword 关键字过滤（可空）
     * @return 配置 VO 列表
     */
    public List<ModelConfigVO> list(Long tenantId, String modelType, String keyword) {
        return modelConfigMapper.selectList(tenantId, modelType, keyword)
                .stream()
                .map(this::toVO)
                .toList();
    }

    /**
     * 按 ID 查询模型配置详情。
     *
     * @param tenantId 租户 ID
     * @param id 配置 ID
     * @return 配置 VO
     */
    public ModelConfigVO getById(Long tenantId, Long id) {
        AiModelConfig existing = requireExisting(tenantId, id);
        return toVO(existing);
    }

    /**
     * 新增模型配置，API Key 加密落库并失效缓存。
     *
     * @param tenantId 租户 ID
     * @param req 请求参数
     * @return 新建配置 VO
     */
    public ModelConfigVO create(Long tenantId, ModelConfigReq req) {
        AiModelConfig dup = modelConfigMapper.selectByLogicCode(tenantId, req.getLogicCode());
        if (dup != null) {
            throw new BusinessException(ERR_CODE_CONFLICT, "逻辑模型编码已存在: " + req.getLogicCode());
        }
        if (!"OLLAMA".equalsIgnoreCase(req.getProvider()) && !StringUtils.hasText(req.getApiKey())) {
            throw new BusinessException(ERR_CODE_BAD_REQUEST, "新增模型配置时 API Key 不能为空");
        }
        AiModelConfig entity = new AiModelConfig();
        entity.setId(idGenerator.nextId());
        entity.setTenantId(tenantId);
        entity.setLogicCode(req.getLogicCode().trim());
        entity.setModelType(req.getModelType().trim());
        entity.setProvider(req.getProvider().trim());
        entity.setBaseUrl(req.getBaseUrl().trim());
        entity.setApiKeyEncrypted(resolveEncryptedApiKey(req.getApiKey()));
        entity.setActualModelName(req.getActualModelName().trim());
        entity.setTimeoutMs(resolveTimeoutMs(req.getTimeoutMs()));
        entity.setIsEnabled(resolveEnabledFlag(req.getIsEnabled(), 1));
        modelConfigMapper.insert(entity);
        dynamicModelFactory.evict(tenantId, entity.getLogicCode());
        log.info("新增动态模型配置: tenantId={}, id={}, logicCode={}, modelType={}, provider={}",
                tenantId, entity.getId(), entity.getLogicCode(), entity.getModelType(), entity.getProvider());
        return toVO(modelConfigMapper.selectById(entity.getId(), tenantId));
    }

    /**
     * 更新模型配置，逻辑编码变更时校验重复并双端失效缓存。
     *
     * @param tenantId 租户 ID
     * @param id 配置 ID
     * @param req 请求参数
     * @return 更新后配置 VO
     */
    public ModelConfigVO update(Long tenantId, Long id, ModelConfigReq req) {
        AiModelConfig existing = requireExisting(tenantId, id);
        String oldLogicCode = existing.getLogicCode();
        String newLogicCode = req.getLogicCode().trim();
        if (!oldLogicCode.equals(newLogicCode)) {
            AiModelConfig dup = modelConfigMapper.selectByLogicCode(tenantId, newLogicCode);
            if (dup != null) {
                throw new BusinessException(ERR_CODE_CONFLICT, "逻辑模型编码已存在: " + newLogicCode);
            }
        }
        existing.setLogicCode(newLogicCode);
        existing.setModelType(req.getModelType().trim());
        existing.setProvider(req.getProvider().trim());
        existing.setBaseUrl(req.getBaseUrl().trim());
        if (StringUtils.hasText(req.getApiKey())) {
            existing.setApiKeyEncrypted(aesCryptoService.encrypt(req.getApiKey().trim()));
        }
        existing.setActualModelName(req.getActualModelName().trim());
        existing.setTimeoutMs(resolveTimeoutMs(req.getTimeoutMs()));
        existing.setIsEnabled(resolveEnabledFlag(req.getIsEnabled(), existing.getIsEnabled()));
        modelConfigMapper.update(existing);

        dynamicModelFactory.evict(tenantId, oldLogicCode);
        if (!oldLogicCode.equals(newLogicCode)) {
            dynamicModelFactory.evict(tenantId, newLogicCode);
        }
        return toVO(modelConfigMapper.selectById(id, tenantId));
    }

    /**
     * 启用/停用模型配置并失效缓存。
     *
     * @param tenantId 租户 ID
     * @param id 配置 ID
     * @param isEnabled 1 启用 / 0 停用
     */
    public void updateStatus(Long tenantId, Long id, Integer isEnabled) {
        AiModelConfig existing = requireExisting(tenantId, id);
        int flag = resolveStatusFlag(isEnabled);
        modelConfigMapper.updateEnabled(id, tenantId, flag);
        dynamicModelFactory.evict(tenantId, existing.getLogicCode());
    }

    /**
     * 软删除模型配置并失效缓存。
     *
     * @param tenantId 租户 ID
     * @param id 配置 ID
     */
    public void delete(Long tenantId, Long id) {
        AiModelConfig existing = requireExisting(tenantId, id);
        modelConfigMapper.softDelete(id, tenantId);
        dynamicModelFactory.evict(tenantId, existing.getLogicCode());
    }

    private AiModelConfig requireExisting(Long tenantId, Long id) {
        AiModelConfig existing = modelConfigMapper.selectById(id, tenantId);
        if (existing == null) {
            throw new BusinessException(ERR_CODE_NOT_FOUND, "模型配置不存在");
        }
        return existing;
    }

    private static int resolveTimeoutMs(Integer timeoutMs) {
        if (timeoutMs == null) {
            return DEFAULT_TIMEOUT_MS;
        }
        return timeoutMs;
    }

    private String resolveEncryptedApiKey(String apiKey) {
        if (StringUtils.hasText(apiKey)) {
            return aesCryptoService.encrypt(apiKey.trim());
        }
        return "";
    }

    private static Integer resolveEnabledFlag(Integer requested, Integer fallback) {
        if (requested == null) {
            return fallback;
        }
        return requested;
    }

    private static int resolveStatusFlag(Integer isEnabled) {
        if (Integer.valueOf(1).equals(isEnabled)) {
            return 1;
        }
        return 0;
    }

    public Map<String, Object> testConnection(Long tenantId, Long id) {
        AiModelConfig entity = requireExisting(tenantId, id);
        if (!Integer.valueOf(1).equals(entity.getIsEnabled())) {
            throw new BusinessException(ERR_CODE_BAD_REQUEST, "模型已停用，请先启用后再测试连通性");
        }
        long start = System.currentTimeMillis();
        try {
            String type = entity.getModelType() == null ? "" : entity.getModelType().trim().toUpperCase();
            if ("EMBEDDING".equals(type)) {
                var entry = dynamicModelFactory.getEmbeddingModel(tenantId, entity.getLogicCode());
                entry.model().embed("ping");
            } else if ("RERANK".equals(type)) {
                var target = dynamicModelFactory.getRerankTarget(tenantId, entity.getLogicCode());
                HttpURLConnection conn = (HttpURLConnection) URI.create(target.baseUrl()).toURL().openConnection();
                conn.setRequestMethod("HEAD");
                conn.setConnectTimeout(5000);
                conn.setReadTimeout(5000);
                conn.connect();
                conn.disconnect();
            } else {
                var entry = dynamicModelFactory.getChatModel(tenantId, entity.getLogicCode());
                entry.model().call("ping");
            }
            long latency = System.currentTimeMillis() - start;
            return Map.of("reachable", true, "latencyMs", latency, "message", "连通性测试成功");
        } catch (Exception ex) {
            long latency = System.currentTimeMillis() - start;
            String rawMsg = ex.getMessage() != null ? ex.getMessage() : "连接失败";
            String safeMsg = rawMsg.replaceAll("(sk-[A-Za-z0-9_-]{8,}|Bearer\\s+[A-Za-z0-9._-]+)", "[MASKED]");
            return Map.of("reachable", false, "latencyMs", latency, "message", safeMsg);
        }
    }

    private ModelConfigVO toVO(AiModelConfig entity) {
        if (entity == null) {
            return null;
        }
        ModelConfigVO vo = new ModelConfigVO();
        vo.setId(entity.getId());
        vo.setTenantId(entity.getTenantId());
        vo.setLogicCode(entity.getLogicCode());
        vo.setModelType(entity.getModelType());
        vo.setProvider(entity.getProvider());
        vo.setBaseUrl(entity.getBaseUrl());
        String plain = aesCryptoService.decrypt(entity.getApiKeyEncrypted());
        vo.setApiKeyMasked(aesCryptoService.mask(plain));
        vo.setActualModelName(entity.getActualModelName());
        vo.setTimeoutMs(entity.getTimeoutMs());
        vo.setIsEnabled(entity.getIsEnabled());
        vo.setCreatedAt(entity.getCreatedAt());
        vo.setUpdatedAt(entity.getUpdatedAt());
        return vo;
    }
}
