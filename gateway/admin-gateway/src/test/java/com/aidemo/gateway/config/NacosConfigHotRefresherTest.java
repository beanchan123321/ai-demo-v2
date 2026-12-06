package com.aidemo.gateway.config;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.mock.env.MockEnvironment;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 验证「Nacos 配置变更 → @ConfigurationProperties 重绑定」这条链路本身，
 * 不依赖真实 Nacos：直接喂 YAML 文本，断言 Bean 值变化。
 */
class NacosConfigHotRefresherTest {

    private AnnotationConfigApplicationContext context;

    @AfterEach
    void tearDown() {
        if (context != null) {
            context.close();
        }
    }

    @Test
    void flattenYamlProducesSpringPropertyKeys() {
        Map<String, Object> flat = NacosConfigHotRefresher.flattenYaml("""
                gateway:
                  auth:
                    whitelist-paths:
                      - /api/a
                      - /api/b
                """);

        assertThat(flat).containsEntry("gateway.auth.whitelist-paths", List.of("/api/a", "/api/b"));
    }

    @Test
    void flattenYamlKeepsListsAndMergesDocuments() {
        Map<String, Object> flat = NacosConfigHotRefresher.flattenYaml("""
                demo:
                  names: [a, b]
                ---
                other:
                  enabled: true
                """);

        assertThat(flat).containsEntry("demo.names", List.of("a", "b"));
        assertThat(flat).containsEntry("other.enabled", true);
    }

    @Test
    void applyConfigRebindsMatchingConfigurationProperties() {
        DemoProperties props = new DemoProperties();
        context = new AnnotationConfigApplicationContext();
        context.registerBean("demoProperties", DemoProperties.class, () -> props);
        context.refresh();
        NacosConfigHotRefresher refresher =
                new NacosConfigHotRefresher(context.getEnvironment(), context);

        refresher.applyConfig("demo.yaml", """
                demo:
                  names:
                    - first
                    - second
                """);

        assertThat(props.getNames()).containsExactly("first", "second");
    }

    @Test
    void applyConfigReplacesListInsteadOfAppending() {
        DemoProperties props = new DemoProperties();
        props.setNames(List.of("old"));
        context = new AnnotationConfigApplicationContext();
        context.registerBean("demoProperties", DemoProperties.class, () -> props);
        context.refresh();
        NacosConfigHotRefresher refresher =
                new NacosConfigHotRefresher(context.getEnvironment(), context);

        refresher.applyConfig("demo.yaml", """
                demo:
                  names:
                    - new
                """);

        assertThat(props.getNames()).containsExactly("new");
    }

    @Test
    void applyConfigIgnoresUnrelatedPrefixes() {
        DemoProperties props = new DemoProperties();
        props.setNames(List.of("keep"));
        context = new AnnotationConfigApplicationContext();
        context.registerBean("demoProperties", DemoProperties.class, () -> props);
        context.refresh();
        NacosConfigHotRefresher refresher =
                new NacosConfigHotRefresher(context.getEnvironment(), context);

        refresher.applyConfig("other.yaml", """
                unrelated:
                  names:
                    - changed
                """);

        assertThat(props.getNames()).containsExactly("keep");
    }

    @Test
    void applyConfigIgnoresBlankContent() {
        DemoProperties props = new DemoProperties();
        props.setNames(List.of("keep"));
        context = new AnnotationConfigApplicationContext();
        context.registerBean("demoProperties", DemoProperties.class, () -> props);
        context.refresh();
        NacosConfigHotRefresher refresher =
                new NacosConfigHotRefresher(context.getEnvironment(), context);

        refresher.applyConfig("demo.yaml", "   ");

        assertThat(props.getNames()).containsExactly("keep");
    }

    /**
     * 回归：Nacos 变更后 Spring Cloud 仍会发一次空 RefreshEvent，
     * ConfigurationPropertiesRebinder 按 Environment 旧值重绑会把新值冲掉。
     * 变更键写入覆盖层后，后续重绑定必须仍读到 Nacos 最新值。
     */
    @Test
    void overridesSurviveSpringEmptyRefresh() {
        DemoProperties props = new DemoProperties();
        props.setNames(List.of("old"));
        context = new AnnotationConfigApplicationContext();
        context.registerBean("demoProperties", DemoProperties.class, () -> props);
        context.refresh();
        NacosConfigHotRefresher refresher =
                new NacosConfigHotRefresher(context.getEnvironment(), context);

        refresher.applyConfig("demo.yaml", "demo:\n  names: [new]\n");
        assertThat(props.getNames()).containsExactly("new");
        assertThat(context.getEnvironment().getPropertySources()
                .contains("nacosHotRefreshOverrides")).isTrue();

        // 模拟 Spring Cloud 空刷新：先被旧值覆盖，再按 Environment 重新绑定
        props.setNames(List.of("old"));
        Binder.get(context.getEnvironment()).bind("demo", Bindable.ofInstance(props));

        assertThat(props.getNames()).containsExactly("new");
    }

    @Test
    void laterDataIdOverridesEarlierOne() {
        DemoProperties props = new DemoProperties();
        context = new AnnotationConfigApplicationContext();
        context.registerBean("demoProperties", DemoProperties.class, () -> props);
        context.refresh();
        NacosConfigHotRefresher refresher =
                new NacosConfigHotRefresher(context.getEnvironment(), context);
        refresher.setSubscriptionOrder(List.of("service.yaml", "common.yaml"));

        refresher.applyConfig("service.yaml", "demo:\n  names: [service]\n");
        assertThat(props.getNames()).containsExactly("service");

        refresher.applyConfig("common.yaml", "demo:\n  names: [common]\n");
        assertThat(props.getNames()).containsExactly("common");
    }

    @Test
    void resolveDataIdsPrefersExplicitConfig() {
        MockEnvironment environment = new MockEnvironment();
        environment.setProperty("spring.application.name", "admin-gateway");
        environment.setProperty("aidemo.nacos-hot-refresh.data-ids[0]", "service.yaml");
        environment.setProperty("aidemo.nacos-hot-refresh.data-ids[1]", "shared.yaml");
        context = new AnnotationConfigApplicationContext();
        context.refresh();
        NacosConfigHotRefresher refresher = new NacosConfigHotRefresher(environment, context);

        assertThat(refresher.resolveDataIds()).containsExactly("service.yaml", "shared.yaml");
    }

    @Test
    void resolveDataIdsFallsBackToApplicationNameConvention() {
        MockEnvironment environment = new MockEnvironment();
        environment.setProperty("spring.application.name", "admin-gateway");
        context = new AnnotationConfigApplicationContext();
        context.refresh();
        NacosConfigHotRefresher refresher = new NacosConfigHotRefresher(environment, context);

        assertThat(refresher.resolveDataIds()).containsExactly("admin-gateway.yaml");
    }

    @Test
    void resolveDataIdsStripsImportOptions() {
        MockEnvironment environment = new MockEnvironment();
        environment.setProperty("spring.config.import[0]", "optional:nacos:admin-gateway.yaml?refreshEnabled=true");
        environment.setProperty("spring.config.import[1]", "optional:nacos:nacos-common.yaml");
        context = new AnnotationConfigApplicationContext();
        context.refresh();
        NacosConfigHotRefresher refresher = new NacosConfigHotRefresher(environment, context);

        assertThat(refresher.resolveDataIds())
                .containsExactly("admin-gateway.yaml", "nacos-common.yaml");
    }

    @Test
    void rebindingAuthPropertiesAppliesWhitelistChange() {
        AuthProperties props = new AuthProperties();
        context = new AnnotationConfigApplicationContext();
        context.registerBean("authProperties", AuthProperties.class, () -> props);
        context.refresh();
        NacosConfigHotRefresher refresher =
                new NacosConfigHotRefresher(context.getEnvironment(), context);

        refresher.applyConfig("admin-gateway.yaml", """
                gateway:
                  auth:
                    whitelist-paths:
                      - /api/admin/user/login
                      - /api/auth/health
                """);

        assertThat(props.getWhitelistPaths())
                .containsExactly("/api/admin/user/login", "/api/auth/health");
    }

    @ConfigurationProperties(prefix = "demo")
    public static class DemoProperties {

        private List<String> names = List.of();

        public List<String> getNames() {
            return names;
        }

        public void setNames(List<String> names) {
            this.names = names;
        }
    }
}
