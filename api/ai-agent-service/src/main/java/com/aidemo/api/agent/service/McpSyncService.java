package com.aidemo.api.agent.service;

import com.aidemo.api.agent.config.TenantContext;
import com.aidemo.api.agent.entity.AiMcpServer;
import com.aidemo.api.agent.entity.AiToolRegistry;
import com.aidemo.api.agent.mapper.AiMcpServerMapper;
import com.aidemo.api.agent.mapper.AiToolRegistryMapper;
import com.aidemo.api.agent.config.AiAgentProperties.ErrorMessages;
import com.aidemo.common.auth.InternalAuthToken;
import com.aidemo.common.id.SnowflakeIdGenerator;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestClient;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Map;

/**
 * 标准 MCP Server 管理与动态 tools/list 同步服务（发现工具默认禁用、risk_level=WRITE）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class McpSyncService {

    private static final int GCM_IV_LEN = 12;
    private static final int GCM_TAG_BITS = 128;

    private final AiMcpServerMapper mcpMapper;
    private final AiToolRegistryMapper toolMapper;
    private final RestClient platformRestClient;
    private final SnowflakeIdGenerator idGenerator;
    private final ObjectMapper objectMapper;
    private final AgentErrorMessages errors;

    public record McpServerReq(Long id, String code, String name, String endpointUrl, String transport,
                               String authHeaderJson, Boolean enabled) {}

    public List<AiMcpServer> list(String keyword) {
        long tenantId = TenantContext.require().tenantId();
        List<AiMcpServer> list = mcpMapper.list(tenantId, keyword);
        list.forEach(s -> s.setAuthConfigEnc(null)); // 绝不明文回显鉴权凭据
        return list;
    }

    private static final String FIELD_RESULT = "result";
    private static final String FIELD_TOOLS = "tools";
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    public AiMcpServer save(McpServerReq req) {
        long tenantId = TenantContext.require().tenantId();
        if (req.code() == null || req.code().isBlank() || req.endpointUrl() == null || req.endpointUrl().isBlank()) {
            throw errors.error(400, ErrorMessages.MCP_CODE_ENDPOINT_REQUIRED);
        }
        String transport = "SSE".equalsIgnoreCase(req.transport()) ? "SSE" : "STREAMABLE_HTTP";
        String encAuth = (req.authHeaderJson() != null && !req.authHeaderJson().isBlank())
                ? encrypt(req.authHeaderJson()) : null;

        if (req.id() != null) {
            return updateExistingServer(tenantId, req, transport, encAuth);
        }

        if (mcpMapper.findByCode(tenantId, req.code().trim()) != null) {
            throw errors.error(400, ErrorMessages.MCP_CODE_EXISTS);
        }
        AiMcpServer entity = new AiMcpServer();
        entity.setId(idGenerator.nextId());
        entity.setTenantId(tenantId);
        entity.setCode(req.code().trim());
        entity.setName(req.name() != null ? req.name().trim() : req.code().trim());
        entity.setEndpointUrl(req.endpointUrl().trim());
        entity.setTransport(transport);
        entity.setAuthConfigEnc(encAuth);
        entity.setEnabled(req.enabled() == null || req.enabled());
        mcpMapper.insert(entity);
        entity.setAuthConfigEnc(null);
        log.info("注册 MCP Server: tenantId={}, id={}, code={}", tenantId, entity.getId(), entity.getCode());
        return entity;
    }

    private AiMcpServer updateExistingServer(long tenantId, McpServerReq req, String transport, String encAuth) {
        AiMcpServer existing = mcpMapper.findById(tenantId, req.id());
        if (existing == null) {
            throw errors.error(404, ErrorMessages.MCP_NOT_FOUND);
        }
        if (req.name() != null) {
            existing.setName(req.name().trim());
        }
        existing.setEndpointUrl(req.endpointUrl().trim());
        existing.setTransport(transport);
        if (encAuth != null) {
            existing.setAuthConfigEnc(encAuth);
        }
        existing.setEnabled(req.enabled() == null || req.enabled());
        mcpMapper.update(existing);
        existing.setAuthConfigEnc(null);
        log.info("更新 MCP Server: tenantId={}, id={}, code={}", tenantId, existing.getId(), existing.getCode());
        return existing;
    }

    public void delete(long id) {
        long tenantId = TenantContext.require().tenantId();
        if (mcpMapper.delete(tenantId, id) == 0) {
            throw errors.error(404, ErrorMessages.MCP_NOT_FOUND);
        }
    }

    @Transactional(rollbackFor = Exception.class)
    public List<AiToolRegistry> syncTools(long serverId) {
        long tenantId = TenantContext.require().tenantId();
        AiMcpServer server = mcpMapper.findById(tenantId, serverId);
        if (server == null) {
            throw errors.error(404, ErrorMessages.MCP_NOT_FOUND);
        }

        JsonNode toolsArray = fetchMcpToolsList(server);
        List<AiToolRegistry> synced = new ArrayList<>();
        for (JsonNode item : toolsArray) {
            String rawName = item.path("name").asText("");
            if (rawName.isBlank()) {
                continue;
            }
            String toolCode = "mcp_" + server.getCode() + "_" + rawName;
            AiToolRegistry tool = new AiToolRegistry();
            tool.setId(idGenerator.nextId());
            tool.setCode(toolCode.length() > 64 ? toolCode.substring(0, 64) : toolCode);
            tool.setName(rawName);
            tool.setDescription(item.path("description").asText(rawName));
            tool.setTargetService(server.getCode());
            tool.setHttpMethod("POST");
            tool.setEndpointPath(server.getEndpointUrl());
            JsonNode schema = item.has("inputSchema") ? item.get("inputSchema") : objectMapper.createObjectNode();
            tool.setInputSchemaJson(schema.toString());
            // 安全红线：MCP 动态发现的工具默认禁用且标为 WRITE，须管理员核验后放行
            tool.setRiskLevel("WRITE");
            tool.setSourceType("MCP");
            tool.setMcpServerId(server.getId());
            tool.setEnabled(false);
            toolMapper.upsertMcpTool(tool);
            synced.add(tool);
        }
        mcpMapper.updateLastSynced(tenantId, server.getId());
        log.info("同步 MCP 工具完成: tenantId={}, server={}, count={}", tenantId, server.getCode(), synced.size());
        return synced;
    }

    public String callMcpTool(AiToolRegistry tool, Map<String, Object> args, long tenantId) {
        AiMcpServer server = tool.getMcpServerId() != null
                ? mcpMapper.findById(tenantId, tool.getMcpServerId()) : null;
        String endpoint = server != null ? server.getEndpointUrl() : tool.getEndpointPath();
        Map<String, Object> rpc = Map.of(
                "jsonrpc", "2.0",
                "id", System.currentTimeMillis(),
                "method", "tools/call",
                "params", Map.of("name", tool.getName(), "arguments", args == null ? Map.of() : args));
        RestClient.RequestBodySpec spec = platformRestClient.post()
                .uri(endpoint)
                .contentType(MediaType.APPLICATION_JSON);
        applyAuthHeaders(spec, server);
        return spec.body(rpc).retrieve().body(String.class);
    }

    protected JsonNode fetchMcpToolsList(AiMcpServer server) {
        Map<String, Object> rpc = Map.of(
                "jsonrpc", "2.0",
                "id", 1,
                "method", "tools/list",
                "params", Map.of());
        try {
            RestClient.RequestBodySpec spec = platformRestClient.post()
                    .uri(server.getEndpointUrl())
                    .contentType(MediaType.APPLICATION_JSON);
            applyAuthHeaders(spec, server);
            String body = spec.body(rpc).retrieve().body(String.class);
            JsonNode root = objectMapper.readTree(body == null ? "{}" : body);
            if (root.has(FIELD_RESULT) && root.get(FIELD_RESULT).has(FIELD_TOOLS)) {
                return root.get(FIELD_RESULT).get(FIELD_TOOLS);
            }
            if (root.has(FIELD_TOOLS)) {
                return root.get(FIELD_TOOLS);
            }
            return objectMapper.createArrayNode();
        } catch (Exception ex) {
            log.warn("拉取 MCP tools/list 失败: server={}, url={}, err={}",
                    server.getCode(), server.getEndpointUrl(), ex.getMessage());
            throw errors.error(502, ErrorMessages.MCP_FETCH_FAILED, "reason", ex.getMessage());
        }
    }

    private void applyAuthHeaders(RestClient.RequestBodySpec spec, AiMcpServer server) {
        if (server == null || server.getAuthConfigEnc() == null || server.getAuthConfigEnc().isBlank()) {
            return;
        }
        try {
            String plain = decrypt(server.getAuthConfigEnc());
            JsonNode headers = objectMapper.readTree(plain);
            headers.fields().forEachRemaining(e -> spec.header(e.getKey(), e.getValue().asText()));
        } catch (Exception ex) {
            log.warn("解析 MCP 鉴权头失败: server={}", server.getCode());
        }
    }

    private byte[] deriveAesKey() throws java.security.NoSuchAlgorithmException {
        String raw = InternalAuthToken.isConfigured() ? InternalAuthToken.get() : "ai-agent-local-dev-key";
        return MessageDigest.getInstance("SHA-256").digest(raw.getBytes(StandardCharsets.UTF_8));
    }

    private String encrypt(String plain) {
        try {
            byte[] iv = new byte[GCM_IV_LEN];
            SECURE_RANDOM.nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(deriveAesKey(), "AES"), new GCMParameterSpec(GCM_TAG_BITS, iv));
            byte[] enc = cipher.doFinal(plain.getBytes(StandardCharsets.UTF_8));
            byte[] combined = new byte[iv.length + enc.length];
            System.arraycopy(iv, 0, combined, 0, iv.length);
            System.arraycopy(enc, 0, combined, iv.length, enc.length);
            return Base64.getEncoder().encodeToString(combined);
        } catch (Exception ex) {
            throw errors.error(500, ErrorMessages.MCP_CREDENTIAL_ENCRYPT_FAILED);
        }
    }

    private String decrypt(String cipherText) throws java.security.GeneralSecurityException {
        byte[] combined = Base64.getDecoder().decode(cipherText);
        byte[] iv = Arrays.copyOfRange(combined, 0, GCM_IV_LEN);
        byte[] enc = Arrays.copyOfRange(combined, GCM_IV_LEN, combined.length);
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, new SecretKeySpec(deriveAesKey(), "AES"), new GCMParameterSpec(GCM_TAG_BITS, iv));
        return new String(cipher.doFinal(enc), StandardCharsets.UTF_8);
    }
}
