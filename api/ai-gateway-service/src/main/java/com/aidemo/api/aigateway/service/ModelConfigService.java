package com.aidemo.api.aigateway.service;

import com.aidemo.api.aigateway.dto.ModelConfigReq;
import com.aidemo.api.aigateway.dto.ModelConfigVO;
import com.aidemo.api.aigateway.entity.AiModelConfig;
import com.aidemo.api.aigateway.mapper.AiModelConfigMapper;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.id.SnowflakeIdGenerator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.util.List;

/**
 * 动态模型配置管理服务（增删改查、启停、API Key 加密与脱敏、缓存失效）。
 */
@Service
@RequiredArgsConstructor
public class ModelConfigService {

    private final AiModelConfigMapper modelConfigMapper;
    private final AesCryptoService aesCryptoService;
    private final DynamicModelFactory dynamicModelFactory;
    private final SnowflakeIdGenerator idGenerator;

    public List<ModelConfigVO> list(Long tenantId, String modelType, String keyword) {
        return modelConfigMapper.selectList(tenantId, modelType, keyword)
                .stream()
                .map(this::toVO)
                .toList();
    }

    public ModelConfigVO getById(Long tenantId, Long id) {
        AiModelConfig existing = requireExisting(tenantId, id);
        return toVO(existing);
    }

    public ModelConfigVO create(Long tenantId, ModelConfigReq req) {
        AiModelConfig dup = modelConfigMapper.selectByLogicCode(tenantId, req.getLogicCode());
        if (dup != null) {
            throw new BusinessException(409, "逻辑模型编码已存在: " + req.getLogicCode());
        }
        if (!"OLLAMA".equalsIgnoreCase(req.getProvider()) && !StringUtils.hasText(req.getApiKey())) {
            throw new BusinessException(400, "新增模型配置时 API Key 不能为空");
        }
        AiModelConfig entity = new AiModelConfig();
        entity.setId(idGenerator.nextId());
        entity.setTenantId(tenantId);
        entity.setLogicCode(req.getLogicCode().trim());
        entity.setModelType(req.getModelType().trim());
        entity.setProvider(req.getProvider().trim());
        entity.setBaseUrl(req.getBaseUrl().trim());
        entity.setApiKeyEncrypted(StringUtils.hasText(req.getApiKey())
                ? aesCryptoService.encrypt(req.getApiKey().trim())
                : "");
        entity.setActualModelName(req.getActualModelName().trim());
        entity.setTimeoutMs(req.getTimeoutMs() != null ? req.getTimeoutMs() : 30000);
        entity.setIsEnabled(req.getIsEnabled() != null ? req.getIsEnabled() : 1);
        modelConfigMapper.insert(entity);
        dynamicModelFactory.evict(tenantId, entity.getLogicCode());
        return toVO(modelConfigMapper.selectById(entity.getId(), tenantId));
    }

    public ModelConfigVO update(Long tenantId, Long id, ModelConfigReq req) {
        AiModelConfig existing = requireExisting(tenantId, id);
        String oldLogicCode = existing.getLogicCode();
        String newLogicCode = req.getLogicCode().trim();
        if (!oldLogicCode.equals(newLogicCode)) {
            AiModelConfig dup = modelConfigMapper.selectByLogicCode(tenantId, newLogicCode);
            if (dup != null) {
                throw new BusinessException(409, "逻辑模型编码已存在: " + newLogicCode);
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
        existing.setTimeoutMs(req.getTimeoutMs() != null ? req.getTimeoutMs() : 30000);
        existing.setIsEnabled(req.getIsEnabled() != null ? req.getIsEnabled() : existing.getIsEnabled());
        modelConfigMapper.update(existing);

        dynamicModelFactory.evict(tenantId, oldLogicCode);
        if (!oldLogicCode.equals(newLogicCode)) {
            dynamicModelFactory.evict(tenantId, newLogicCode);
        }
        return toVO(modelConfigMapper.selectById(id, tenantId));
    }

    public void updateStatus(Long tenantId, Long id, Integer isEnabled) {
        AiModelConfig existing = requireExisting(tenantId, id);
        int flag = Integer.valueOf(1).equals(isEnabled) ? 1 : 0;
        modelConfigMapper.updateEnabled(id, tenantId, flag);
        dynamicModelFactory.evict(tenantId, existing.getLogicCode());
    }

    public void delete(Long tenantId, Long id) {
        AiModelConfig existing = requireExisting(tenantId, id);
        modelConfigMapper.softDelete(id, tenantId);
        dynamicModelFactory.evict(tenantId, existing.getLogicCode());
    }

    private AiModelConfig requireExisting(Long tenantId, Long id) {
        AiModelConfig existing = modelConfigMapper.selectById(id, tenantId);
        if (existing == null) {
            throw new BusinessException(404, "模型配置不存在");
        }
        return existing;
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
