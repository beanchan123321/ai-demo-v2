package com.aidemo.api.bi;
import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.info.Contact;
import io.swagger.v3.oas.annotations.info.Info;
import lombok.extern.slf4j.Slf4j;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
/**
 * Data BI 启动类 - 数据源管理 / 数据集 / 数据大屏
 */
@Slf4j
@SpringBootApplication(scanBasePackages = {"com.aidemo.api.bi", "com.aidemo.common"})
@EnableDiscoveryClient
@MapperScan("com.aidemo.api.bi.mapper")
@OpenAPIDefinition(
        info = @Info(
                title = "数据分析 BI API",
                description = "数据源管理、数据集定义、驾驶舱编排",
                version = "1.0.0",
                contact = @Contact(name = "ai-demo")
        )
)
/**
 * DataBiApplication：应用启动入口。
 */
public class DataBiApplication {
/**
 * 处理main。
 */
    public static void main(String[] args) {
        SpringApplication.run(DataBiApplication.class, args);
        log.info("========================================");
        log.info("Data BI 服务启动成功！");
        log.info("数据源管理 / 数据集 / 数据大屏");
        log.info("API 文档: http://localhost:9086/swagger-ui/index.html");
        log.info("========================================");
    }
}
