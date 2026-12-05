package com.aidemo.api.agent.config;

import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.env.PropertySource;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.io.ClassPathResource;

import java.io.IOException;
import java.util.List;

/**
 * 单测用的 {@link AiAgentProperties} 装配器。
 *
 * <p>B7-2 之后 Java 侧不再保留文案/编码默认值，唯一事实源是
 * {@code src/main/resources/application.yaml}。单测如果继续 {@code new AiAgentProperties()}，
 * 拿到的会是空对象，测的就不再是线上真实行为。
 *
 * <p>因此这里走一遍和启动时相同的 Spring Binder（含 {@code ${VAR:default}} 占位符解析），
 * 让单测直接用打包进产物的那份配置。需要「空配置」语义的用例仍可用
 * {@code new AiAgentProperties()}，但那只应用于验证降级/校验分支。
 */
public final class AgentPropertiesFixture {

    private AgentPropertiesFixture() {
    }

    /** 从真实 application.yaml 绑定一份全新的属性对象，调用方可自由改写。 */
    public static AiAgentProperties fromApplicationYaml() {
        StandardEnvironment environment = new StandardEnvironment();
        try {
            List<PropertySource<?>> sources =
                    new YamlPropertySourceLoader().load("application", new ClassPathResource("application.yaml"));
            sources.forEach(source -> environment.getPropertySources().addLast(source));
        } catch (IOException e) {
            throw new IllegalStateException("加载 application.yaml 失败", e);
        }
        return Binder.get(environment)
                .bind("ai-agent", Bindable.of(AiAgentProperties.class))
                .orElseThrow(() -> new IllegalStateException("ai-agent 配置绑定失败"));
    }
}
