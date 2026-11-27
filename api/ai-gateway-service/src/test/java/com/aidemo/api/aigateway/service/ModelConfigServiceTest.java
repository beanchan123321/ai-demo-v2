package com.aidemo.api.aigateway.service;

import com.aidemo.api.aigateway.dto.ModelConfigReq;
import com.aidemo.api.aigateway.dto.ModelConfigVO;
import com.aidemo.api.aigateway.entity.AiModelConfig;
import com.aidemo.api.aigateway.mapper.AiModelConfigMapper;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.id.SnowflakeIdGenerator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Base64;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ModelConfigServiceTest {

    @Mock
    private AiModelConfigMapper modelConfigMapper;

    @Mock
    private DynamicModelFactory dynamicModelFactory;

    private AesCryptoService aesCryptoService;
    private SnowflakeIdGenerator idGenerator;
    private ModelConfigService modelConfigService;

    @BeforeEach
    void setUp() {
        byte[] key = new byte[32];
        for (int i = 0; i < key.length; i++) {
            key[i] = (byte) (i + 1);
        }
        aesCryptoService = new AesCryptoService(Base64.getEncoder().encodeToString(key));
        idGenerator = new SnowflakeIdGenerator(1, 1);
        modelConfigService = new ModelConfigService(
                modelConfigMapper, aesCryptoService, dynamicModelFactory, idGenerator);
    }

    @Test
    void createShouldEncryptAndMaskApiKey() {
        ModelConfigReq req = new ModelConfigReq();
        req.setLogicCode("chat-default");
        req.setModelType("CHAT");
        req.setProvider("OPENAI_COMPATIBLE");
        req.setBaseUrl("https://api.deepseek.com");
        req.setApiKey("sk-test-secret-1234");
        req.setActualModelName("deepseek-chat");

        when(modelConfigMapper.selectByLogicCode(1L, "chat-default")).thenReturn(null);
        when(modelConfigMapper.selectById(anyLong(), eq(1L))).thenAnswer(inv -> {
            Long id = inv.getArgument(0);
            AiModelConfig saved = new AiModelConfig();
            saved.setId(id);
            saved.setTenantId(1L);
            saved.setLogicCode("chat-default");
            saved.setModelType("CHAT");
            saved.setProvider("OPENAI_COMPATIBLE");
            saved.setBaseUrl("https://api.deepseek.com");
            saved.setApiKeyEncrypted(aesCryptoService.encrypt("sk-test-secret-1234"));
            saved.setActualModelName("deepseek-chat");
            saved.setTimeoutMs(30000);
            saved.setIsEnabled(1);
            return saved;
        });

        ModelConfigVO vo = modelConfigService.create(1L, req);

        ArgumentCaptor<AiModelConfig> captor = ArgumentCaptor.forClass(AiModelConfig.class);
        verify(modelConfigMapper).insert(captor.capture());
        assertNotEquals("sk-test-secret-1234", captor.getValue().getApiKeyEncrypted());
        assertEquals("sk-test-secret-1234", aesCryptoService.decrypt(captor.getValue().getApiKeyEncrypted()));
        assertEquals("sk-****1234", vo.getApiKeyMasked());
        verify(dynamicModelFactory).evict(1L, "chat-default");
    }

    @Test
    void updateWithBlankKeyShouldKeepOriginalEncryptedKeyAndEvictCache() {
        String originalEncrypted = aesCryptoService.encrypt("sk-original-9999");
        AiModelConfig existing = new AiModelConfig();
        existing.setId(100L);
        existing.setTenantId(1L);
        existing.setLogicCode("chat-default");
        existing.setModelType("CHAT");
        existing.setProvider("OPENAI_COMPATIBLE");
        existing.setBaseUrl("https://api.deepseek.com");
        existing.setApiKeyEncrypted(originalEncrypted);
        existing.setActualModelName("deepseek-chat");
        existing.setTimeoutMs(30000);
        existing.setIsEnabled(1);

        when(modelConfigMapper.selectById(100L, 1L)).thenReturn(existing);

        ModelConfigReq req = new ModelConfigReq();
        req.setLogicCode("chat-default");
        req.setModelType("CHAT");
        req.setProvider("OPENAI_COMPATIBLE");
        req.setBaseUrl("https://api.openai.com");
        req.setApiKey("");
        req.setActualModelName("gpt-4o-mini");

        ModelConfigVO vo = modelConfigService.update(1L, 100L, req);

        verify(modelConfigMapper).update(argThat(e -> originalEncrypted.equals(e.getApiKeyEncrypted())));
        verify(dynamicModelFactory).evict(1L, "chat-default");
        assertEquals("sk-****9999", vo.getApiKeyMasked());
        assertEquals("gpt-4o-mini", vo.getActualModelName());
    }

    @Test
    void deleteAndToggleStatusShouldEvictCache() {
        AiModelConfig existing = new AiModelConfig();
        existing.setId(200L);
        existing.setTenantId(1L);
        existing.setLogicCode("embed-default");
        existing.setApiKeyEncrypted(aesCryptoService.encrypt("sk-embed-5678"));
        when(modelConfigMapper.selectById(200L, 1L)).thenReturn(existing);

        modelConfigService.updateStatus(1L, 200L, 0);
        verify(modelConfigMapper).updateEnabled(200L, 1L, 0);
        verify(dynamicModelFactory).evict(1L, "embed-default");

        modelConfigService.delete(1L, 200L);
        verify(modelConfigMapper).softDelete(200L, 1L);
        verify(dynamicModelFactory, times(2)).evict(1L, "embed-default");
    }

    @Test
    void listShouldReturnMaskedKeys() {
        AiModelConfig cfg = new AiModelConfig();
        cfg.setId(1L);
        cfg.setTenantId(1L);
        cfg.setLogicCode("chat-default");
        cfg.setApiKeyEncrypted(aesCryptoService.encrypt("sk-abcd1234"));
        when(modelConfigMapper.selectList(1L, null, null)).thenReturn(List.of(cfg));

        List<ModelConfigVO> result = modelConfigService.list(1L, null, null);
        assertEquals(1, result.size());
        assertEquals("sk-****1234", result.getFirst().getApiKeyMasked());
    }

    @Test
    void createWithoutApiKeyForOpenAiCompatibleShouldThrow() {
        ModelConfigReq req = new ModelConfigReq();
        req.setLogicCode("chat-default");
        req.setModelType("CHAT");
        req.setProvider("OPENAI_COMPATIBLE");
        req.setBaseUrl("https://api.deepseek.com");
        req.setActualModelName("deepseek-chat");
        when(modelConfigMapper.selectByLogicCode(1L, "chat-default")).thenReturn(null);

        assertThrows(BusinessException.class, () -> modelConfigService.create(1L, req));
    }
}
