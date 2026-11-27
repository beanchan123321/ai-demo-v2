package com.aidemo.api.aigateway.service;

import com.aidemo.api.aigateway.entity.AiModelConfig;
import com.aidemo.api.aigateway.mapper.AiModelConfigMapper;
import com.aidemo.common.exception.BusinessException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Base64;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class DynamicModelFactoryTest {

    @Mock
    private AiModelConfigMapper modelConfigMapper;

    private AesCryptoService aesCryptoService;
    private DynamicModelFactory factory;

    @BeforeEach
    void setUp() {
        byte[] key = new byte[32];
        aesCryptoService = new AesCryptoService(Base64.getEncoder().encodeToString(key));
        factory = new DynamicModelFactory(modelConfigMapper, aesCryptoService);
    }

    @Test
    void getChatAndEmbeddingModelShouldCacheAndEvictProperly() {
        AiModelConfig chatCfg = new AiModelConfig();
        chatCfg.setTenantId(1L);
        chatCfg.setLogicCode("chat-default");
        chatCfg.setModelType("CHAT");
        chatCfg.setProvider("OPENAI_COMPATIBLE");
        chatCfg.setBaseUrl("https://api.deepseek.com");
        chatCfg.setApiKeyEncrypted(aesCryptoService.encrypt("sk-chat-1111"));
        chatCfg.setActualModelName("deepseek-chat");
        chatCfg.setTimeoutMs(10000);
        chatCfg.setIsEnabled(1);

        AiModelConfig embedCfg = new AiModelConfig();
        embedCfg.setTenantId(1L);
        embedCfg.setLogicCode("embed-default");
        embedCfg.setModelType("EMBEDDING");
        embedCfg.setProvider("OPENAI_COMPATIBLE");
        embedCfg.setBaseUrl("https://dashscope.aliyuncs.com/compatible-mode/v1");
        embedCfg.setApiKeyEncrypted(aesCryptoService.encrypt("sk-embed-2222"));
        embedCfg.setActualModelName("text-embedding-v3");
        embedCfg.setTimeoutMs(10000);
        embedCfg.setIsEnabled(1);

        when(modelConfigMapper.selectByLogicCode(1L, "chat-default")).thenReturn(chatCfg);
        when(modelConfigMapper.selectByLogicCode(1L, "embed-default")).thenReturn(embedCfg);

        var chat1 = factory.getChatModel(1L, "chat-default");
        var chat2 = factory.getChatModel(1L, "chat-default");
        assertSame(chat1, chat2);
        assertTrue(factory.isChatCached(1L, "chat-default"));

        var embed1 = factory.getEmbeddingModel(1L, "embed-default");
        assertNotNull(embed1.model());
        assertTrue(factory.isEmbeddingCached(1L, "embed-default"));

        factory.evict(1L, "chat-default");
        assertFalse(factory.isChatCached(1L, "chat-default"));
        var chat3 = factory.getChatModel(1L, "chat-default");
        assertNotSame(chat1, chat3);
        verify(modelConfigMapper, times(2)).selectByLogicCode(1L, "chat-default");
    }

    @Test
    void disabledOrMissingModelShouldThrow() {
        when(modelConfigMapper.selectByLogicCode(1L, "missing")).thenReturn(null);
        assertThrows(BusinessException.class, () -> factory.getChatModel(1L, "missing"));

        AiModelConfig disabled = new AiModelConfig();
        disabled.setTenantId(1L);
        disabled.setLogicCode("chat-off");
        disabled.setModelType("CHAT");
        disabled.setIsEnabled(0);
        when(modelConfigMapper.selectByLogicCode(1L, "chat-off")).thenReturn(disabled);
        assertThrows(BusinessException.class, () -> factory.getChatModel(1L, "chat-off"));
    }
}
