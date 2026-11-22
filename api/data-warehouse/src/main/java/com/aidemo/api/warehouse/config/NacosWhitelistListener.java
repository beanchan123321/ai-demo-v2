//@AI-GEN:2026-10-28 [NEW] by [GLM] ZR SSRF 白名单 Nacos 直接订阅（保证热更新）
package com.aidemo.api.warehouse.config;

import com.aidemo.api.warehouse.provider.JdbcUrlSanitizer;
import com.alibaba.nacos.api.NacosFactory;
import com.alibaba.nacos.api.config.ConfigService;
import com.alibaba.nacos.api.config.listener.Listener;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.SafeConstructor;

import java.util.Map;
import java.util.Properties;
import java.util.concurrent.Executor;

/**
 * 直接订阅 Nacos 的 data-warehouse.yaml，把 {@code warehouse.datasource.internal-whitelist}
 * 推入 {@link JdbcUrlSanitizer}。
 *
 * <p>为什么不依赖 Spring 的配置刷新：本项目使用 {@code spring.config.import: optional:nacos:...}，
 * 该方式下 Nacos 变更只会触发 listener，但 {@code Refresh keys changed: []}——属性不会被重新绑定，
 * 因此 {@code @RefreshScope}/{@code Environment} 都读不到新值（已实测）。
 * 直接订阅 ConfigService 可绕开该限制，变更即时生效。
 */
@Slf4j
@Configuration
public class NacosWhitelistListener {

    private static final String DATA_ID = "data-warehouse.yaml";

    private final Environment environment;
    private final String group;

    public NacosWhitelistListener(Environment environment,
                                  @Value("${spring.cloud.nacos.config.group:DEFAULT_GROUP}") String group) {
        this.environment = environment;
        this.group = group;
    }

    @jakarta.annotation.PostConstruct
    public void subscribe() {
        String serverAddr = environment.getProperty("spring.cloud.nacos.config.server-addr",
                environment.getProperty("spring.cloud.nacos.discovery.server-addr", ""));
        String username = environment.getProperty("spring.cloud.nacos.config.username", "");
        String password = environment.getProperty("spring.cloud.nacos.config.password", "");
        if (serverAddr == null || serverAddr.isBlank()) {
            log.warn("[SSRF白名单] 未配置 Nacos server-addr，跳过远程配置订阅");
            return;
        }
        try {
            Properties props = new Properties();
            props.put("serverAddr", serverAddr);
            if (username != null && !username.isBlank()) {
                props.put("username", username);
                props.put("password", password);
            }
            ConfigService service = NacosFactory.createConfigService(props);
            String content = service.getConfig(DATA_ID, group, 5000);
            apply(content, "启动拉取");
            service.addListener(DATA_ID, group, new Listener() {
                @Override
                public Executor getExecutor() {
                    return null;
                }

                @Override
                public void receiveConfigInfo(String configInfo) {
                    apply(configInfo, "Nacos 变更");
                }
            });
            log.info("[SSRF白名单] 已订阅 Nacos 配置: dataId={}, group={}", DATA_ID, group);
        } catch (Exception e) {
            log.warn("[SSRF白名单] 订阅 Nacos 配置失败，将使用环境变量兜底: {}", e.getMessage());
        }
    }

    /** 解析 YAML 并推送白名单值；解析失败保留原值 */
    @SuppressWarnings("unchecked")
    private void apply(String yamlContent, String reason) {
        if (yamlContent == null || yamlContent.isBlank()) {
            return;
        }
        try {
            LoaderOptions options = new LoaderOptions();
            options.setAllowDuplicateKeys(false);
            Map<String, Object> root = new Yaml(new SafeConstructor(options)).load(yamlContent);
            Object warehouse = root == null ? null : root.get("warehouse");
            Object datasource = warehouse instanceof Map ? ((Map<String, Object>) warehouse).get("datasource") : null;
            Object value = datasource instanceof Map ? ((Map<String, Object>) datasource).get("internal-whitelist") : null;
            if (value == null) {
                return;
            }
            JdbcUrlSanitizer.setWhitelist(String.valueOf(value));
            log.info("[SSRF白名单]{}：{}（来源 Nacos）", reason, value);
        } catch (Exception e) {
            log.warn("[SSRF白名单] 解析 Nacos 配置失败，保留当前值: {}", e.getMessage());
        }
    }
}
