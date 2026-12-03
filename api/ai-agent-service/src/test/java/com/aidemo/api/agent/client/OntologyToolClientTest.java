package com.aidemo.api.agent.client;

import com.aidemo.api.agent.config.AiAgentProperties;
import com.aidemo.api.agent.config.TenantContext;
import com.aidemo.common.auth.InternalAuthToken;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class OntologyToolClientTest {

    private HttpServer server;
    private OntologyToolClient client;
    private final AtomicReference<String> lastPath = new AtomicReference<>();
    private final AtomicReference<String> lastTenantSig = new AtomicReference<>();
    private final AtomicReference<String> lastUserSig = new AtomicReference<>();
    private final AtomicReference<String> lastIdempotencyKey = new AtomicReference<>();

    @BeforeEach
    void setUp() throws Exception {
        InternalAuthToken.configure("test-secret-token", true);
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/ontology/", exchange -> {
            lastPath.set(exchange.getRequestURI().getPath());
            lastTenantSig.set(exchange.getRequestHeaders().getFirst("X-Tenant-Sig"));
            lastUserSig.set(exchange.getRequestHeaders().getFirst("X-User-Sig"));
            lastIdempotencyKey.set(exchange.getRequestHeaders().getFirst("X-Idempotency-Key"));
            byte[] resp = "{\"code\":200,\"data\":{\"ok\":true}}".getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, resp.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(resp);
            }
        });
        server.start();

        AiAgentProperties props = new AiAgentProperties();
        props.setOntologyServiceUrl("http://127.0.0.1:" + server.getAddress().getPort());
        client = new OntologyToolClient(props);
    }

    @AfterEach
    void tearDown() {
        InternalAuthToken.configure("", false);
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    void runtimeToolsShouldSendSignedTenantAndUserHeaders() {
        TenantContext.Ctx ctx = new TenantContext.Ctx(1L, 100L, "bean", Set.of("kb:ontology:view"));

        String preview = client.previewObjects(Map.of("classCode", "User", "keyword", "张"), ctx);
        assertTrue(preview.contains("\"ok\":true"));
        assertEquals("/api/ontology/classes/User/preview-objects", lastPath.get());
        assertNotNull(lastTenantSig.get());
        assertFalse(lastTenantSig.get().isBlank());
        assertNotNull(lastUserSig.get());
        assertFalse(lastUserSig.get().isBlank());

        String dryRun = client.dryRunAction(Map.of("actionCode", "toggle_user_status", "params", Map.of("id", 1)), ctx);
        assertTrue(dryRun.contains("\"ok\":true"));
        assertEquals("/api/ontology/actions/toggle_user_status/dry-run", lastPath.get());

        String dispatch = client.dispatchAction(Map.of("actionCode", "toggle_user_status", "params", Map.of("id", 1)), ctx, "idem-123");
        assertTrue(dispatch.contains("\"ok\":true"));
        assertEquals("/api/ontology/actions/toggle_user_status/dispatch", lastPath.get());
        assertEquals("idem-123", lastIdempotencyKey.get());

        String actions = client.listActions(Map.of("classId", 11L), ctx);
        assertTrue(actions.contains("\"ok\":true"));
        assertEquals("/api/ontology/actions/list", lastPath.get());
    }
}
