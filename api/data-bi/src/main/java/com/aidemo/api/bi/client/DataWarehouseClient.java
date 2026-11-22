//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S3776：executeChartDataQuery 拆分令牌构建与 HTTP 调用（语义不变）
//@AI-GEN:2026-11-04 [MOD] by [GLM] CHB
//@AI-GEN:2026-11-06 [FIX] by [GLM] CHB - RestClient 补连接/读超时(5s/60s，压测 P0)：原零超时导致 data-warehouse 拥塞时 data-bi 线程被无限挂起逐级传导 503
//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID：对端 GET 端点（ai/datasets/fields、ai/digest、ai/recommend、chart/user-context）
// 翻转为 POST + JSON body（Wave A 同批，与 data-warehouse Controller 同步改）
//@AI-GEN:2026-11-13 [MOD] by [GLM] CHB - A6：出站客户端改走 common RestClients 统一超时入口
//@AI-GEN:2026-11-14 [MOD] by [GLM] CHB - A10：直连地址改 lb:// + 配置（warehouse.base-url），走 Nacos 服务发现与 LoadBalancer
package com.aidemo.api.bi.client;

import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.http.RestClients;
import com.aidemo.common.result.Result;
import com.aidemo.common.util.JwtService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.List;
import java.util.Map;

/**
 * 数据仓库服务客户端
 * 通过 RestClient 调用 data-warehouse 的图表数据查询 API
 */
@Slf4j
@Component
public class DataWarehouseClient {
    //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB Sonar S1192：重复字面量提取常量（身份头/请求键名）
    private static final String HEADER_USER_ID = "X-User-Id";
    private static final String HEADER_OPERATOR_ID = "X-Operator-Id";
    private static final String HEADER_OPERATOR_NAME = "X-Operator-Name";
    private static final String KEY_DATASET_ID = "datasetId";
    private static final String KEY_TABLE_ID = "tableId";
    private static final String KEY_USER_ID = "userId";
    private static final String KEY_USER_CONTEXT = "userContext";


    private final RestClient restClient;
    private final JwtService jwtService;
    /** 【等保2.0】服务间共享密钥 //@AI-GEN:2026-10-27 [NEW] by [GLM] ZR */
    private final String internalToken;

    public DataWarehouseClient(JwtService jwtService,
            @Qualifier("loadBalancedRestClientBuilder") RestClient.Builder lbBuilder,
            @Value("${warehouse.base-url:lb://data-warehouse}") String baseUrl,
            @Value("${aidemo.internal-token:}") String internalToken) {
        this.jwtService = jwtService;
        this.internalToken = internalToken;
        // //@AI-GEN:2026-11-06 [FIX] by [GLM] CHB 超时对齐 meeting-management 样板（SimpleClientHttpRequestFactory）
        // //@AI-GEN:2026-11-13 [MOD] by [GLM] CHB A6：统一走 RestClients；warehouse 侧 Doris queryTimeout=30s，读超时留一倍余量
        // //@AI-GEN:2026-11-14 [MOD] by [GLM] CHB A10：lb:// 经 @LoadBalanced Builder（clone 后追加本客户端配置，避免污染共享 Bean）
        this.restClient = lbBuilder.clone()
                .baseUrl(baseUrl)
                .requestFactory(RestClients.simpleRequestFactory(Duration.ofSeconds(5), Duration.ofSeconds(60)))
                .requestInterceptor(identityInterceptor(internalToken))
                .defaultHeader("X-Internal-Token", internalToken) //@AI-GEN:2026-10-27 [MOD] by [GLM] ZR 等保服务间鉴权
                .build();
        log.info("[warehouse] 客户端初始化, baseUrl={}", baseUrl);
    }

    /**
     * //@AI-GEN:2026-10-28 [NEW] by [GLM] ZR 等保审计：内部调用转发当前登录用户身份头（操作日志可归因到真实操作人）
     * //@AI-GEN:2026-11-04 [MOD] by [GLM] CHB 转发后补签 X-User-Ts/X-User-Sig（B2-A3 守卫要求）；
     * 包内可见以便单测装配到桩工厂验证。
     */
    static org.springframework.http.client.ClientHttpRequestInterceptor identityInterceptor(String internalToken) {
        return (request, body, execution) -> {
            var attrs = org.springframework.web.context.request.RequestContextHolder.getRequestAttributes();
            if (attrs instanceof org.springframework.web.context.request.ServletRequestAttributes sra) {
                for (String h : new String[]{HEADER_USER_ID, "X-Username", HEADER_OPERATOR_ID, HEADER_OPERATOR_NAME}) {
                    String v = sra.getRequest().getHeader(h);
                    if (v != null && !v.isBlank()) {
                        request.getHeaders().set(h, v);
                    }
                }
            }
            signIdentityHeaders(request.getHeaders(), internalToken);
            return execution.execute(request, body);
        };
    }

    /**
     * 获取数据集字段列表
     * //@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID：对端翻转 POST + body {"id":…}
     */
    @SuppressWarnings("unchecked")
    public Map<String, Object> getDatasetFields(Long datasetId) {
        try {
            Result result = restClient.post()
                    .uri("/api/warehouse/ai/datasets/fields")
                    .body(Map.of("id", datasetId))
                    .retrieve()
                    .body(Result.class);
            if (result != null && result.getCode() == 200) {
                return (Map<String, Object>) result.getData();
            }
            throw new BusinessException("获取字段列表失败: " + (result != null ? result.getMessage() : "无响应"));
        } catch (Exception e) {
            log.error("调用 data-warehouse 获取字段列表失败, datasetId={}", datasetId, e);
            throw new BusinessException("获取字段列表服务不可用，请稍后重试");
        }
    }

    /**
     * 获取数据摘要
     * //@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID：对端翻转 POST + body {KEY_DATASET_ID:…}
     */
    @SuppressWarnings("unchecked")
    public Map<String, Object> getDatasetDigest(Long datasetId) {
        try {
            Result result = restClient.post()
                    .uri("/api/warehouse/ai/digest")
                    .body(Map.of(KEY_DATASET_ID, datasetId))
                    .retrieve()
                    .body(Result.class);
            if (result != null && result.getCode() == 200) {
                return (Map<String, Object>) result.getData();
            }
            throw new BusinessException("获取数据摘要失败: " + (result != null ? result.getMessage() : "无响应"));
        } catch (Exception e) {
            log.error("调用 data-warehouse 获取数据摘要失败, datasetId={}", datasetId, e);
            throw new BusinessException("获取数据摘要服务不可用，请稍后重试");
        }
    }

    /**
     * 获取推荐配置
     * //@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID：对端翻转 POST + body {KEY_DATASET_ID:…}
     */
    @SuppressWarnings("unchecked")
    public Map<String, Object> getDatasetRecommend(Long datasetId) {
        try {
            Result result = restClient.post()
                    .uri("/api/warehouse/ai/recommend")
                    .body(Map.of(KEY_DATASET_ID, datasetId))
                    .retrieve()
                    .body(Result.class);
            if (result != null && result.getCode() == 200) {
                return (Map<String, Object>) result.getData();
            }
            throw new BusinessException("获取推荐配置失败: " + (result != null ? result.getMessage() : "无响应"));
        } catch (Exception e) {
            log.error("调用 data-warehouse 获取推荐配置失败, datasetId={}", datasetId, e);
            throw new BusinessException("获取推荐配置服务不可用，请稍后重试");
        }
    }

    /**
     * 统一查询
     */
    @SuppressWarnings("unchecked")
    public Map<String, Object> queryData(Map<String, Object> request) {
        try {
            Result result = restClient.post()
                    .uri("/api/warehouse/ai/query")
                    .body(request)
                    .retrieve()
                    .body(Result.class);
            if (result != null && result.getCode() == 200) {
                return (Map<String, Object>) result.getData();
            }
            throw new BusinessException("统一查询失败: " + (result != null ? result.getMessage() : "无响应"));
        } catch (Exception e) {
            log.error("调用 data-warehouse 统一查询失败", e);
            throw new BusinessException("统一查询服务不可用，请稍后重试");
        }
    }

    /**
     * 查询会议看板物化数据集，并将日期范围下推到 Doris。
     * datasetId 必须来自会议看板设置，生产配置指向 mat_meeting_board_detail 的 db 类型数据集。
     */
    @SuppressWarnings("unchecked")
    public List<Map<String, Object>> getMeetingDetail(Long datasetId, java.time.LocalDate startInclusive,
                                                       java.time.LocalDate endExclusive) {
        if (datasetId == null) {
            throw new BusinessException("会议看板物化数据集未配置");
        }
        if (startInclusive == null || endExclusive == null || !startInclusive.isBefore(endExclusive)) {
            throw new BusinessException("会议查询时间范围无效");
        }
        try {
            Map<String, Object> request = new java.util.HashMap<>();
            request.put(KEY_TABLE_ID, datasetId);
            request.put("resultCount", 100000);
            request.put("customFilter", "[{\"originName\":\"start_time\",\"operator\":\">=\",\"value\":\""
                    + startInclusive + "\"},{\"originName\":\"start_time\",\"operator\":\"<\",\"value\":\""
                    + endExclusive + "\"}]");
            Result<?> result = restClient.post()
                    .uri("/api/warehouse/chart/data")
                    .body(request)
                    .retrieve()
                    .body(Result.class);
            if (result != null && result.getCode() == 200) {
                Map<String, Object> data = (Map<String, Object>) result.getData();
                Object rows = data.get("rows");
                return rows instanceof List ? (List<Map<String, Object>>) rows : java.util.List.of();
            }
            throw new BusinessException("会议明细物化数据查询失败: " + (result != null ? result.getMessage() : "无响应"));
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            log.error("调用 data-warehouse 会议物化数据查询失败, datasetId={}", datasetId, e);
            throw new BusinessException("会议物化数据服务不可用，请稍后重试");
        }
    }

    /**
     * //@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID：对端 /chart/user-context 翻转 POST + body {KEY_USER_ID:…}；
     * 对端 userId=当前登录用户强校验保留（X-User-Id 头 + Authorization 继续透传）。
     */
    @SuppressWarnings("unchecked")
    public Map<String, Object> getUserContext(String userId, String authorization) {
        try {
            Result<?> result = restClient.post()
                    .uri("/api/warehouse/chart/user-context")
                    .header(HEADER_USER_ID, userId)
                    .header("Authorization", authorization)
                    .body(Map.of(KEY_USER_ID, Long.valueOf(userId)))
                    .retrieve().body(Result.class);
            if (result != null && result.getCode() == 200) return (Map<String, Object>) result.getData();
            throw new BusinessException("获取分享者上下文失败");
        } catch (Exception e) {
            throw new BusinessException("无法解析完整分享者上下文，不能创建公开链接");
        }
    }

    /**
     * 数据集存在性探测（模板应用降级用）：调用 data-warehouse 既有端点 GET /ai/datasets/fields。
     * 数据集删除时其字段级联清理（DatasetServiceImpl#delete → fieldMapper.deleteByTableId），
     * 故"调用成功且字段列表非空"= 数据集可用；字段为空 = 数据集缺失/已删除。
     *
     * @return true=数据集存在；false=数据集缺失（调用成功但无字段）；null=服务不可用等无法判定
     *         （调用方应跳过降级，保持图表原样）。 //@AI-GEN:2026-11-11 [NEW] by [GLM] ZR（问题44）
     */
    public Boolean datasetHasFields(Long datasetId) {
        try {
            Result result = restClient.get()
                    .uri(uriBuilder -> uriBuilder.path("/api/warehouse/ai/datasets/fields")
                            .queryParam("id", datasetId).build())
                    .retrieve()
                    .body(Result.class);
            if (result == null || result.getCode() != 200) {
                return null;
            }
            return result.getData() instanceof List<?> fields && !fields.isEmpty();
        } catch (Exception e) {
            log.warn("[datasetHasFields] 数据集存在性探测失败, datasetId={}: {}", datasetId, e.getMessage());
            return null;
        }
    }

    /**
     * 获取图表数据 - 代理到 data-warehouse 的 SQL 查询引擎
     */
    @SuppressWarnings("unchecked")
    public Map<String, Object> getChartData(Map<String, Object> request) {
        return getChartData(request, null, null);
    }

    /**
     * 带用户身份的图表查询：SQL 参数系统注入（CURRENT_USER_*）需要用户上下文。
     * //@AI-GEN:2026-10-16 [NEW] by [GLM] ZR
     */
    public Map<String, Object> getChartData(Map<String, Object> request, String userId, String operatorName) {
        request.remove(KEY_USER_CONTEXT);
        return executeChartDataQuery(request, userId, operatorName, false);
    }

    public Map<String, Object> getChartDataWithUserContext(Map<String, Object> request, Map<String, Object> userContext) {
        request.put(KEY_USER_CONTEXT, userContext);
        return executeChartDataQuery(request, String.valueOf(userContext.get(KEY_USER_ID)),
                String.valueOf(userContext.get("username")), true);
    }

    //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB Sonar S3776：拆分服务令牌构建与 HTTP 调用（映射/鉴权/异常语义不变）
    private Map<String, Object> executeChartDataQuery(Map<String, Object> request, String userId,
                                                       String operatorName, boolean trustedContext) {
        try {
            // 前端发送 datasetId，但 data-warehouse 期望 tableId，需要映射
            if (request.containsKey(KEY_DATASET_ID) && !request.containsKey(KEY_TABLE_ID)) {
                request.put(KEY_TABLE_ID, request.remove(KEY_DATASET_ID));
            }
            String serviceToken = trustedContext
                    ? buildDatasetContextToken(request, userId)
                    : buildOperatorToken(userId, operatorName);
            return postChartData(request, userId, operatorName, serviceToken);
        } catch (Exception e) {
            log.error("调用 data-warehouse 图表查询失败", e);
            throw new BusinessException("数据查询服务不可用，请稍后重试");
        }
    }

    /** 分享上下文令牌构建：校验部门与用户一致性后签发（trustedContext 分支） */
    private String buildDatasetContextToken(Map<String, Object> request, String userId) {
        Object userContextValue = request.get(KEY_USER_CONTEXT);
        if (!(userContextValue instanceof Map<?, ?> context)) {
            return null;
        }
        Long contextUserId = Long.valueOf(String.valueOf(context.get(KEY_USER_ID)));
        Long deptId = Long.valueOf(String.valueOf(context.get("deptId")));
        String username = String.valueOf(context.get("username"));
        Object rawDeptIds = context.get("deptIds");
        if (!(rawDeptIds instanceof List<?> ids) || ids.isEmpty()) {
            throw new BusinessException("分享者部门上下文为空");
        }
        List<String> deptIds = ids.stream().map(String::valueOf).toList();
        if (userId != null && !userId.equals(String.valueOf(contextUserId))) {
            throw new BusinessException("分享者上下文用户不匹配");
        }
        return jwtService.generateDatasetContextToken(contextUserId, username, deptId, deptIds);
    }

    /** 操作人令牌构建（userId 非空时签发普通服务令牌） */
    private String buildOperatorToken(String userId, String operatorName) {
        return userId != null && !userId.isBlank() ? jwtService.generateToken(Long.valueOf(userId), operatorName) : null;
    }

    /** 发起图表查询 HTTP 调用：成功回数据，否则抛业务异常 */
    @SuppressWarnings("unchecked")
    private Map<String, Object> postChartData(Map<String, Object> request, String userId,
                                              String operatorName, String serviceToken) {
        String authorization = serviceToken;
        Result<?> result = restClient.post()
                .uri("/api/warehouse/chart/data")
                .headers(h -> {
                    if (userId != null && !userId.isBlank()) h.set(HEADER_USER_ID, userId);
                    if (operatorName != null && !operatorName.isBlank()) h.set(HEADER_OPERATOR_NAME, operatorName);
                    if (authorization != null) h.setBearerAuth(authorization);
                })
                .body(request)
                .retrieve()
                .body(Result.class);
        if (result != null && result.getCode() == 200) {
            return (Map<String, Object>) result.getData();
        }
        throw new BusinessException("数据查询失败: " + (result != null ? result.getMessage() : "无响应"));
    }

    /**
     * 【等保2.0 B2-A3】下游 identityHeaderGuardFilter 要求：携带 X-Operator-Id/X-User-Id 的请求
     * 必须带网关同源签名（HMAC-SHA256(subject:ts, internalToken)，hex 小写），否则一律 401。
     * 这里在发出前对最终身份头补签，与网关 AuthFilter.signIdentity 同构；
     * subject 取值与守卫一致（优先 X-Operator-Id）。
     * //@AI-GEN:2026-11-04 [NEW] by [GLM] CHB
     */
    static void signIdentityHeaders(org.springframework.http.HttpHeaders headers, String internalToken) {
        String operatorId = headers.getFirst(HEADER_OPERATOR_ID);
        String userId = headers.getFirst(HEADER_USER_ID);
        String subject = operatorId != null && !operatorId.isBlank() ? operatorId : userId;
        if (subject == null || subject.isBlank()) {
            return; // 未声明身份，无需签名
        }
        if (internalToken == null || internalToken.isBlank()) {
            // 令牌缺失无法补签：剥离身份声明退化为匿名+Bearer，避免下游守卫必然 401
            log.warn("aidemo.internal-token 未配置，无法签名身份头，已剥离身份头降级为匿名调用");
            headers.remove(HEADER_USER_ID);
            headers.remove(HEADER_OPERATOR_ID);
            headers.remove("X-Username");
            headers.remove(HEADER_OPERATOR_NAME);
            return;
        }
        String ts = String.valueOf(System.currentTimeMillis() / 1000);
        headers.set("X-User-Ts", ts);
        headers.set("X-User-Sig", hmacSha256Hex(subject + ":" + ts, internalToken));
    }

    /** HMAC-SHA256，十六进制小写；与网关 signIdentity、下游 ServletRequestUtil 校验对齐 */
    private static String hmacSha256Hex(String data, String key) {
        try {
            javax.crypto.Mac mac = javax.crypto.Mac.getInstance("HmacSHA256");
            mac.init(new javax.crypto.spec.SecretKeySpec(
                    key.getBytes(java.nio.charset.StandardCharsets.UTF_8), "HmacSHA256"));
            return java.util.HexFormat.of().formatHex(
                    mac.doFinal(data.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        } catch (Exception e) {
            log.warn("身份头签名失败: {}", e.getMessage());
            return "";
        }
    }
}
