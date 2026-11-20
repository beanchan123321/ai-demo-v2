//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB - 开启 @EnableScheduling：SEC-015 账号休眠定时任务依赖（模块内无其他 @Scheduled Bean，不影响既有行为）
package com.aidemo.api.admin;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.info.Contact;
import io.swagger.v3.oas.annotations.info.Info;
import lombok.extern.slf4j.Slf4j;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * User API 启动类 - 后台账号管理
 */
@Slf4j
@SpringBootApplication(scanBasePackages = {"com.aidemo.api.admin", "com.aidemo.common"})
@EnableCaching
@EnableScheduling
@EnableDiscoveryClient
@MapperScan("com.aidemo.api.admin.mapper")
@OpenAPIDefinition(
        info = @Info(
                title = "用户管理 API",
                description = "后台管理员账号、角色、菜单、权限管理接口",
                version = "1.0.0",
                contact = @Contact(name = "ai-demo")
        )
)
public class UserApiApplication {

    public static void main(String[] args) {
        SpringApplication.run(UserApiApplication.class, args);
        log.info("========================================");
        log.info("User API 启动成功！");
        log.info("后台账号管理服务");
        log.info("API 文档: http://localhost:8082/swagger-ui/index.html");
        log.info("========================================");
    }
}
