//@AI-GEN:2026-11-19 [MOD] by [GLM] CHB 架构债 A7：手工 JSON mapper 收敛到 common JsonMapperFactory（统一 JavaTime/未知字段基线）
//@AI-GEN:2026-10-16 [NEW] by [GLM] ZR
package com.aidemo.api.warehouse.provider;

import com.aidemo.common.exception.BusinessException;
import com.fasterxml.jackson.databind.JsonNode;
import com.aidemo.common.util.JsonMapperFactory;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jcraft.jsch.JSch;
import com.jcraft.jsch.Session;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 数据源 SSH 隧道管理器（飞书 5.3：SSH 主机/端口/账户，密码或 SSH Key 认证）。
 *
 * <p>数据源 configuration 含 ssh 节点且 enable=true 时，通过跳板机建立本地端口转发：
 * 应用连接 127.0.0.1:{随机本地端口}，流量经 SSH 加密转发到目标数据库 host:port。
 *
 * <p>隧道按「SSH 账户 + 目标地址」为键缓存复用（多个数据源可共享同一跳板机）；
 * 使用前校验会话存活，断开自动重建；数据源删除/连接配置变更时调用 {@link #closeByKey} 回收。
 */
@Slf4j
@Component
public class SshTunnelManager {

    private static final ObjectMapper MAPPER = JsonMapperFactory.create();
    private static final int SSH_CONNECT_TIMEOUT_MS = 10_000;

    /** 隧道缓存：key = tunnelKey(config, defaultPort)，多条数据源可共享 */
    private final Map<String, Tunnel> tunnels = new ConcurrentHashMap<>();

    /** 解析后的有效连接目标 */
    public record Target(String host, int port) {}

    private static class Tunnel {
        Session session;
        int localPort;
    }

    /**
     * 解析数据源的有效连接目标：未启用 SSH 时原样返回 host/port；
     * 启用时建立（或复用）隧道，返回 127.0.0.1:{本地转发端口}。
     *
     * @param configuration  数据源 configuration JSON
     * @param defaultPort    目标数据库默认端口（mysql=3306 / postgresql=5432）
     */
    public Target resolve(JsonNode config, int defaultPort) {
        JsonNode ssh = config.get("ssh");
        if (ssh == null || !ssh.path("enable").asBoolean(false)) {
            return new Target(config.get("host").asText(), config.path("port").asInt(defaultPort));
        }
        String targetHost = config.get("host").asText();
        int targetPort = config.path("port").asInt(defaultPort);
        String key = tunnelKey(ssh, targetHost, targetPort);

        Tunnel tunnel = tunnels.compute(key, (k, existing) -> {
            if (existing != null && existing.session != null && existing.session.isConnected()) {
                return existing;
            }
            closeQuietly(existing);
            try {
                return openTunnel(ssh, targetHost, targetPort);
            } catch (Exception e) {
                throw new BusinessException("SSH 隧道建立失败: " + e.getMessage(), e);
            }
        });
        log.debug("[SshTunnelManager] 使用隧道 {} -> 127.0.0.1:{}", key, tunnel.localPort);
        return new Target("127.0.0.1", tunnel.localPort);
    }

    /** 按数据源配置回收隧道（删除/连接配置变更时调用；无 SSH 节点则无操作） */
    public void closeByKey(String configuration, int defaultPort) {
        try {
            JsonNode config = MAPPER.readTree(configuration);
            JsonNode ssh = config.get("ssh");
            if (ssh == null || !ssh.path("enable").asBoolean(false)) {
                return;
            }
            String key = tunnelKey(ssh, config.get("host").asText(), config.path("port").asInt(defaultPort));
            Tunnel t = tunnels.remove(key);
            closeQuietly(t);
            log.info("[SshTunnelManager] 隧道已回收: {}", key);
        } catch (Exception e) {
            log.warn("[SshTunnelManager] 回收隧道失败: {}", e.getMessage());
        }
    }

    private String tunnelKey(JsonNode ssh, String targetHost, int targetPort) {
        return ssh.path("host").asText() + ":" + ssh.path("port").asInt(22) + ":" + ssh.path("username").asText()
                + "->" + targetHost + ":" + targetPort;
    }

    private Tunnel openTunnel(JsonNode ssh, String targetHost, int targetPort) throws Exception {
        String sshHost = ssh.get("host").asText();
        int sshPort = ssh.path("port").asInt(22);
        String sshUser = ssh.get("username").asText();
        String authType = ssh.path("authType").asText("password");

        JSch jsch = new JSch();
        Session session;
        if ("key".equals(authType)) {
            String privateKey = ssh.path("privateKey").asText(null);
            if (privateKey == null || privateKey.isBlank()) {
                throw new BusinessException("SSH Key 认证未配置私钥");
            }
            String passphrase = ssh.path("passphrase").asText("");
            jsch.addIdentity("bi-ds-key", privateKey.getBytes(), null, passphrase.getBytes());
            session = jsch.getSession(sshUser, sshHost, sshPort);
        } else {
            session = jsch.getSession(sshUser, sshHost, sshPort);
            session.setPassword(ssh.path("password").asText(""));
        }
        session.setConfig("StrictHostKeyChecking", "no");
        session.setTimeout(0);
        session.connect(SSH_CONNECT_TIMEOUT_MS);
        int localPort = session.setPortForwardingL(0, targetHost, targetPort);
        log.info("[SshTunnelManager] SSH 隧道已建立: {}@{}:{} -> 127.0.0.1:{} (目标 {}:{})",
                sshUser, sshHost, sshPort, localPort, targetHost, targetPort);
        Tunnel t = new Tunnel();
        t.session = session;
        t.localPort = localPort;
        return t;
    }

    private void closeQuietly(Tunnel t) {
        if (t == null) return;
        try {
            if (t.session != null && t.session.isConnected()) {
                t.session.disconnect();
            }
        } catch (Exception e) {
            log.debug("[SshTunnelManager] 关闭会话异常: {}", e.getMessage());
        }
    }
}
