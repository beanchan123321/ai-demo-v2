package com.aidemo.api.agent;

import com.aidemo.api.agent.client.OntologyChangedConsumer;
import com.aidemo.api.agent.client.PlatformToolExecutor;
import com.aidemo.api.agent.config.AiAgentProperties;
import com.aidemo.api.agent.config.TenantContext;
import com.aidemo.api.agent.entity.AiToolRegistry;
import com.aidemo.api.agent.service.AgentErrorMessages;
import com.aidemo.api.agent.service.McpSyncService;
import com.aidemo.api.agent.service.ToolResponseCache;
import com.aidemo.api.agent.service.ToolResultTrimmer;
import com.aidemo.common.auth.InternalAuthToken;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.web.client.RestClient;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 注册表驱动的工具执行集成测试。
 *
 * <p>执行器不认识任何工具编码：这里用真实 HTTP Server 验证「目标服务来自配置、路径与请求体
 * 来自注册表元数据」这一契约，覆盖 POST 模板、GET 查询串、自定义服务路由、租户级缓存与
 * 本体变更事件失效。
 */
@ExtendWith(MockitoExtension.class)
class OntologyToolIntegrationTest {

    private static final String TOKEN = "unit-test-internal-token-32bytes!";
    private static final String OK_BODY = "{\"code\":200,\"data\":{\"ok\":true}}";

    @Mock
    private McpSyncService mcpSyncService;

    private HttpServer server;
    private PlatformToolExecutor executor;
    private AiAgentProperties props;
    private ToolResponseCache cache;
    private final ObjectMapper mapper = new ObjectMapper();
    private final AtomicReference<String> lastMethod = new AtomicReference<>();
    private final AtomicReference<String> lastPath = new AtomicReference<>();
    private final AtomicReference<String> lastQuery = new AtomicReference<>();
    private final AtomicReference<String> lastBody = new AtomicReference<>();
    private final AtomicReference<String> lastTenantSig = new AtomicReference<>();
    private final AtomicReference<String> lastUserSig = new AtomicReference<>();
    private final AtomicReference<String> lastIdempotencyKey = new AtomicReference<>();
    private final AtomicInteger hits = new AtomicInteger();

    @BeforeEach
    void setUp() throws Exception {
        InternalAuthToken.configure(TOKEN, false);
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            hits.incrementAndGet();
            lastMethod.set(exchange.getRequestMethod());
            lastPath.set(exchange.getRequestURI().getPath());
            lastQuery.set(exchange.getRequestURI().getRawQuery());
            lastBody.set(readBody(exchange.getRequestBody()));
            lastTenantSig.set(exchange.getRequestHeaders().getFirst("X-Tenant-Sig"));
            lastUserSig.set(exchange.getRequestHeaders().getFirst("X-User-Sig"));
            lastIdempotencyKey.set(exchange.getRequestHeaders().getFirst("X-Idempotency-Key"));
            byte[] resp = OK_BODY.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, resp.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(resp);
            }
        });
        server.start();

        String base = "http://127.0.0.1:" + server.getAddress().getPort();
        props = new AiAgentProperties();
        props.setServiceUrls(Map.of("ontology-service", base, "custom-service", base));
        props.setAllowedToolServices(List.of("ontology-service", "custom-service"));
        props.setBuiltinToolCodes(List.of("ontology_preview_objects"));
        props.setCacheableToolCodes(List.of("ontology_resolve_context"));
        props.setToolCacheTtlMs(60_000L);
        cache = new ToolResponseCache(props);
        executor = new PlatformToolExecutor(RestClient.builder().build(), props, mapper,
                new ToolResultTrimmer(mapper), mcpSyncService, new AgentErrorMessages(props), cache);
    }

    @AfterEach
    void tearDown() {
        InternalAuthToken.configure("", false);
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void postToolSendsPathParamOnceAndRendersParamsTemplate() throws Exception {
        AiToolRegistry tool = restTool("ontology_action_dry_run", "ontology-service", "POST",
                "/api/ontology/actions/{actionCode}/dry-run",
                "{\"params\": {{params}}, \"approvalTicketId\": {{approvalTicketId}}}");
        Map<String, Object> args = new LinkedHashMap<>();
        args.put("actionCode", "toggle_user_status");
        args.put("params", Map.of("id", 1));

        PlatformToolExecutor.ExecutionOutcome outcome =
                executor.executeWithOutcome(tool, args, ctx(1L, "kb:ontology:view"), "trace-1", "idem-1");

        assertFalse(outcome.unavailable());
        assertEquals(OK_BODY, outcome.summary());
        assertEquals("POST", lastMethod.get());
        assertEquals("/api/ontology/actions/toggle_user_status/dry-run", lastPath.get());
        JsonNode body = mapper.readTree(lastBody.get());
        assertEquals(1, body.path("params").path("id").asInt());
        assertTrue(body.path("actionCode").isMissingNode(), "路径参数不应重复进入请求体");
        assertTrue(body.path("approvalTicketId").isMissingNode(), "未提供的占位符应被移除");
        assertFalse(lastTenantSig.get() == null || lastTenantSig.get().isBlank(), "必须透传租户签名");
        assertFalse(lastUserSig.get() == null || lastUserSig.get().isBlank(), "必须透传用户签名");
        assertEquals("idem-1", lastIdempotencyKey.get());
    }

    @Test
    void getToolDropsPathParamFromQueryString() {
        AiToolRegistry tool = restTool("ontology_preview_objects", "ontology-service", "GET",
                "/api/ontology/classes/{classCode}/preview-objects", null);
        Map<String, Object> args = new LinkedHashMap<>();
        args.put("classCode", "User");
        args.put("keyword", "张");

        PlatformToolExecutor.ExecutionOutcome outcome =
                executor.executeWithOutcome(tool, args, ctx(1L, "kb:ontology:view"), "trace-2", null);

        assertFalse(outcome.unavailable());
        assertEquals("GET", lastMethod.get());
        assertEquals("/api/ontology/classes/User/preview-objects", lastPath.get());
        assertTrue(lastQuery.get() != null && lastQuery.get().contains("keyword="), "普通入参应进入查询串");
        assertFalse(lastQuery.get().contains("classCode"), "路径参数不应重复进入查询串");
    }

    @Test
    void customTargetServiceRoutesPurelyFromConfiguration() {
        AiToolRegistry tool = restTool("custom_metrics_query", "custom-service", "POST",
                "/api/metrics/query", "{{rest}}");

        PlatformToolExecutor.ExecutionOutcome outcome = executor.executeWithOutcome(
                tool, Map.of("metric", "cpu"), ctx(1L, "metric:view"), "trace-3", null);

        assertFalse(outcome.unavailable());
        assertEquals("/api/metrics/query", lastPath.get());
        assertEquals("{\"metric\":\"cpu\"}", lastBody.get());
    }

    @Test
    void cacheIsTenantScopedAndInvalidatedByOntologyEvent() {
        AiToolRegistry tool = restTool("ontology_resolve_context", "ontology-service", "GET",
                "/api/ontology/classes/{classCode}/context", null);
        TenantContext.Ctx tenant1 = ctx(1L, "kb:ontology:view");
        TenantContext.Ctx tenant2 = ctx(2L, "kb:ontology:view");
        Map<String, Object> args = Map.of("classCode", "DwDataset");

        executor.executeWithOutcome(tool, args, tenant1, "t", null);
        executor.executeWithOutcome(tool, args, tenant1, "t", null);
        assertEquals(1, hits.get(), "同租户同参数应命中本地缓存");

        executor.executeWithOutcome(tool, args, tenant2, "t", null);
        assertEquals(2, hits.get(), "缓存必须按租户隔离");

        OntologyChangedConsumer consumer = new OntologyChangedConsumer(cache, mapper);
        consumer.onMessage("{\"tenantId\":1,\"eventType\":\"ROLLED_BACK\"}");

        executor.executeWithOutcome(tool, args, tenant1, "t", null);
        assertEquals(3, hits.get(), "本体变更事件应失效该租户缓存");
        executor.executeWithOutcome(tool, args, tenant2, "t", null);
        assertEquals(3, hits.get(), "其他租户缓存不应被误清");
    }

    @Test
    void builtinAndAllowedServiceListsComeFromConfiguration() {
        assertTrue(props.isBuiltinToolCode("ontology_preview_objects"));
        assertFalse(props.isBuiltinToolCode("custom_metrics_query"));
        assertTrue(props.isAllowedToolService("custom-service"));
        assertFalse(props.isAllowedToolService("169.254.169.254"));
        assertNull(props.resolveServiceUrl("unconfigured-service"));
    }

    private static TenantContext.Ctx ctx(long tenantId, String perm) {
        return new TenantContext.Ctx(tenantId, 1001L, "bean", Set.of(perm));
    }

    private static AiToolRegistry restTool(String code, String service, String method,
                                           String path, String template) {
        AiToolRegistry tool = new AiToolRegistry();
        tool.setCode(code);
        tool.setName(code);
        tool.setSourceType("REST");
        tool.setTargetService(service);
        tool.setHttpMethod(method);
        tool.setEndpointPath(path);
        tool.setRequestBodyTemplate(template);
        tool.setEnabled(true);
        tool.setRiskLevel("READ");
        return tool;
    }

    private static String readBody(InputStream in) throws java.io.IOException {
        byte[] bytes = in.readAllBytes();
        return new String(bytes, StandardCharsets.UTF_8);
    }
}
