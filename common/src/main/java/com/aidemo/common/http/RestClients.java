//@AI-GEN:2026-11-13 [NEW] by [GLM] CHB - A6 技术债清零：出站 RestClient 统一构造入口，强制显式连接/读超时（0/负数/空直接拒绝，防 JDK "0=永不超时" 语义回归）
package com.aidemo.common.http;

import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.time.Duration;

/**
 * 出站 {@link RestClient} 统一构造入口（技术债 A6）。
 *
 * <p>背景：{@code SimpleClientHttpRequestFactory} 的 connect/read 超时默认继承 JDK
 * {@code URLConnection} 的系统默认值，且 {@code 0} 表示<b>永不超时</b>；历史上多处
 * 直接 {@code RestClient.builder()} / {@code RestClient.create()} 创建客户端，下游假死时
 * 调用方线程被无限挂起并逐级传导（压测 P0）。本类把所有出站客户端的超时收敛到唯一入口，
 * 参数非法时 fail-fast，避免"少写一行 setReadTimeout"再次演化为线上事故。</p>
 *
 * <p>约定：</p>
 * <ul>
 *   <li>新建业务 RestClient 一律走 {@link #builder(Duration, Duration)}；</li>
 *   <li>需要自定义引擎/SSL/连接池时，用 {@link #simpleRequestFactory(Duration, Duration)}
 *       或自建工厂，但超时必须显式且为正数；</li>
 *   <li>超时值不要写死在调用点，从配置注入并给出安全默认值。</li>
 * </ul>
 */
public final class RestClients {

    private RestClients() {
    }

    /**
     * 创建带显式连接/读超时的 RestClient.Builder。
     *
     * @param connectTimeout 连接超时，必须为正数
     * @param readTimeout    读超时，必须为正数
     * @return 已装配超时工厂的 Builder（baseUrl/interceptor/header 由调用方继续追加）
     */
    public static RestClient.Builder builder(Duration connectTimeout, Duration readTimeout) {
        return RestClient.builder().requestFactory(simpleRequestFactory(connectTimeout, readTimeout));
    }

    /**
     * 创建带显式连接/读超时的 JDK HttpURLConnection 工厂。
     *
     * @param connectTimeout 连接超时，必须为正数
     * @param readTimeout    读超时，必须为正数
     * @return 已设置超时的工厂（可作为既有 Builder 的 requestFactory 替换）
     */
    public static SimpleClientHttpRequestFactory simpleRequestFactory(Duration connectTimeout, Duration readTimeout) {
        requirePositive(connectTimeout, "connectTimeout");
        requirePositive(readTimeout, "readTimeout");
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(connectTimeout);
        factory.setReadTimeout(readTimeout);
        return factory;
    }

    private static void requirePositive(Duration timeout, String name) {
        if (timeout == null || timeout.isZero() || timeout.isNegative()) {
            throw new IllegalArgumentException(name + " 必须为正数（0 表示永不超时，违反技术债 A6 约定）");
        }
    }
}
