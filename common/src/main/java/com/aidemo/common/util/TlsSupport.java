//@AI-GEN:2026-10-28 [NEW] by [GLM] ZR 等保整改：取消无条件信任所有证书
package com.aidemo.common.util;

import javax.net.ssl.HostnameVerifier;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManager;
import javax.net.ssl.TrustManagerFactory;
import javax.net.ssl.X509TrustManager;
import java.security.KeyStore;
import java.security.cert.X509Certificate;
import java.util.logging.Logger;

/**
 * 终端设备链路 TLS 支持。
 *
 * <p><b>背景</b>：MCU / 交换机 / 摄像头等设备常使用自签名证书，历史上各模块直接写了
 * 「信任所有证书 + 关闭主机名校验」，等于放弃对中间人的防护——内网任意主机都能冒充设备，
 * 进而套取设备凭据。对应规范：电科院「不安全的传输」「不安全的SSL」，OWASP A07。
 *
 * <p><b>策略</b>：
 * <ol>
 *   <li>默认使用 JVM 系统信任库（严格校验），行为与标准 HTTPS 客户端一致；</li>
 *   <li>自签设备通过 {@code -Djavax.net.ssl.trustStore=/path/device-truststore.jks} 注入信任库，
 *       无需改代码即可完成对接；</li>
 *   <li>仅在显式设置环境变量 {@code TERMINAL_TLS_INSECURE=true} 时才回退到「信任所有」，
 *       且每次构建客户端都会打印告警，便于审计发现。</li>
 * </ol>
 */
public final class TlsSupport {

    private static final Logger LOG = Logger.getLogger(TlsSupport.class.getName());

    /** 逃生开关：仅在无法为设备导入证书时临时使用 */
    private static final boolean INSECURE =
            Boolean.parseBoolean(System.getenv().getOrDefault("TERMINAL_TLS_INSECURE", "false"));

    private TlsSupport() {
    }

    public static boolean insecureAllowed() {
        return INSECURE;
    }

    /**
     * 构建 TrustManager 数组：默认取系统信任库；开启逃生开关时为「信任所有」。
     */
    public static TrustManager[] trustManagers() {
        if (INSECURE) {
            LOG.warning("[TlsSupport] TERMINAL_TLS_INSECURE=true：本次跳过服务端证书校验，"
                    + "存在中间人风险，仅限设备自签证书无法导入时临时使用");
            return new TrustManager[]{new TrustAllManager()};
        }
        try {
            TrustManagerFactory tmf = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm());
            // 传 null 表示使用 JVM 默认信任库（含 -Djavax.net.ssl.trustStore 指定的库）
            tmf.init((KeyStore) null);
            TrustManager[] managers = tmf.getTrustManagers();
            if (managers.length == 0) {
                throw new IllegalStateException("系统信任库为空，无法建立 TLS 校验");
            }
            return managers;
        } catch (Exception e) {
            throw new IllegalStateException("初始化 TLS 信任库失败：" + e.getMessage(), e);
        }
    }

    /** 取第一个 X509TrustManager，供 OkHttp 等需要显式传入的客户端使用 */
    public static X509TrustManager x509TrustManager() {
        if (INSECURE) {
            return new TrustAllManager();
        }
        for (TrustManager tm : trustManagers()) {
            if (tm instanceof X509TrustManager x509) {
                return x509;
            }
        }
        throw new IllegalStateException("未找到 X509TrustManager");
    }

    /** 主机名校验：默认走标准实现；仅逃生开关打开时放行 */
    public static HostnameVerifier hostnameVerifier() {
        if (INSECURE) {
            return (hostname, session) -> true;
        }
        return HttpsURLConnection.getDefaultHostnameVerifier();
    }

    /** 构建严格模式下的 SSLContext（信任库取自系统属性） */
    public static SSLContext sslContext() {
        try {
            SSLContext ctx = SSLContext.getInstance("TLS");
            ctx.init(null, trustManagers(), new java.security.SecureRandom());
            return ctx;
        } catch (Exception e) {
            throw new IllegalStateException("初始化 TLS 上下文失败：" + e.getMessage(), e);
        }
    }

    /** 已废弃的「信任所有」实现，仅供逃生开关内部使用 */
    private static final class TrustAllManager implements X509TrustManager {
        @Override
        public void checkClientTrusted(X509Certificate[] chain, String authType) {
            // 逃生模式下不做校验
        }

        @Override
        public void checkServerTrusted(X509Certificate[] chain, String authType) {
            // 逃生模式下不做校验
        }

        @Override
        public X509Certificate[] getAcceptedIssuers() {
            return new X509Certificate[0];
        }
    }
}
