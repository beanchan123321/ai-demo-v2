package com.aidemo.common.auth;

import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.context.annotation.Configuration;

/**
 * 把 {@code aidemo.internal-token} 收敛到 {@link InternalAuthToken} 单一来源。
 *
 * <p>本类<b>始终生效</b>（不受 {@code aidemo.internal-auth.enabled} 条件约束），
 * 因为身份签名校验（{@code ServletRequestUtil}）与内部鉴权过滤器必须读同一个值；
 * 若把初始化挂在过滤器条件上，关闭过滤器时令牌持有器为空，签名校验会静默失守。
 *
 * <p>WebFlux 网关不加载本类（{@code @ConditionalOnClass} Servlet 守卫）。
 */
@Slf4j
@Configuration
@ConditionalOnClass(name = "jakarta.servlet.http.HttpServletRequest")
public class InternalAuthTokenConfig {

    private final String token;
    private final boolean explicitlyDisabled;

    public InternalAuthTokenConfig(
            @Value("${aidemo.internal-token:}") String token,
            @Value("${aidemo.internal-auth.enabled:true}") boolean enabled) {
        this.token = token;
        this.explicitlyDisabled = !enabled;
    }

    @PostConstruct
    public void init() {
        // Sonar S2259：token 允许为空串/未配置（fail-closed 兜底走 InternalAuthToken），日志先判空防 NPE
        String trimmedToken = token;
        int tokenLength = 0;
        if (trimmedToken != null) {
            trimmedToken = trimmedToken.trim();
            tokenLength = trimmedToken.length();
        }
        InternalAuthToken.configure(token, explicitlyDisabled);
        if (explicitlyDisabled) {
            log.warn("[InternalAuth] aidemo.internal-auth.enabled=false：服务间鉴权与身份头签名校验已关闭，"
                    + "仅允许用于本地单服务调试，禁止在生产/测试环境使用");
        } else if (!InternalAuthToken.isConfigured()) {
            log.error("[InternalAuth] 未配置 aidemo.internal-token：服务间请求与身份头将全部按不可信处理（fail-closed）。"
                    + "请通过 AIDEMO_INTERNAL_TOKEN 注入，或显式设置 aidemo.internal-auth.enabled=false 仅用于本地调试");
        } else {
            log.info("[InternalAuth] 内部令牌已就绪（长度 {}）", tokenLength);
        }
    }
}
