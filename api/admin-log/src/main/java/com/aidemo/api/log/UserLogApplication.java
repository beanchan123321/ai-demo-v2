//@AI-GEN:2026-10-23 [MOD] by [GLM] CHB
package com.aidemo.api.log;

import lombok.extern.slf4j.Slf4j;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * User Log 启动类 - 操作日志收集服务
 * 通过 RocketMQ 消费 admin-api 发送的操作日志消息并持久化
 */
@Slf4j
@EnableScheduling
@SpringBootApplication(scanBasePackages = {"com.aidemo.api.log", "com.aidemo.common"})
@EnableDiscoveryClient
@MapperScan("com.aidemo.api.log.mapper")
public class UserLogApplication {

    public static void main(String[] args) {
        SpringApplication.run(UserLogApplication.class, args);
        log.info("========================================");
        log.info("User Log 启动成功！");
        log.info("操作日志收集服务 (RocketMQ Consumer)");
        log.info("========================================");
    }
}
