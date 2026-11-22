// 注册 ClientIpProperties（N16 可信代理配置）
package com.aidemo.api.auth.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * admin-auth 客户端来源 IP 配置装配。
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(ClientIpProperties.class)
public class ClientIpConfig {
}
