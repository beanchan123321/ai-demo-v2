// by [GLM] ZR
// by [GLM] CHB - Sonar S1854/S1481：requireApi 存在性校验保留调用、去未使用局部变量
package com.aidemo.api.warehouse.service.impl;
import com.aidemo.api.warehouse.config.PublishedApiTokenCodec;
import com.aidemo.api.warehouse.entity.DwDatasetTable;
import com.aidemo.api.warehouse.entity.DwPublishedApi;
import com.aidemo.api.warehouse.mapper.DwDatasetTableMapper;
import com.aidemo.api.warehouse.mapper.DwPublishedApiMapper;
import com.aidemo.api.warehouse.service.DatasetService;
import com.aidemo.api.warehouse.service.PublishedApiParamGuard;
import com.aidemo.api.warehouse.service.PublishedApiService;
import com.aidemo.api.warehouse.vo.DatasetPreviewRequest;
import com.aidemo.api.warehouse.vo.PublishedApiRequest;
import com.aidemo.api.warehouse.provider.QueryResult;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.util.IdUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.HexFormat;
/**
 * 数据集发布接口服务：发布/启停/令牌管理与开放访问查询。
 *
 * <p><b>开放接口失败限流（B2-C4）</b>：{@code /open/**} 是无需登录的公网入口，
 * 此前可无限次猜测 apiCode / token（令牌 32 位高熵，但接口编码只有 8 位，且失败响应可用于枚举）。
 * 现按 apiCode 维度在 Redis 累计失败次数：达到阈值后锁定 {@code lock-seconds}，成功校验则清零。
 * 计数键不直接用 apiCode（避免超长/特殊字符键注入），而是 SHA-256 前 32 位十六进制。
 *
 * <p>限流维度取 apiCode 而非 IP：入口流量经网关，{@code X-Forwarded-For} 由客户端可控，
 * 按 IP 计数既能被轮换请求头绕过，也可能被伪造他人 IP 造成误锁。Redis 不可用时降级放行并 WARN，
 * 保证开放接口可用性（安全边界仍在令牌摘要校验）。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PublishedApiServiceImpl implements PublishedApiService {
    private final DwPublishedApiMapper publishedApiMapper;
    private final DwDatasetTableMapper datasetMapper;
    private final DatasetService datasetService;
    private final StringRedisTemplate redisTemplate;
    private final PublishedApiParamGuard publishedApiParamGuard;
    private static final String FAIL_KEY_PREFIX = "warehouse:open-api:fail:";
    private static final int MAX_API_CODE_LENGTH = 64;
    /** 同一 apiCode 在窗口内允许的失败次数 */
    @Value("${warehouse.open-api.fail-threshold:10}")
    private int failThreshold = 10;
    /** 触发阈值后的锁定时长（秒），同时也是失败计数的窗口长度 */
    @Value("${warehouse.open-api.lock-seconds:60}")
    private long lockSeconds = 60;
    private static final String CODE_ALPHABET = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789";
    private static final int CODE_LENGTH = 8;
    private static final int TOKEN_LENGTH = 32;
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int OPEN_MAX_PAGE_SIZE = 1000;
    @Override
    public DwPublishedApi publish(PublishedApiRequest request, String userId) {
        if (request.getDatasetId() == null) {
            throw new BusinessException(400, "数据集 ID 不能为空");
        }
        if (request.getName() == null || request.getName().isBlank()) {
            throw new BusinessException(400, "接口名称不能为空");
        }
        DwDatasetTable dataset = datasetMapper.selectById(request.getDatasetId());
        if (dataset == null) {
            throw new BusinessException("数据集不存在");
        }
        DwPublishedApi existing = publishedApiMapper.selectByDatasetId(request.getDatasetId());
        if (existing != null) {
            throw new BusinessException(400, "该数据集已发布接口（" + existing.getName() + "），请先删除后再重新发布");
        }
        // by [GLM] ZR 发布准入：开放接口免登录、无用户上下文，含"系统注入+依赖登录人"参数的数据集
        // 发布后必然查询失败（SqlParamInjector.requireUser 抛错），在创建时直接拦截并给出可执行的替代方案
        // by [GLM] ZR 校验逻辑抽到 PublishedApiParamGuard，编辑/重新启用入口复用同一口径
        publishedApiParamGuard.assertPublishable(dataset.getInfo(), dataset.getId(), "发布");
        DwPublishedApi entity = new DwPublishedApi();
        entity.setId(IdUtil.nextId());
        entity.setName(request.getName().trim());
        entity.setDatasetId(request.getDatasetId());
        entity.setApiCode(generateUniqueCode());
        // 【等保2.0 B2-C3】只落摘要 + 随机盐，明文不写库；明文仅在本次响应一次性返回
        String plaintext = generateToken();
        String salt = PublishedApiTokenCodec.newSalt();
        entity.setToken("");                       // 历史列保持 NOT NULL，新行置空
        entity.setTokenSalt(salt);
        entity.setTokenHash(PublishedApiTokenCodec.hash(salt, plaintext));
        entity.setDescription(request.getDescription());
        entity.setStatus(1);
        entity.setCreateBy(userId);
        publishedApiMapper.insert(entity);
        log.info("[publish] 数据集发布为接口, datasetId={}, apiId={}, code={}", request.getDatasetId(), entity.getId(), entity.getApiCode());
        return withOneTimeToken(entity, plaintext);
    }
    @Override
    public DwPublishedApi getByDataset(Long datasetId) {
        return sanitize(publishedApiMapper.selectByDatasetId(datasetId));
    }
    @Override
    public DwPublishedApi update(Long id, PublishedApiRequest request) {
        DwPublishedApi existing = requireApi(id); // 存在性校验（不存在即 404 业务异常）+ 启用前复核数据集参数
        DwPublishedApi patch = new DwPublishedApi();
        patch.setId(id);
        applyUpdatePatch(patch, request, existing);
        publishedApiMapper.updateById(patch);
        log.info("[update] 接口更新, id={}, status={}", id, request.getStatus());
        return sanitize(publishedApiMapper.selectById(id));
    }

    /** S1541 拆分辅助：应用名称/描述/状态更新（空名校验、状态白名单与停用→启用复核文案不变）。 */
    private void applyUpdatePatch(DwPublishedApi patch, PublishedApiRequest request, DwPublishedApi existing) {
        if (request.getName() != null) {
            if (request.getName().isBlank()) {
                throw new BusinessException(400, "接口名称不能为空");
            }
            patch.setName(request.getName().trim());
        }
        if (request.getDescription() != null) {
            patch.setDescription(request.getDescription());
        }
        if (request.getStatus() != null) {
            if (request.getStatus() != 0 && request.getStatus() != 1) {
                throw new BusinessException(400, "状态仅支持 1=启用 0=停用");
            }
            recheckDatasetBeforeEnable(request, existing);
            patch.setStatus(request.getStatus());
        }
    }

    /** S1541 拆分辅助：停用→启用前复核数据集参数（编辑拦截与发布拦截之间的最后一道闸）。 */
    private void recheckDatasetBeforeEnable(PublishedApiRequest request, DwPublishedApi existing) {
        // by [GLM] ZR 停用→启用时复核：数据集在这期间可能被改成含用户上下文参数的版本，
        // 而编辑拦截（DatasetServiceImpl.update）与发布拦截都在启用前存在时间窗，启用是最后一道闸
        if (request.getStatus() == 1 && (existing.getStatus() == null || existing.getStatus() != 1)) {
            DwDatasetTable dataset = datasetMapper.selectById(existing.getDatasetId());
            if (dataset != null) {
                publishedApiParamGuard.assertPublishable(dataset.getInfo(), dataset.getId(), "启用");
            }
        }
    }
    @Override
    public DwPublishedApi refreshToken(Long id) {
        requireApi(id);
        // 【等保2.0 B2-C3】重置即轮换：新盐 + 新摘要，旧明文立即失效且不可从库中还原
        String plaintext = generateToken();
        String salt = PublishedApiTokenCodec.newSalt();
        DwPublishedApi patch = new DwPublishedApi();
        patch.setId(id);
        patch.setToken("");
        patch.setTokenSalt(salt);
        patch.setTokenHash(PublishedApiTokenCodec.hash(salt, plaintext));
        publishedApiMapper.updateById(patch);
        log.info("[refreshToken] 接口令牌已重置, id={}", id);
        return withOneTimeToken(publishedApiMapper.selectById(id), plaintext);
    }
    @Override
    public void delete(Long id) {
        requireApi(id);
        publishedApiMapper.deleteById(id);
        log.info("[delete] 接口已删除, id={}", id);
    }
    @Override
    public QueryResult queryOpen(String code, String token, Integer pageNum, Integer pageSize) {
        if (code == null || code.isBlank() || code.length() > MAX_API_CODE_LENGTH) {
            throw new BusinessException(404, "接口不存在");
        }
        // 【等保2.0 B2-C4】先查失败计数，再查库/校验令牌
        checkOpenApiBudget(code);
        DwPublishedApi api = publishedApiMapper.selectByCode(code);
        if (api == null) {
            recordOpenApiFailure(code);
            throw new BusinessException(404, "接口不存在");
        }
        // 【等保2.0 B2-C3/C4】优先摘要校验（定长比较）；历史行仍是明文/ENCv1 密文，
        // 兼容校验通过后立即升级为摘要，下次起走新路径
        if (token == null || token.isBlank() || !tokenMatches(api, token)) {
            recordOpenApiFailure(code);
            throw new BusinessException(401, "访问令牌无效");
        }
        if (api.getStatus() == null || api.getStatus() != 1) {
            throw new BusinessException(403, "接口已停用");
        }
        // 校验通过后清零，避免正常调用被历史失败计数误伤
        clearOpenApiFailures(code);
        DwDatasetTable dataset = requireOpenApiDataset(api);
        return datasetService.preview(buildDatasetPreviewRequest(dataset, pageNum, pageSize));
    }

    /** S1541 拆分辅助：加载开放接口关联的数据集，缺失即 404（文案不变）。 */
    private DwDatasetTable requireOpenApiDataset(DwPublishedApi api) {
        DwDatasetTable dataset = datasetMapper.selectById(api.getDatasetId());
        if (dataset == null) {
            throw new BusinessException(404, "接口关联的数据集不存在");
        }
        return dataset;
    }

    /** S1541 拆分辅助：由数据集构造预览请求（默认页码/页大小与上限语义不变）。 */
    private DatasetPreviewRequest buildDatasetPreviewRequest(DwDatasetTable dataset, Integer pageNum, Integer pageSize) {
        DatasetPreviewRequest request = new DatasetPreviewRequest();
        request.setTableId(dataset.getId());
        request.setDatasourceId(dataset.getDatasourceId());
        request.setType(dataset.getType());
        request.setInfo(dataset.getInfo());
        request.setDorisTable(dataset.getDorisTable());
        request.setPageNum(pageNum != null && pageNum > 0 ? pageNum : 1);
        request.setPageSize(pageSize != null && pageSize > 0 ? Math.min(pageSize, OPEN_MAX_PAGE_SIZE) : 100);
        return request;
    }
    /**
     * 失败预算检查：达到阈值直接 429，不再查库/校验令牌（同时降低被枚举的成本）。
     */
    private void checkOpenApiBudget(String code) {
        try {
            String value = redisTemplate.opsForValue().get(failKey(code));
            if (value != null && Long.parseLong(value) >= failThreshold) {
                throw new BusinessException(429, "请求过于频繁，请稍后重试");
            }
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            // Redis 不可用时降级放行，避免开放接口整体不可用
            log.warn("[queryOpen] 限流计数不可用，本次降级放行: {}", e.getMessage());
        }
    }
    private void recordOpenApiFailure(String code) {
        try {
            String key = failKey(code);
            Long count = redisTemplate.opsForValue().increment(key);
            if (count != null && count == 1L) {
                redisTemplate.expire(key, Duration.ofSeconds(lockSeconds));
            }
        } catch (Exception e) {
            log.warn("[queryOpen] 失败计数写入失败: {}", e.getMessage());
        }
    }
    private void clearOpenApiFailures(String code) {
        try {
            redisTemplate.delete(failKey(code));
        } catch (Exception e) {
            log.warn("[queryOpen] 失败计数清理失败: {}", e.getMessage());
        }
    }
    private static String failKey(String code) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            String digest = HexFormat.of().formatHex(md.digest(code.getBytes(StandardCharsets.UTF_8)));
            return FAIL_KEY_PREFIX + digest.substring(0, 32);
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 不可用", e);
        }
    }
    private DwPublishedApi requireApi(Long id) {
        DwPublishedApi entity = publishedApiMapper.selectById(id);
        if (entity == null) {
            throw new BusinessException("接口不存在");
        }
        return entity;
    }
    /**
     * 令牌校验：有摘要走摘要；否则视为历史行，明文定长比较并在成功后自动升级为摘要。
     */
    private boolean tokenMatches(DwPublishedApi api, String presented) {
        String hash = api.getTokenHash();
        String salt = api.getTokenSalt();
        if (hash != null && !hash.isEmpty() && salt != null && !salt.isEmpty()) {
            return PublishedApiTokenCodec.verify(salt, hash, presented);
        }
        // 历史行兼容（token 已由 TypeHandler 解密为明文）
        String legacy = api.getToken();
        if (legacy == null || legacy.isEmpty() || !PublishedApiTokenCodec.verifyPlain(legacy, presented)) {
            return false;
        }
        try {
            String newSalt = PublishedApiTokenCodec.newSalt();
            DwPublishedApi patch = new DwPublishedApi();
            patch.setId(api.getId());
            patch.setToken("");
            patch.setTokenSalt(newSalt);
            patch.setTokenHash(PublishedApiTokenCodec.hash(newSalt, presented));
            publishedApiMapper.updateById(patch);
            log.info("[queryOpen] 历史明文令牌已升级为摘要, id={}", api.getId());
        } catch (Exception e) {
            // 升级失败不影响本次校验结果
            log.warn("[queryOpen] 令牌摘要升级失败, id={}: {}", api.getId(), e.getMessage());
        }
        return true;
    }
    /** 剔除令牌字段，避免摘要/盐（以及历史明文）通过接口外泄 */
    private DwPublishedApi sanitize(DwPublishedApi api) {
        if (api == null) {
            return null;
        }
        api.setToken(null);
        api.setTokenHash(null);
        api.setTokenSalt(null);
        return api;
    }
    /** 仅发布/重置时返回一次明文令牌 */
    private DwPublishedApi withOneTimeToken(DwPublishedApi api, String plaintext) {
        sanitize(api);
        if (api != null) {
            api.setPlaintextToken(plaintext);
        }
        return api;
    }
    private String generateUniqueCode() {
        for (int i = 0; i < 5; i++) {
            String code = randomString(CODE_LENGTH);
            if (publishedApiMapper.selectByCode(code) == null) {
                return code;
            }
        }
        throw new BusinessException("接口编码生成失败，请重试");
    }
    private String generateToken() {
        return randomString(TOKEN_LENGTH);
    }
    private String randomString(int length) {
        StringBuilder sb = new StringBuilder(length);
        for (int i = 0; i < length; i++) {
            sb.append(CODE_ALPHABET.charAt(RANDOM.nextInt(CODE_ALPHABET.length())));
        }
        return sb.toString();
    }
}
