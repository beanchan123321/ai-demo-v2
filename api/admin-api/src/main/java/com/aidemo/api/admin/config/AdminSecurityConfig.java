//@AI-GEN:2026-11-11 [NEW] by [GLM] CHB - 注册 AdminSecurityProperties（SEC-011/014/015/016 模块级安全开关）与 RoleMutexPolicy
//@AI-GEN:2026-11-15 [FIX] by [GLM] CHB 评审缺陷修复：RoleMutexPolicy 畸形配置（组内 <2 码）fail-fast——IllegalArgumentException 直接阻断启动，不再静默丢弃互斥组（COD-AUTH-07）
package com.aidemo.api.admin.config;

import com.aidemo.api.admin.support.RoleMutexPolicy;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * admin-api 安全配置装配：注册模块级安全属性与角色互斥策略。
 */
@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(AdminSecurityProperties.class)
public class AdminSecurityConfig {

    /**
     * 【SEC-011】角色互斥策略（组定义来自 aidemo.security.role-mutex-groups，默认 SYS_ADMIN↔DATA_AUDITOR）。
     * <p>【2026-11-15 FIX】fail-fast：配置解析失败（组内角色码 &lt;2 个）时 RoleMutexPolicy 抛
     * IllegalArgumentException，此处不捕获、让 Spring 上下文启动失败——互斥矩阵静默失效等于
     * 三权分立红线失效；修复方式见异常信息（扁平 key 改分号形式 / YAML 列表逐项引号书写）。</p>
     */
    @Bean
    public RoleMutexPolicy roleMutexPolicy(AdminSecurityProperties properties) {
        return new RoleMutexPolicy(properties.getRoleMutexGroups());
    }
}
