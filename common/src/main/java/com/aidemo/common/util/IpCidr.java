package com.aidemo.common.util;

import java.util.List;

/**
 * IP / CIDR 匹配小工具（SEC-018/N5：ServletRequestUtil.resolveClientIp 可信代理遍历共用）。
 *
 * <p>支持条目格式：
 * <ul>
 *   <li>{@code a.b.c.d} —— IPv4 精确匹配（等价 /32）；</li>
 *   <li>{@code a.b.c.d/plen} —— IPv4 CIDR 前缀匹配（plen ∈ [0,32]）；</li>
 *   <li>IPv6 地址或 {@code IPv6/plen} —— <b>不做前缀运算</b>，仅取 '/' 前的地址部分与
 *       目标 IP 字面比较（即 IPv6 网段条目退化为该网络地址本身的主机匹配）。
 *       当前部署内可信代理均为 IPv4（docker/K8s 网段），IPv6 语义保守即可。</li>
 * </ul>
 *
 * <p>格式非法的条目（如空段、越界 octet、非数字前缀）一律视为<b>不匹配</b>，不抛异常——
 * 配置错误不得让审计 IP 解析失效或抛错阻断请求。
 */
public final class IpCidr {

    /** IPv4 地址总位数 */
    private static final int IPV4_BITS = 32;
    /** 点分十进制地址段数 */
    private static final int IPV4_OCTET_COUNT = 4;
    /** 单个 octet 的最大值 */
    private static final int IPV4_MAX_OCTET = 255;
    /** 单个 octet 的位数 */
    private static final int IPV4_BITS_PER_OCTET = 8;

    private IpCidr() {
    }

    /**
     * ip 是否命中 cidrEntries 中任一条目
     */
    public static boolean matches(List<String> cidrEntries, String ip) {
        if (cidrEntries == null || cidrEntries.isEmpty() || ip == null || ip.isBlank()) {
            return false;
        }
        String target = ip.trim();
        for (String entry : cidrEntries) {
            if (entry == null || entry.isBlank()) {
                // 空条目直接跳过（配置允许留空），不参与匹配
                continue;
            }
            if (entryMatches(entry.trim(), target)) {
                return true;
            }
        }
        return false;
    }

    private static boolean entryMatches(String entry, String ip) {
        int slash = entry.indexOf('/');
        String network;
        String prefix;
        if (slash >= 0) {
            network = entry.substring(0, slash).trim();
            prefix = entry.substring(slash + 1).trim();
        } else {
            network = entry;
            prefix = null;
        }

        if (isDottedNumeric(network) || isDottedNumeric(ip)) {
            return ipv4EntryMatches(network, ip, prefix);
        }
        // IPv6 或格式不识别：按字面比较（IPv6 前缀不做展开运算）
        return network.equals(ip);
    }

    /**
     * IPv4 路径匹配：任一侧形似点分十进制但非法（越界 octet 等）一律不匹配，
     * 不得落回字面比较让畸形条目/畸形 IP 互相命中。
     */
    private static boolean ipv4EntryMatches(String network, String ip, String prefix) {
        if (!isIpv4(network) || !isIpv4(ip)) {
            return false;
        }
        if (prefix == null) {
            return ipv4ToLong(network) == ipv4ToLong(ip);
        }
        Integer plen = parsePrefixLength(prefix);
        if (plen == null) {
            return false;
        }
        long mask = 0L;
        if (plen > 0) {
            mask = (0xFFFFFFFFL << (IPV4_BITS - plen)) & 0xFFFFFFFFL;
        }
        return (ipv4ToLong(ip) & mask) == (ipv4ToLong(network) & mask);
    }

    /** 解析 IPv4 前缀长度；非数字或越界 [0,32] 返回 null（视为不匹配） */
    private static Integer parsePrefixLength(String prefix) {
        try {
            int plen = Integer.parseInt(prefix);
            if (plen >= 0 && plen <= IPV4_BITS) {
                return plen;
            }
            return null;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** 是否形如点分十进制（4 段纯数字），用于区分「非法 IPv4」与 IPv6/任意字面串 */
    private static boolean isDottedNumeric(String s) {
        if (s == null || s.isEmpty()) {
            return false;
        }
        String[] parts = s.split("\\.", -1);
        if (parts.length != IPV4_OCTET_COUNT) {
            return false;
        }
        for (String p : parts) {
            if (p.isEmpty()) {
                return false;
            }
            for (int i = 0; i < p.length(); i++) {
                if (!Character.isDigit(p.charAt(i))) {
                    return false;
                }
            }
        }
        return true;
    }

    private static boolean isIpv4(String ip) {
        if (ip == null || ip.isEmpty()) {
            return false;
        }
        String[] parts = ip.split("\\.", -1);
        if (parts.length != IPV4_OCTET_COUNT) {
            return false;
        }
        try {
            for (String p : parts) {
                int octet = Integer.parseInt(p);
                if (octet < 0 || octet > IPV4_MAX_OCTET) {
                    return false;
                }
            }
        } catch (NumberFormatException e) {
            return false;
        }
        return true;
    }

    private static long ipv4ToLong(String ip) {
        String[] parts = ip.split("\\.");
        long val = 0;
        for (String p : parts) {
            val = (val << IPV4_BITS_PER_OCTET) | Integer.parseInt(p);
        }
        return val;
    }
}
