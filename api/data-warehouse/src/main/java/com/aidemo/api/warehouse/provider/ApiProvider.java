// by [GLM] CHB 架构债 A7：手工 JSON mapper 收敛到 common JsonMapperFactory（统一 JavaTime/未知字段基线）
// by [GLM] ZR（引擎增强：游标分页/认证流程/请求体多格式/批量连通性测试/原始结构查看，对齐飞书 5.3 API 数据源需求）
// by [GLM] CHB - SEC-009 SSRF 出站点收口：buildRequest 统一 assertSafeTarget（覆盖 checkStatus/fetchApiData/batchTestAll/fetchRawJson）+ getOAuth2Token 校验 tokenUrl + OkHttp DNS 钉扎防重绑定 TOCTOU；SEC-025 TOKEN_CACHE 改 Caffeine 有界缓存、对外异常文案收敛为固定提示
// by [GLM] CHB - Sonar S1068/S1192/S3776/S135/S3358/S1141/S1481/S1854/S108：删未用常量与局部变量、JSON 字段名提常量、大方法按块提取（字段映射/游标分页/单 API 测试/全局参数合并/请求体构造）、分页循环合并 break、嵌套三元提 keyNameOf、空分支补注释
package com.aidemo.api.warehouse.provider;
import com.aidemo.common.exception.BusinessException;
import com.fasterxml.jackson.databind.JsonNode;
import com.aidemo.common.util.JsonMapperFactory;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.jayway.jsonpath.JsonPath;
import lombok.extern.slf4j.Slf4j;
import okhttp3.Credentials;
import okhttp3.Dns;
import okhttp3.FormBody;
import okhttp3.Headers;
import okhttp3.HttpUrl;
import okhttp3.MediaType;
import okhttp3.MultipartBody;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import org.springframework.stereotype.Component;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
/**
 * API 数据源 Provider 实现
 * <p>通过 HTTP 请求获取数据，使用 JsonPath 提取数据数组。
 * <p>2026-10-20 引擎增强（对齐飞书 5.3 API 数据源需求）：
 * <ul>
 *   <li>游标分页：pagination 节点（pageSize/pageTokenParam/pageSizeParam/responseTokenPath/maxPages），
 *       URL/QUERY/请求体中的 ${pageToken}/${pageSize} 内置变量自动替换</li>
 *   <li>认证配置：auth 节点（none/apiKey/bearer/basic/oauth2 客户端凭证，token 缓存至过期前 5 分钟）</li>
 *   <li>请求体多格式：bodyType json/form-data/x-www-form-urlencoded/xml/raw</li>
 *   <li>原始 JSON 结构查看：fetchRawJson 返回未截断原始响应</li>
 * </ul>
 */
@Slf4j
@Component
public class ApiProvider extends BiProvider {
    private static final ObjectMapper MAPPER = JsonMapperFactory.create();
    private static final MediaType JSON_TYPE = MediaType.parse("application/json; charset=utf-8");
    private static final int MAX_PAGES = 100;
    /** configuration JSON 字段名与默认值常量（S1192） */
    private static final String FIELD_API_DEFINITIONS = "apiDefinitions";
    private static final String FIELD_FIELDS = "fields";
    private static final String FIELD_LENGTH = "length";
    private static final String FIELD_DATA_PATH = "dataPath";
    private static final String FIELD_PAGINATION = "pagination";
    private static final String FIELD_QUERY_TIMEOUT = "apiQueryTimeout";
    private static final String FIELD_PARAMS = "params";
    private static final String FIELD_VALUE = "value";
    private static final String HEADER_AUTHORIZATION = "Authorization";
    private static final String DEFAULT_FIELD_TYPE = "varchar";
    private static final int DEFAULT_QUERY_TIMEOUT_SECONDS = 30;
    /** OAuth2 token 缓存：cacheKey → [accessToken, 过期时间戳] */
    private record OAuthToken(String accessToken, long expiresAt) {}
    /** SEC-025：无界 ConcurrentHashMap 改 Caffeine 有界缓存（tokenUrl+clientId 可被用户配置成上万个 key 打爆堆），
     *  maximumSize=1000、写入后 55 分钟硬过期（记录内 expiresAt 仍按 token 实际有效期提前 5 分钟生效） */
    // by [GLM] CHB SEC-025 TOKEN_CACHE 有界化
    private static final Cache<String, OAuthToken> TOKEN_CACHE = Caffeine.newBuilder()
            .maximumSize(1000)
            .expireAfterWrite(55, TimeUnit.MINUTES)
            .build();
    /** 一次请求的完整计划（URL/方法/头/体），供分页循环复用 */
    private record RequestPlan(Request request, int timeoutSeconds) {}
    // ── 基础实现（保持原语义） ──────────────────────────────
    @Override
    public CheckResult checkStatus(String configuration) {
        try {
            JsonNode config = MAPPER.readTree(configuration);
            JsonNode apiDefs = config.get(FIELD_API_DEFINITIONS);
            if (apiDefs == null || !apiDefs.isArray() || apiDefs.isEmpty()) {
                return CheckResult.fail("API 数据源未配置任何 API 定义");
            }
            // 完整链路测试第一个 API（认证/参数/请求体/分页首页）
            // by [GLM] ZR（checkStatus 透传 auth 节点，修复 Basic/Bearer 等认证 API 测试连接 401 假失败）
            RequestPlan plan = buildRequest(apiDefs.get(0), config, null, apiDefs.get(0).path("auth"));
            OkHttpClient client = buildClient(plan.timeoutSeconds());
            try (Response response = client.newCall(plan.request()).execute()) {
                if (response.isSuccessful()) {
                    return CheckResult.ok("API 连接成功");
                }
                return CheckResult.fail("API 返回状态码: " + response.code());
            }
        } catch (Exception e) {
            return CheckResult.failSanitized("API ", e);
        }
    }
    @Override
    public List<TableInfo> getTables(String configuration) {
        List<TableInfo> tables = new ArrayList<>();
        try {
            JsonNode config = MAPPER.readTree(configuration);
            JsonNode apiDefs = config.get(FIELD_API_DEFINITIONS);
            if (apiDefs != null && apiDefs.isArray()) {
                for (int i = 0; i < apiDefs.size(); i++) {
                    JsonNode apiDef = apiDefs.get(i);
                    String name = apiDef.has("name") ? apiDef.get("name").asText() : "API_" + i;
                    tables.add(new TableInfo(String.valueOf(i), name));
                }
            }
        } catch (Exception e) {
            log.error("获取 API 列表失败: {}", e.getMessage());
        }
        return tables;
    }
    @Override
    public List<FieldInfo> getTableFields(String configuration, String tableName) {
        List<FieldInfo> fields = new ArrayList<>();
        try {
            JsonNode config = MAPPER.readTree(configuration);
            JsonNode apiDefs = config.get(FIELD_API_DEFINITIONS);
            int index = Integer.parseInt(tableName);
            JsonNode apiDef = apiDefs.get(index);
            // 如果有预定义的 fields
            if (apiDef.has(FIELD_FIELDS) && apiDef.get(FIELD_FIELDS).isArray()) {
                return readPredefinedFields(apiDef.get(FIELD_FIELDS));
            }
            // 否则从数据推断
            String jsonData = fetchApiData(configuration, index);
            Object data = JsonPath.read(jsonData, apiDef.has(FIELD_DATA_PATH) ? apiDef.get(FIELD_DATA_PATH).asText() : "$");
            if (data instanceof List<?> list && !list.isEmpty()) {
                collectFieldEntries(list.get(0), fields);
            }
        } catch (Exception e) {
            // by [GLM] CHB SEC-025：对外固定文案，原始异常落日志
            log.warn("获取 API 字段失败", e);
            throw new BusinessException("获取 API 字段失败，请检查 API 配置与 dataPath", e);
        }
        return fields;
    }
    @Override
    public QueryResult executeQuery(String configuration, String sql, int limit) {
        // API 数据源不支持 SQL 查询
        throw new UnsupportedOperationException("API 数据源不支持直接 SQL 查询");
    }
    @Override
    public QueryResult executeQuery(String configuration, String sql, List<Object> args, int limit) {
        // API 数据源没有 SQL 上下文，参数绑定不适用（不静默忽略 args，避免误认为已生效）
        throw new UnsupportedOperationException("API 数据源不支持直接 SQL 查询");
    }
    // ── 数据拉取（含分页/认证） ──────────────────────────────
    /**
     * 拉取 API 数据（返回 JSON 字符串，含游标分页循环）
     */
    public String fetchApiData(String configuration, int apiIndex) {
        try {
            JsonNode config = MAPPER.readTree(configuration);
            JsonNode apiDef = config.get(FIELD_API_DEFINITIONS).get(apiIndex);
            JsonNode pagination = apiDef.has(FIELD_PAGINATION) ? apiDef.get(FIELD_PAGINATION) : null;
            JsonNode auth = apiDef.has("auth") ? apiDef.get("auth") : null;
            OkHttpClient client = buildClient(readQueryTimeoutSeconds(apiDef));
            boolean cursorMode = pagination != null
                    && "cursor".equals(pagination.path("mode").asText(""));
            if (!cursorMode) {
                RequestPlan plan = buildRequest(apiDef, config, null, auth);
                try (Response response = client.newCall(plan.request()).execute()) {
                    return readSuccessBody(response);
                }
            }
            return fetchWithCursorPagination(config, apiDef, pagination, auth, client);
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            // by [GLM] CHB SEC-025：对外固定文案，原始异常落日志
            log.warn("API 数据拉取失败", e);
            throw new BusinessException("API 数据拉取失败，请检查 API 配置或稍后重试", e);
        }
    }
    /** Sonar S134（嵌套>3层）：读取响应体并按状态码判定成功（原文案保持不变） */
    private String readSuccessBody(Response response) throws IOException {
        if (!response.isSuccessful()) {
            throw new BusinessException("API 返回状态码: " + response.code());
        }
        return response.body() != null ? response.body().string() : "[]";
    }
    /** 读取 apiDef.apiQueryTimeout（缺省 30 秒） */
    private static int readQueryTimeoutSeconds(JsonNode apiDef) {
        return apiDef.has(FIELD_QUERY_TIMEOUT)
                ? apiDef.get(FIELD_QUERY_TIMEOUT).asInt(DEFAULT_QUERY_TIMEOUT_SECONDS)
                : DEFAULT_QUERY_TIMEOUT_SECONDS;
    }
    /** 游标分页循环：${pageToken}/${pageSize} 变量替换 + responseTokenPath 提取下一 Token // by [GLM] CHB S3776 整块提取 */
    private String fetchWithCursorPagination(JsonNode config, JsonNode apiDef, JsonNode pagination,
                                             JsonNode auth, OkHttpClient client) throws IOException {
        int pageSize = pagination.path("pageSize").asInt(100);
        int maxPages = pagination.path("maxPages").asInt(MAX_PAGES);
        String tokenParam = pagination.path("pageTokenParam").asText("pageToken");
        String pageSizeParam = pagination.path("pageSizeParam").asText("pageSize");
        String responseTokenPath = pagination.path("responseTokenPath").asText("");
        StringBuilder all = new StringBuilder("[");
        String pageToken = "";
        int pages = 0;
        String lastToken = null;
        while (pages < maxPages) {
            RequestPlan plan = buildRequest(apiDef, config,
                    Map.of(tokenParam, pageToken, pageSizeParam, String.valueOf(pageSize)), auth);
            try (Response response = client.newCall(plan.request()).execute()) {
                if (!response.isSuccessful()) {
                    throw new BusinessException("API 返回状态码: " + response.code());
                }
                String chunk = response.body() != null ? response.body().string() : "[]";
                appendPage(all, chunk, pages > 0);
                // 提取下一页 Token：无 responseTokenPath / 空 Token / Token 不变（防死循环）→ 结束分页
                String nextToken = responseTokenPath.isBlank()
                        ? null : extractString(JsonPath.read(chunk, responseTokenPath));
                if (nextToken == null || nextToken.isBlank() || nextToken.equals(lastToken)) {
                    break;
                }
                pageToken = nextToken;
                lastToken = nextToken;
            }
            pages++;
        }
        String merged = mergeJsonArrays(all.toString());
        log.info("[ApiProvider] 分页拉取完成: pages={}, bytes={}", pages + 1, merged.length());
        return merged;
    }
    /** 拼接两段 JSON 数组文本（避免整包解析，分页场景内存友好） */
    private static void appendPage(StringBuilder all, String chunk, boolean comma) {
        String body = chunk == null ? "[]" : chunk.trim();
        if (!body.startsWith("[")) {
            // 非数组响应（对象），原样保留首个
            if (all.isEmpty() || all.toString().isBlank()) {
                all.append(body);
            }
            return;
        }
        String inner = body.substring(1, body.endsWith("]") ? body.length() - 1 : body.length()).trim();
        if (all.length() == 0 || all.toString().isBlank()) {
            all.append("[").append(inner);
            return;
        }
        if (!inner.isEmpty()) {
            if (comma) {
                all.append(",").append(inner);
            } else {
                all.append(inner);
            }
        }
    }
    /** 合并多段 JSON 数组文本为单个数组 */
    private static String mergeJsonArrays(String concatenated) {
        String s = concatenated.trim();
        if (!s.startsWith("[")) {
            return s;
        }
        return "[" + s.substring(1, s.length() - 1) + "]";
    }
    private static String extractString(Object v) {
        return v == null ? null : String.valueOf(v);
    }
    /** 批量连通性测试：遍历全部 API 定义逐表验证（飞书 5.3 底部测试链接） */
    public List<Map<String, Object>> batchTestAll(String configuration) {
        List<Map<String, Object>> results = new ArrayList<>();
        try {
            JsonNode config = MAPPER.readTree(configuration);
            JsonNode apiDefs = config.get(FIELD_API_DEFINITIONS);
            if (apiDefs == null || !apiDefs.isArray() || apiDefs.isEmpty()) {
                throw new BusinessException("API 数据源未配置任何 API 定义");
            }
            OkHttpClient client = buildClient(15);
            for (int i = 0; i < apiDefs.size(); i++) {
                results.add(testOneApi(client, apiDefs.get(i), config, i));
            }
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            // by [GLM] CHB SEC-025：对外固定文案，原始异常落日志
            log.warn("API 批量测试失败", e);
            throw new BusinessException("批量测试失败，请检查 API 配置", e);
        }
        return results;
    }
    /** 单个 API 连通性测试：请求一次并产出结果行（失败回显我方业务文案） // by [GLM] CHB S3776/S1141 整块提取 */
    private Map<String, Object> testOneApi(OkHttpClient client, JsonNode apiDef, JsonNode config, int index) {
        String name = apiDef.has("name") ? apiDef.get("name").asText() : "API_" + index;
        String url = apiDef.has("url") ? apiDef.get("url").asText() : "";
        Map<String, Object> row = new LinkedHashMap<>();
        row.put("index", index);
        row.put("name", name);
        row.put("url", url);
        long start = System.currentTimeMillis();
        try {
            RequestPlan plan = buildRequest(apiDef, config, null,
                    apiDef.has("auth") ? apiDef.get("auth") : null);
            try (Response response = client.newCall(plan.request()).execute()) {
                boolean ok = response.isSuccessful();
                row.put("success", ok);
                row.put("message", ok ? "有效" : "HTTP " + response.code());
            }
        } catch (Exception e) {
            row.put("success", false);
            // by [GLM] CHB SEC-025：仅回显我方业务校验文案（SSRF/参数非法等），
            //驱动/网络原始异常收敛为固定提示，完整异常落日志
            row.put("message", e instanceof BusinessException
                    ? e.getMessage() : "连接失败，请检查 URL 与认证配置");
            if (!(e instanceof BusinessException)) {
                log.warn("批量测试第 {} 个 API 失败: {}", index, e.getMessage());
            }
        }
        row.put("elapsedMs", System.currentTimeMillis() - start);
        return row;
    }
    // ── 原始 JSON 结构查看（未截断） ─────────────────────────
    /** 返回 API 原始响应 JSON（供数据结构查看，不做数组合并） */
    public String fetchRawJson(JsonNode apiDef, JsonNode globalConfig) {
        try {
            OkHttpClient client = buildClient(readQueryTimeoutSeconds(apiDef));
            RequestPlan plan = buildRequest(apiDef, globalConfig, null,
                    apiDef.has("auth") ? apiDef.get("auth") : null);
            // by [GLM] CHB SEC-009：SSRF 校验上移至 buildRequest（全部出站点统一漏斗），此处不再重复
            try (Response response = client.newCall(plan.request()).execute()) {
                if (!response.isSuccessful()) {
                    throw new BusinessException("API 返回状态码: " + response.code());
                }
                String body = response.body() != null ? response.body().string() : "{}";
                // by [GLM] ZR 等保整改：结构预览响应截断至 2MB（防超大响应打爆内存/前端）
                if (body.length() > 2 * 1024 * 1024) {
                    body = body.substring(0, 2 * 1024 * 1024) + "...[TRUNCATED]";
                }
                return body;
            }
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            // by [GLM] CHB SEC-025：对外固定文案，原始异常落日志
            log.warn("API 原始响应查看失败", e);
            throw new BusinessException("API 请求失败，请检查 API 配置或稍后重试", e);
        }
    }
    /**
     * 按 apiDef.dataPath 从原始 JSON 提取行集合（调度器物化用）。
     * // by [GLM] ZR
     *
     * @param rawJson API 响应 JSON（已含分页合并）
     * @param apiDef  API 定义节点（dataPath 指向数据数组）
     */
    public List<Map<String, Object>> extractRows(String rawJson, JsonNode apiDef) {
        try {
            String dataPath = apiDef != null && apiDef.hasNonNull(FIELD_DATA_PATH)
                    ? apiDef.get(FIELD_DATA_PATH).asText() : "$";
            Object data = JsonPath.read(rawJson, dataPath);
            List<Map<String, Object>> rows = new ArrayList<>();
            if (data instanceof List<?> list) {
                collectMapRows(list, rows);
                return rows;
            }
            if (data instanceof Map) {
                @SuppressWarnings("unchecked")
                Map<String, Object> row = (Map<String, Object>) data;
                rows.add(row);
            }
            return rows;
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            // by [GLM] CHB SEC-025：对外固定文案，原始异常落日志
            log.warn("API 数据提取失败", e);
            throw new BusinessException("API 数据提取失败，请检查 dataPath 配置", e);
        }
    }

    /** 抽取 List 数据中所有 Map 行（供 extractRows 复用，控制嵌套层级） */
    private static void collectMapRows(List<?> list, List<Map<String, Object>> rows) {
        for (Object item : list) {
            if (item instanceof Map) {
                @SuppressWarnings("unchecked")
                Map<String, Object> row = (Map<String, Object>) item;
                rows.add(row);
            }
        }
    }

    /** 从首条 Map 数据推断字段列表（供 getTableFields 复用，控制嵌套层级） */
    private void collectFieldEntries(Object first, List<FieldInfo> fields) {
        if (!(first instanceof Map<?, ?> map)) {
            return;
        }
        int idx = 0;
        for (Map.Entry<?, ?> entry : map.entrySet()) {
            String fieldName = String.valueOf(entry.getKey());
            String fieldType = inferType(entry.getValue());
            fields.add(new FieldInfo(fieldName, fieldType, fieldName, idx++));
        }
    }
    // ── 请求构建（Method/URL/Query/Header/Body 多格式/认证/分页变量） ──
    
    private RequestPlan buildRequest(JsonNode apiDef, JsonNode datasourceConfig,
                                     Map<String, String> pageVars, JsonNode auth) {
        String url = apiDef.get("url").asText();
        String method = apiDef.has("method") ? apiDef.get("method").asText().toUpperCase(Locale.ROOT) : "GET";
        int timeout = readQueryTimeoutSeconds(apiDef);
        HttpUrl.Builder urlBuilder = HttpUrl.parse(url).newBuilder();
        if (urlBuilder == null) {
            throw new BusinessException("无效的 API URL: " + url);
        }
        // QUERY 参数（兼容 params/queryParams；对象或键值数组两种形态）
        JsonNode paramsNode = resolveParamsNode(apiDef);
        applyNameValueNodes(urlBuilder::addQueryParameter, paramsNode);
        // 全局参数合并（datasource 级 globalParams，def 级同名参数优先） // by [GLM] ZR
        mergeGlobalParams(urlBuilder, paramsNode, datasourceConfig);
        // 分页变量替换（URL 与 QUERY 中的 ${pageToken}/${pageSize}）
        String finalUrl = replacePageVars(urlBuilder.build().toString(), pageVars);
        Request.Builder reqBuilder = new Request.Builder().url(finalUrl);
        // Headers（对象形态）
        applyHeaders(reqBuilder, apiDef);
        // 认证注入
        applyAuth(reqBuilder, urlBuilder, auth);
        // 请求体（非 GET/HEAD）
        if (!"GET".equals(method) && !"HEAD".equals(method)) {
            applyRequestBody(reqBuilder, apiDef, pageVars);
        }
        Request request = reqBuilder.build();
        // by [GLM] CHB SEC-009 SSRF 出站点收口：
        // buildRequest 是全部 API 请求的唯一漏斗，checkStatus / fetchApiData（含游标分页每一页）/ batchTestAll /
        // fetchRawJson 都在此构造最终请求，故在发请求前对"变量替换/参数合并后的最终 URL"统一做内网/环回校验；
        // 配合 buildClient 的 DNS 钉扎，建连只使用校验过的 IP，TOCTOU 已关闭。
        assertSafeTarget(request.url());
        return new RequestPlan(request, timeout);
    }
    /** 预定义 fields 节点 → 字段列表（含长度/主键标记，落地 dw_dataset_field） // by [GLM] CHB S3776 整块提取 */
    private static List<FieldInfo> readPredefinedFields(JsonNode fieldsNode) {
        List<FieldInfo> fields = new ArrayList<>();
        for (int i = 0; i < fieldsNode.size(); i++) {
            JsonNode f = fieldsNode.get(i);
            FieldInfo info = new FieldInfo(
                    f.get("name").asText(),
                    f.has("type") ? f.get("type").asText() : DEFAULT_FIELD_TYPE,
                    f.has("originName") ? f.get("originName").asText() : f.get("name").asText(),
                    i
            );
            // 字段长度/主键标记（字段映射产物，落地 dw_dataset_field） // by [GLM] ZR
            if (f.has(FIELD_LENGTH) && f.get(FIELD_LENGTH).isNumber() && f.get(FIELD_LENGTH).asInt() > 0) {
                info.setLength(f.get(FIELD_LENGTH).asInt());
            }
            info.setPrimaryKey(f.path("primaryKey").asBoolean(false));
            fields.add(info);
        }
        return fields;
    }
    /** QUERY 参数节点：兼容 params/queryParams 两种键（S3358 拆嵌套三元） */
    private static JsonNode resolveParamsNode(JsonNode apiDef) {
        if (apiDef.has(FIELD_PARAMS)) {
            return apiDef.get(FIELD_PARAMS);
        }
        return apiDef.has("queryParams") ? apiDef.get("queryParams") : null;
    }
    /** 全局参数合并：datasource 级 globalParams 追加到 URL，def 级同名参数优先 // by [GLM] CHB S3776 整块提取 */
    private static void mergeGlobalParams(HttpUrl.Builder urlBuilder, JsonNode paramsNode, JsonNode datasourceConfig) {
        JsonNode globals = datasourceConfig == null ? null : datasourceConfig.get("globalParams");
        if (globals == null || !globals.isArray()) {
            return;
        }
        Set<String> defKeys = collectDefParamKeys(paramsNode);
        for (JsonNode g : globals) {
            addGlobalParam(urlBuilder, defKeys, g);
        }
    }
    /** 参数定义侧已声明的键集合（对象形态取字段名，数组形态取 name） */
    private static Set<String> collectDefParamKeys(JsonNode paramsNode) {
        Set<String> defKeys = new HashSet<>();
        if (paramsNode == null) {
            return defKeys;
        }
        if (paramsNode.isObject()) {
            paramsNode.fieldNames().forEachRemaining(defKeys::add);
            return defKeys;
        }
        if (paramsNode.isArray()) {
            for (JsonNode item : paramsNode) {
                String k = keyNameOf(item);
                if (k != null) {
                    defKeys.add(k);
                }
            }
        }
        return defKeys;
    }
    /** 单个全局参数追加：def 级同名参数优先，跳过空名/已声明键 */
    private static void addGlobalParam(HttpUrl.Builder urlBuilder, Set<String> defKeys, JsonNode globalParam) {
        String name = globalParam.has("name") ? globalParam.get("name").asText() : null;
        if (name == null || name.isBlank() || defKeys.contains(name)) {
            return;
        }
        urlBuilder.addQueryParameter(name, globalParam.path(FIELD_VALUE).asText(""));
    }
    /** 分页变量替换：把 ${key} 占位符替换为分页变量值 */
    private static String replacePageVars(String url, Map<String, String> pageVars) {
        if (pageVars == null) {
            return url;
        }
        String replaced = url;
        for (Map.Entry<String, String> e : pageVars.entrySet()) {
            replaced = replaced.replace("${" + e.getKey() + "}", e.getValue());
        }
        return replaced;
    }
    /** Headers 注入（对象形态） */
    private static void applyHeaders(Request.Builder reqBuilder, JsonNode apiDef) {
        JsonNode headers = apiDef.has("headers") ? apiDef.get("headers") : null;
        if (headers != null && headers.isObject()) {
            headers.fieldNames().forEachRemaining(name ->
                    reqBuilder.header(name, headers.get(name).asText()));
        }
    }
    /** 请求体按 bodyType 构造（form-data/x-www-form-urlencoded/xml/raw/json） // by [GLM] CHB S3776 整块提取 */
    private void applyRequestBody(Request.Builder reqBuilder, JsonNode apiDef, Map<String, String> pageVars) {
        String bodyType = apiDef.has("bodyType") ? apiDef.get("bodyType").asText("json") : "json";
        String body = apiDef.has("body") ? apiDef.get("body").asText() : "";
        body = replacePageVars(body, pageVars);
        switch (bodyType) {
            case "form-data" -> reqBuilder.post(buildFormDataBody(body));
            case "x-www-form-urlencoded" -> reqBuilder.post(buildFormUrlEncodedBody(body));
            case "xml" -> reqBuilder.post(RequestBody.create(body, MediaType.parse("application/xml; charset=utf-8")));
            case "raw" -> reqBuilder.post(RequestBody.create(body, MediaType.parse("text/plain; charset=utf-8")));
            default -> reqBuilder.post(RequestBody.create(body, JSON_TYPE));
        }
    }
    /** multipart 表单体构造；body 非法 JSON 时以空表单发送并留痕（等保2.0 B3-25） */
    private static MultipartBody buildFormDataBody(String body) {
        // multipart 构造
        MultipartBody.Builder mb = new MultipartBody.Builder().setType(MultipartBody.FORM);
        try {
            JsonNode fn = MAPPER.readTree(body.isBlank() ? "{}" : body);
            fn.fieldNames().forEachRemaining(name -> mb.addFormDataPart(name, fn.get(name).asText()));
        } catch (Exception e) {
            // 【等保2.0 B3-25】body 非法 JSON 会让请求以空表单发出（上游可能返回错误数据），必须留痕
            log.warn("API 数据源 body 解析失败，本次以空 form-data 发送: error={}", e.getMessage());
        }
        return mb.build();
    }
    /** urlencoded 表单体构造；body 非法 JSON 时以空表单发送并留痕（等保2.0 B3-25） */
    private static FormBody buildFormUrlEncodedBody(String body) {
        FormBody.Builder fb = new FormBody.Builder();
        try {
            JsonNode fn = MAPPER.readTree(body.isBlank() ? "{}" : body);
            fn.fieldNames().forEachRemaining(name -> fb.add(name, fn.get(name).asText()));
        } catch (Exception e) {
            // 【等保2.0 B3-25】同上：非法 body 退化为空表单，需留痕
            log.warn("API 数据源 body 解析失败，本次以空 x-www-form-urlencoded 发送: error={}", e.getMessage());
        }
        return fb.build();
    }
    /** 键值节点的键名：兼容 key / name 两种写法 */
    private static String keyNameOf(JsonNode item) {
        if (item.has("key")) {
            return item.get("key").asText();
        }
        return item.has("name") ? item.get("name").asText() : null;
    }
    /** 键值节点注入（对象 {name:value} 或数组 [{key,value}]） */
    private void applyNameValueNodes(java.util.function.BiConsumer<String, String> adder, JsonNode node) {
        if (node == null) {
            return;
        }
        if (node.isObject()) {
            node.fieldNames().forEachRemaining(name -> adder.accept(name, node.get(name).asText()));
            return;
        }
        if (node.isArray()) {
            for (JsonNode item : node) {
                String key = keyNameOf(item);
                String value = item.has(FIELD_VALUE) ? item.get(FIELD_VALUE).asText() : "";
                if (key != null) {
                    adder.accept(key, value);
                }
            }
        }
    }
    /** 认证注入（飞书 5.3 认证配置） */
    private void applyAuth(Request.Builder reqBuilder, HttpUrl.Builder urlBuilder, JsonNode auth) {
        if (auth == null || !auth.isObject()) {
            return;
        }
        String type = auth.path("type").asText("none");
        switch (type) {
            case "apiKey" -> {
                applyApiKeyAuth(reqBuilder, urlBuilder, auth);
            }
            case "bearer" -> reqBuilder.header(HEADER_AUTHORIZATION, "Bearer " + auth.path("keyValue").asText(""));
            case "basic" -> reqBuilder.header(HEADER_AUTHORIZATION, Credentials.basic(
                    auth.path("username").asText(""), auth.path("password").asText("")));
            case "oauth2" -> {
                String token = getOAuth2Token(auth);
                if (token != null && !token.isBlank()) {
                    reqBuilder.header(HEADER_AUTHORIZATION, "Bearer " + token);
                }
            }
            default -> {
                // none 及未知认证类型：不注入任何认证头（显式空实现）
            }
        }
    }
    /** S1541 拆分辅助：apiKey 认证注入（header/query 二选一，keyName 空白跳过）。 // by [GLM] CHB */
    private void applyApiKeyAuth(Request.Builder reqBuilder, HttpUrl.Builder urlBuilder, JsonNode auth) {
        String keyName = auth.path("keyName").asText("");
        String keyValue = auth.path("keyValue").asText("");
        if (keyName.isBlank()) {
            return;
        }
        if ("query".equals(auth.path("keyLocation").asText("header"))) {
            urlBuilder.addQueryParameter(keyName, keyValue);
        } else {
            reqBuilder.header(keyName, keyValue);
        }
    }
    /** OAuth2 客户端凭证换 token（缓存至过期前 5 分钟） */
    private String getOAuth2Token(JsonNode auth) {
        String tokenUrl = auth.path("tokenUrl").asText("");
        String clientId = auth.path("clientId").asText("");
        String clientSecret = auth.path("clientSecret").asText("");
        if (tokenUrl.isBlank() || clientId.isBlank()) {
            throw new BusinessException("OAuth2 认证缺少 tokenUrl 或 clientId");
        }
        String cacheKey = tokenUrl + "|" + clientId;
        OAuthToken cached = TOKEN_CACHE.getIfPresent(cacheKey);
        if (cached != null && System.currentTimeMillis() < cached.expiresAt()) {
            return cached.accessToken();
        }
        // by [GLM] CHB SEC-009：tokenUrl 是用户可配置的出站点，发请求前必须过内网黑名单
        okhttp3.HttpUrl tokenHttpUrl = HttpUrl.parse(tokenUrl);
        if (tokenHttpUrl == null) {
            throw new BusinessException("OAuth2 tokenUrl 非法: 仅支持 http/https 地址");
        }
        assertSafeTarget(tokenHttpUrl);
        // 统一走带 DNS 钉扎的客户端（原先内联无钉扎客户端）
        OkHttpClient client = buildClient(10);
        FormBody body = new FormBody.Builder()
                .add("grant_type", "client_credentials")
                .add("client_id", clientId)
                .add("client_secret", clientSecret)
                .build();
        Request request = new Request.Builder().url(tokenUrl).post(body).build();
        try (Response response = client.newCall(request).execute()) {
            if (!response.isSuccessful() || response.body() == null) {
                throw new BusinessException("OAuth2 token 获取失败: " + response.code());
            }
            JsonNode node = MAPPER.readTree(response.body().string());
            String accessToken = node.path("access_token").asText("");
            long expiresIn = node.path("expires_in").asLong(3600);
            if (accessToken.isBlank()) {
                throw new BusinessException("OAuth2 token 响应缺少 access_token");
            }
            long expiresAt = System.currentTimeMillis() + Math.max(60, (expiresIn - 300)) * 1000L;
            TOKEN_CACHE.put(cacheKey, new OAuthToken(accessToken, expiresAt));
            return accessToken;
        } catch (BusinessException e) {
            throw e;
        } catch (IOException e) {
            // by [GLM] CHB SEC-025：对外固定文案（tokenUrl/主机细节不回显），原始异常落日志
            log.warn("OAuth2 token 获取失败: tokenUrl={}", tokenUrl, e);
            throw new BusinessException("OAuth2 token 获取失败，请检查 tokenUrl 与客户端凭证", e);
        }
    }
    /**
     * SEC-009 DNS 钉扎：OkHttp 建连只使用本 Dns 返回且已通过内网/环回校验的解析结果。
     * 校验发生在"解析→建连"的同一次 lookup 内，connect 使用校验过的 IP，关闭校验与建连之间的
     * DNS 重绑定 TOCTOU 窗口（校验时公网、建连时解析翻转为内网的攻击路径）。
     * // by [GLM] CHB SEC-009
     */
    private static final Dns SAFE_DNS = hostname -> {
        java.net.InetAddress[] addrs;
        try {
            addrs = java.net.InetAddress.getAllByName(hostname);
        } catch (Exception e) {
            throw new java.net.UnknownHostException("API 主机解析失败: " + hostname);
        }
        assertAddressesSafe(hostname, addrs);
        return Arrays.asList(addrs);
    };
    private OkHttpClient buildClient(int timeoutSeconds) {
        return new OkHttpClient.Builder()
                .connectTimeout(timeoutSeconds, TimeUnit.SECONDS)
                .readTimeout(timeoutSeconds, TimeUnit.SECONDS)
                // SEC-009：所有出站请求统一挂钉扎 DNS（含重定向后的再次建连，每次 lookup 重新校验）
                .dns(SAFE_DNS)
                .build();
    }
    private String inferType(Object value) {
        if (value == null) {
            return DEFAULT_FIELD_TYPE;
        }
        if (value instanceof Integer || value instanceof Long) {
            return "int";
        }
        if (value instanceof Float || value instanceof Double) {
            return "decimal";
        }
        if (value instanceof Boolean) {
            return "boolean";
        }
        return DEFAULT_FIELD_TYPE;
    }
    /** 等保 SSRF 整改：出站目标禁环回/内网/链路本地地址（DNS 解析后逐一校验）// by [GLM] ZR */
    private void assertSafeTarget(okhttp3.HttpUrl url) {
        if (url == null) {
            return;
        }
        String host = url.host();
        if (host == null || host.isBlank()) {
            throw new BusinessException("API 地址缺失主机名");
        }
        java.net.InetAddress[] addrs;
        try {
            addrs = java.net.InetAddress.getAllByName(host);
        } catch (Exception e) {
            throw new BusinessException("API 主机解析失败: " + host);
        }
        assertAddressesSafe(host, addrs);
    }
    /**
     * SEC-009：解析结果逐 IP 校验。硬红线（环回/链路本地/任意本地/CGNAT）永不放行；
     * 站点内网（10/172.16-31/192.168）与 IPv6 ULA 需命中
     * {@code warehouse.datasource.internal-whitelist} 才放行，与 JDBC 数据源共用同一份白名单。
     * 白名单同时匹配配置里的 host 与 DNS 解析出的 IP（防域名解析翻转绕过的重绑定攻击）。
     * // by [GLM] ZR
     */
    static void assertAddressesSafe(String host, java.net.InetAddress[] addrs) {
        for (java.net.InetAddress addr : addrs) {
            boolean hardBlocked = addr.isLoopbackAddress() || addr.isLinkLocalAddress()
                    || addr.isAnyLocalAddress() || isCgnat(addr);
            if (hardBlocked) {
                throw new BusinessException("API 地址禁止指向内网/环回地址: " + addr.getHostAddress());
            }
            boolean internal = addr.isSiteLocalAddress() || isUniqueLocalIpv6(addr);
            if (internal && !isWhitelistedTarget(host, addr)) {
                throw new BusinessException("API 地址禁止指向内网/环回地址: " + addr.getHostAddress());
            }
        }
    }
    /** 目标主机或解析出的 IP 命中内网白名单即放行（JDBC 与 API 数据源共用同一份配置） */
    private static boolean isWhitelistedTarget(String host, java.net.InetAddress addr) {
        return JdbcUrlSanitizer.isWhitelistedHost(host)
                || JdbcUrlSanitizer.isWhitelistedHost(addr.getHostAddress());
    }
    /** CGNAT 段 100.64.0.0/10（运营商级 NAT，含部分云内网段） // by [GLM] CHB */
    private static boolean isCgnat(java.net.InetAddress addr) {
        if (!(addr instanceof java.net.Inet4Address)) {
            return false;
        }
        byte[] b = addr.getAddress();
        return (b[0] & 0xFF) == 100 && (b[1] & 0xFF) >= 64 && (b[1] & 0xFF) <= 127;
    }
    /** IPv6 唯一本地地址 fc00::/7 // by [GLM] CHB */
    private static boolean isUniqueLocalIpv6(java.net.InetAddress addr) {
        if (!(addr instanceof java.net.Inet6Address)) {
            return false;
        }
        byte[] b = addr.getAddress();
        return (b[0] & 0xFE) == 0xFC;
    }
}


