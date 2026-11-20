//@AI-GEN:2026-10-23 [FIX] by [GLM] CHB
package com.aidemo.gateway;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;

/**
 * User Gateway 启动类
 */
@Slf4j
@SpringBootApplication(scanBasePackages = {"com.aidemo.gateway", "com.aidemo.common"})
@EnableDiscoveryClient
public class UserGatewayApplication {

    public static void main(String[] args) {
        SpringApplication.run(UserGatewayApplication.class, args);
        log.info("========================================");
        log.info("User Gateway 启动成功！");
        log.info("========================================");
    }
}
