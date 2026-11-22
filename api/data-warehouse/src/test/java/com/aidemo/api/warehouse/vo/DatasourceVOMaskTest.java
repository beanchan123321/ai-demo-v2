//@AI-GEN:2026-11-11 [NEW] by [GLM] CHB - N4/COD-DATA-01 DatasourceVO 掩码单测：apiDefinitions[].auth 凭据字段全掩码、
// headers 键名模糊匹配（authorization/cookie/token/secret/key）掩码、非敏感字段与 mysql 顶层 password 行为不变
package com.aidemo.api.warehouse.vo;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

@DisplayName("DatasourceVO - configuration 脱敏（N4 掩码缺口）")
class DatasourceVOMaskTest {

    private static final String MASK = "******";
    private final ObjectMapper mapper = new ObjectMapper();

    private JsonNode parse(String json) throws Exception {
        return mapper.readTree(json);
    }

    @Test
    @DisplayName("apiDefinitions[].auth 的 keyValue/clientSecret/password/token/secret 全部掩码，其余字段保留")
    void authCredentialsMasked() throws Exception {
        DatasourceVO vo = new DatasourceVO();
        vo.setType("api");
        vo.setConfiguration("""
                {"apiDefinitions":[{"name":"接口A","url":"http://example.internal/api",
                  "auth":{"type":"oauth2","keyValue":"kv-secret","clientSecret":"cs-secret","password":"pwd","token":"tok","secret":"sec","grantType":"client_credentials"}}]}
                """);

        vo.maskSensitiveFields();

        JsonNode auth = parse(vo.getConfiguration()).get("apiDefinitions").get(0).get("auth");
        assertEquals(MASK, auth.get("keyValue").asText());
        assertEquals(MASK, auth.get("clientSecret").asText());
        assertEquals(MASK, auth.get("password").asText());
        assertEquals(MASK, auth.get("token").asText());
        assertEquals(MASK, auth.get("secret").asText());
        // 非敏感字段保留
        assertEquals("oauth2", auth.get("type").asText());
        assertEquals("client_credentials", auth.get("grantType").asText());
    }

    @Test
    @DisplayName("headers 键名小写包含 authorization/cookie/token/secret/key 即掩码，普通 header 保留")
    void headersMaskedBySubstring() throws Exception {
        DatasourceVO vo = new DatasourceVO();
        vo.setType("api");
        vo.setConfiguration("""
                {"apiDefinitions":[{"name":"接口A",
                  "headers":{"Authorization":"Bearer abc","x-api-key":"k1","Cookie":"c=1","X-Auth-Token":"t1",
                             "Api-Secret":"s1","apikey":"k2","Accept":"application/json","Content-Type":"text/plain"}}]}
                """);

        vo.maskSensitiveFields();

        JsonNode headers = parse(vo.getConfiguration()).get("apiDefinitions").get(0).get("headers");
        assertEquals(MASK, headers.get("Authorization").asText());
        assertEquals(MASK, headers.get("x-api-key").asText());
        assertEquals(MASK, headers.get("Cookie").asText());
        assertEquals(MASK, headers.get("X-Auth-Token").asText());
        assertEquals(MASK, headers.get("Api-Secret").asText());
        assertEquals(MASK, headers.get("apikey").asText());
        assertEquals("application/json", headers.get("Accept").asText());
        assertEquals("text/plain", headers.get("Content-Type").asText());
    }

    @Test
    @DisplayName("auth 非对象（如字符串）时安全跳过，不抛异常")
    void nonObjectAuthSkipped() throws Exception {
        DatasourceVO vo = new DatasourceVO();
        vo.setType("api");
        vo.setConfiguration("{\"apiDefinitions\":[{\"name\":\"A\",\"auth\":\"basic\"}]}");

        vo.maskSensitiveFields();

        assertEquals("basic", parse(vo.getConfiguration()).get("apiDefinitions").get(0).get("auth").asText());
    }

    @Test
    @DisplayName("mysql 类型：顶层 password 掩码，apiDefinitions 逻辑不触发")
    void mysqlTopLevelPasswordStillMasked() throws Exception {
        DatasourceVO vo = new DatasourceVO();
        vo.setType("mysql");
        vo.setConfiguration("{\"host\":\"10.0.0.1\",\"username\":\"u\",\"password\":\"real-pwd\"}");

        vo.maskSensitiveFields();

        JsonNode root = parse(vo.getConfiguration());
        assertEquals(MASK, root.get("password").asText());
        assertEquals("u", root.get("username").asText());
    }

    @Test
    @DisplayName("重复掩码幂等：已掩码值再次掩码保持 ******")
    void maskingIdempotent() {
        DatasourceVO vo = new DatasourceVO();
        vo.setType("api");
        vo.setConfiguration("{\"apiDefinitions\":[{\"auth\":{\"keyValue\":\"kv\"}}]}");
        vo.maskSensitiveFields();
        String once = vo.getConfiguration();
        vo.setConfiguration(once);
        vo.maskSensitiveFields();
        assertEquals(once, vo.getConfiguration());
        assertTrue(once.contains(MASK));
        assertFalse(once.contains("kv"));
    }
}
