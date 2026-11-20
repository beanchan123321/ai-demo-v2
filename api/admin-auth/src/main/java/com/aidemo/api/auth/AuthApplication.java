package com.aidemo.api.auth;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;

/**
 * User Auth 启动类 - 认证与权限验证服务
 * 不依赖MySQL数据库，仅使用Redis进行鉴权
 */
@Slf4j
@SpringBootApplication(scanBasePackages = {"com.aidemo.api.auth", "com.aidemo.common"})
@EnableDiscoveryClient
public class AuthApplication {

    public static void main(String[] args) {
        SpringApplication.run(AuthApplication.class, args);
        log.info("========================================");
        log.info("User Auth 启动成功！");
        log.info("认证与权限验证服务");
        log.info("========================================");
    }
}
