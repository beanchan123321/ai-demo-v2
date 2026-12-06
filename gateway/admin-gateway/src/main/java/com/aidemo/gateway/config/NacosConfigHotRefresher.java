package com.aidemo.gateway.config;

import com.alibaba.nacos.api.NacosFactory;
import com.alibaba.nacos.api.config.ConfigService;
import com.alibaba.nacos.api.config.listener.Listener;
import lombok.extern.slf4j.Slf4j;
import org.springframework.aop.framework.AopProxyUtils;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.ConfigurationPropertySource;
import org.springframework.boot.context.properties.source.ConfigurationPropertySources;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;
import org.springframework.context.ApplicationContext;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.env.MutablePropertySources;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;
import org.springframework.stereotype.Component;
import org.springframework.util.ReflectionUtils;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;

/**
 * Nacos 运行时配置热刷新：直接订阅 ConfigService，绕开 {@code spring.config.import} 的刷新盲区。
 *
 * <p>根因（2026-12-06 网关实测）：本项目用 {@code spring.config.import: optional:nacos:...}
 * 加载 Nacos 配置。该方式下 Nacos 变更会触发 listener，但 Spring Cloud 的
 * {@code Refresh keys changed: []}——Environment 里的属性源没有被替换，
 * 因此 {@code @RefreshScope} / {@code ConfigurationProperties} 都拿不到新值，
 * 白名单等配置改完必须重启才生效。data-warehouse 的 SSRF 白名单也踩过同一坑。
 *
 * <p>本组件在应用就绪后订阅 {@code spring.config.import} 中声明的 nacos dataId，
 * 变更时把最新 YAML 展平成属性源，覆盖在 Environment 之上做一次 Binder 重绑定，
 * 只重绑 {@code @ConfigurationProperties} Bean（值按前缀命中才处理），
 * 不修改 Environment 的优先级，避免 Nacos 覆盖环境变量里的密钥。
 *
 * <p>边界：{@code @Value} 注入的字段仍不随热刷新变化（需改用 {@code @ConfigurationProperties}）；
 * 构造函数绑定（无无参构造）的不可变配置类会被跳过并告警。
 */
@Slf4j
@Component
public class NacosConfigHotRefresher implements DisposableBean {

    /** 显式指定要热刷新的 dataId（YAML 列表或逗号分隔）；留空时按 import / 服务名约定推导 */
    private static final String DATA_IDS_PROPERTY = "aidemo.nacos-hot-refresh.data-ids";
    private static final String NACOS_IMPORT_PREFIX = "nacos:";
    private static final int CONFIG_TIMEOUT_MS = 5000;
    /** 运行时变更键的覆盖层：只承载 Nacos 显式改过的键，保证 Spring 后续空刷新不会回滚。 */
    private static final String OVERRIDE_SOURCE_NAME = "nacosHotRefreshOverrides";

    private final ConfigurableEnvironment environment;
    private final ApplicationContext applicationContext;
    /** dataId -> 展平后的最新配置快照，用于多 dataId 合并与变更比较 */
    private final Map<String, Map<String, Object>> snapshots = new ConcurrentHashMap<>();
    /** 变更键的权威值（展平后的 Spring 属性键），写入 Environment 最高优先级层。 */
    private final Map<String, Object> overrides = new ConcurrentHashMap<>();
    /** 订阅顺序即优先级顺序：与 Spring 一致，后声明的 dataId 覆盖先声明的 */
    private volatile List<String> subscribedDataIds = List.of();
    private volatile ConfigService configService;

    public NacosConfigHotRefresher(ConfigurableEnvironment environment, ApplicationContext applicationContext) {
        this.environment = environment;
        this.applicationContext = applicationContext;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void subscribe() {
        List<String> dataIds = resolveDataIds();
        if (dataIds.isEmpty()) {
            log.warn("[Nacos热刷新] 未解析到 nacos dataId，跳过订阅（检查 spring.config.import 或 {}）",
                    DATA_IDS_PROPERTY);
            return;
        }
        String serverAddr = environment.getProperty("spring.cloud.nacos.config.server-addr",
                environment.getProperty("spring.cloud.nacos.discovery.server-addr", ""));
        if (serverAddr == null || serverAddr.isBlank()) {
            log.warn("[Nacos热刷新] 未配置 Nacos server-addr，跳过订阅");
            return;
        }
        String group = environment.getProperty("spring.cloud.nacos.config.group", "DEFAULT_GROUP");
        setSubscriptionOrder(dataIds);
        try {
            ConfigService service = NacosFactory.createConfigService(buildProperties(serverAddr));
            for (String dataId : dataIds) {
                String content = service.getConfig(dataId, group, CONFIG_TIMEOUT_MS);
                if (content != null && !content.isBlank()) {
                    // 启动阶段 Spring 已按同一份内容完成绑定，这里只建立基线快照，不重复重绑。
                    snapshots.put(dataId, flattenYaml(content));
                }
                service.addListener(dataId, group, new Listener() {
                    @Override
                    public Executor getExecutor() {
                        return null;
                    }

                    @Override
                    public void receiveConfigInfo(String configInfo) {
                        try {
                            applyConfig(dataId, configInfo);
                        } catch (RuntimeException e) {
                            log.error("[Nacos热刷新] 应用配置失败，保留原值: dataId={}", dataId, e);
                        }
                    }
                });
            }
            this.configService = service;
            log.info("[Nacos热刷新] 已订阅 dataIds={}, group={}", dataIds, group);
        } catch (Exception e) {
            log.warn("[Nacos热刷新] 订阅 Nacos 配置失败，配置将保持启动时的值: {}", e.getMessage());
        }
    }

    /** 应用一份新配置：解析 → 记录快照 → 合并多 dataId → 重绑定 @ConfigurationProperties */
    void applyConfig(String dataId, String content) {
        Map<String, Object> latest = flattenYaml(content);
        if (latest.isEmpty()) {
            log.warn("[Nacos热刷新] 配置为空或无法解析，忽略本次变更: dataId={}", dataId);
            return;
        }
        Map<String, Object> previous = snapshots.put(dataId, latest);
        if (latest.equals(previous)) {
            log.debug("[Nacos热刷新] 内容未变化: dataId={}", dataId);
            return;
        }
        Map<String, Object> merged = mergeSnapshots();
        Set<String> changed = changedKeys(previous, latest);
        recordOverrides(latest, changed);
        publishOverrides();
        int rebound = rebind(merged);
        log.info("[Nacos热刷新] dataId={} 已生效，变更键={}，重绑定配置类={}", dataId, changed, rebound);
    }

    /**
     * 把本次变更的键写入 Environment 覆盖层。
     *
     * <p>根因（2026-12-06 复验）：Nacos 客户端自身还会触发 Spring Cloud 的 RefreshEvent，
     * 即使 {@code Refresh keys changed: []}，{@code ConfigurationPropertiesRebinder} 仍会按
     * Environment 的旧值重新绑定，把本组件刚写入的值覆盖回去。把变更键同时放进一个高优先级
     * 属性源后，后续任何重绑定读到的都是 Nacos 最新值。
     *
     * <p>只覆盖本次显式变更的键，不整体覆盖 Environment，避免 Nacos 配置意外压过环境变量里的密钥。
     */
    private void recordOverrides(Map<String, Object> latest, Set<String> changed) {
        for (String key : changed) {
            removeOverride(key);
            Object value = latest.get(key);
            if (value != null) {
                putFlattened(key, value);
            }
        }
    }

    private void removeOverride(String key) {
        overrides.keySet().removeIf(existing -> existing.equals(key)
                || existing.startsWith(key + ".")
                || existing.startsWith(key + "["));
    }

    /** List/Map 展平为 Spring 标准的 indexed / dot 键，Binder 对两种形态都能识别。 */
    private void putFlattened(String key, Object value) {
        if (value instanceof Map<?, ?> map) {
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                putFlattened(key + "." + entry.getKey(), entry.getValue());
            }
            return;
        }
        if (value instanceof List<?> list) {
            for (int i = 0; i < list.size(); i++) {
                putFlattened(key + "[" + i + "]", list.get(i));
            }
            return;
        }
        if (value != null) {
            overrides.put(key, value);
        }
    }

    private void publishOverrides() {
        MutablePropertySources sources = environment.getPropertySources();
        synchronized (sources) {
            sources.remove(OVERRIDE_SOURCE_NAME);
            if (!overrides.isEmpty()) {
                sources.addFirst(new MapPropertySource(OVERRIDE_SOURCE_NAME, new LinkedHashMap<>(overrides)));
            }
        }
    }

    /** 按订阅顺序合并：与 Spring 的 import 语义一致，后声明的 dataId 优先 */
    Map<String, Object> mergeSnapshots() {
        Map<String, Object> merged = new LinkedHashMap<>();
        List<String> order = subscribedDataIds.isEmpty()
                ? new ArrayList<>(snapshots.keySet()) : subscribedDataIds;
        for (String dataId : order) {
            Map<String, Object> value = snapshots.get(dataId);
            if (value != null) {
                merged.putAll(value);
            }
        }
        return merged;
    }

    /** 订阅顺序决定合并优先级；测试可直接注入顺序验证覆盖语义 */
    void setSubscriptionOrder(List<String> dataIds) {
        this.subscribedDataIds = List.copyOf(dataIds);
    }

    /** 用「最新 Nacos 值 + 当前 Environment」做重绑定；只在内存里覆盖，不改变属性源优先级 */
    int rebind(Map<String, Object> merged) {
        List<ConfigurationPropertySource> sources = new ArrayList<>();
        // Binder 按传入顺序取第一个命中的属性源：Nacos 最新值优先，其余回落到当前 Environment。
        sources.add(new MapConfigurationPropertySource(merged));
        ConfigurationPropertySources.get(environment).forEach(sources::add);
        Binder binder = new Binder(sources);
        int rebound = 0;
        for (Map.Entry<String, Object> entry : applicationContext
                .getBeansWithAnnotation(ConfigurationProperties.class).entrySet()) {
            Object bean = entry.getValue();
            Object target = AopProxyUtils.getSingletonTarget(bean);
            if (target == null) {
                target = bean;
            }
            ConfigurationProperties annotation = AnnotatedElementUtils.findMergedAnnotation(
                    target.getClass(), ConfigurationProperties.class);
            if (annotation == null) {
                continue;
            }
            String prefix = annotation.prefix().isBlank() ? annotation.value() : annotation.prefix();
            if (prefix.isBlank() || !touches(merged, prefix)) {
                continue;
            }
            try {
                // 先绑到探针实例：类型/格式错误在改真实 Bean 之前就抛出，避免半更新。
                Object probe = newProbe(target.getClass());
                if (probe != null) {
                    binder.bind(prefix, Bindable.ofInstance(probe));
                }
                binder.bind(prefix, Bindable.ofInstance(target));
                rebound++;
                log.info("[Nacos热刷新] 已重绑定 {} (prefix={})", entry.getKey(), prefix);
            } catch (RuntimeException e) {
                log.warn("[Nacos热刷新] 重绑定失败，保留原值: bean={}, prefix={}, err={}",
                        entry.getKey(), prefix, e.getMessage());
            }
        }
        return rebound;
    }

    private Properties buildProperties(String serverAddr) {
        Properties props = new Properties();
        props.put("serverAddr", serverAddr);
        String username = environment.getProperty("spring.cloud.nacos.config.username", "");
        String password = environment.getProperty("spring.cloud.nacos.config.password", "");
        if (username != null && !username.isBlank()) {
            props.put("username", username);
            props.put("password", password == null ? "" : password);
        }
        String namespace = environment.getProperty("spring.cloud.nacos.config.namespace", "");
        if (namespace != null && !namespace.isBlank()) {
            props.put("namespace", namespace);
        }
        return props;
    }

    /**
     * dataId 来源（按优先级）：
     * 1) {@code aidemo.nacos-hot-refresh.data-ids} 显式配置；
     * 2) {@code spring.config.import} 里的 {@code nacos:} 条目；
     * 3) {@code spring.cloud.nacos.config.name}；
     * 4) 约定 {@code ${spring.application.name}.yaml}（Nacos 标准命名，不是业务写死）。
     */
    List<String> resolveDataIds() {
        Binder environmentBinder = Binder.get(environment);
        List<String> configured = environmentBinder
                .bind(DATA_IDS_PROPERTY, Bindable.listOf(String.class)).orElse(List.of());
        Set<String> dataIds = new LinkedHashSet<>();
        for (String value : configured) {
            addDataId(dataIds, value);
        }
        if (dataIds.isEmpty()) {
            List<String> imports = environmentBinder
                    .bind("spring.config.import", Bindable.listOf(String.class)).orElse(List.of());
            for (String entry : imports) {
                int index = entry.indexOf(NACOS_IMPORT_PREFIX);
                if (index >= 0) {
                    addDataId(dataIds, entry.substring(index + NACOS_IMPORT_PREFIX.length()));
                }
            }
        }
        if (dataIds.isEmpty()) {
            for (String name : environment.getProperty("spring.cloud.nacos.config.name", "").split(",")) {
                addDataId(dataIds, name);
            }
        }
        if (dataIds.isEmpty()) {
            String appName = environment.getProperty("spring.application.name", "");
            if (!appName.isBlank()) {
                addDataId(dataIds, appName + ".yaml");
            }
        }
        return new ArrayList<>(dataIds);
    }

    private static void addDataId(Set<String> dataIds, String raw) {
        if (raw == null || raw.isBlank()) {
            return;
        }
        String value = raw.trim();
        int query = value.indexOf('?');
        if (query >= 0) {
            value = value.substring(0, query);
        }
        if (!value.isBlank()) {
            dataIds.add(value);
        }
    }

    private static boolean touches(Map<String, Object> merged, String prefix) {
        return merged.keySet().stream()
                .anyMatch(key -> key.equals(prefix) || key.startsWith(prefix + "."));
    }

    private static Object newProbe(Class<?> type) {
        try {
            return ReflectionUtils.accessibleConstructor(type).newInstance();
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }

    private static Set<String> changedKeys(Map<String, Object> previous, Map<String, Object> latest) {
        Set<String> changed = new LinkedHashSet<>();
        Map<String, Object> before = previous == null ? Map.of() : previous;
        for (Map.Entry<String, Object> entry : latest.entrySet()) {
            if (!before.containsKey(entry.getKey())
                    || !Objects.equals(before.get(entry.getKey()), entry.getValue())) {
                changed.add(entry.getKey());
            }
        }
        for (String key : before.keySet()) {
            if (!latest.containsKey(key)) {
                changed.add(key);
            }
        }
        return changed;
    }

    /** YAML → 展平的 Spring 属性键（列表保留为 List，交给 Binder 处理） */
    static Map<String, Object> flattenYaml(String yamlContent) {
        Map<String, Object> result = new LinkedHashMap<>();
        if (yamlContent == null || yamlContent.isBlank()) {
            return result;
        }
        LoaderOptions options = new LoaderOptions();
        options.setAllowDuplicateKeys(false);
        Yaml yaml = new Yaml(new SafeConstructor(options));
        for (Object document : yaml.loadAll(yamlContent)) {
            if (document instanceof Map<?, ?> map) {
                flattenInto("", map, result);
            }
        }
        return result;
    }

    private static void flattenInto(String prefix, Map<?, ?> source, Map<String, Object> target) {
        for (Map.Entry<?, ?> entry : source.entrySet()) {
            String key = prefix.isEmpty() ? String.valueOf(entry.getKey()) : prefix + "." + entry.getKey();
            Object value = entry.getValue();
            if (value instanceof Map<?, ?> nested) {
                flattenInto(key, nested, target);
            } else {
                target.put(key, value);
            }
        }
    }

    @Override
    public void destroy() {
        ConfigService service = this.configService;
        if (service != null) {
            try {
                service.shutDown();
            } catch (Exception e) {
                log.debug("[Nacos热刷新] 关闭 ConfigService 失败: {}", e.getMessage());
            }
        }
    }
}
