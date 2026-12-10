package com.aidemo.api.warehouse;
import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.info.Contact;
import io.swagger.v3.oas.annotations.info.Info;
import lombok.extern.slf4j.Slf4j;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
/**
 * Data Warehouse 启动类 - 数据源管理 / 数据集 / SeaTunnel + Doris 数据仓库
 */
@Slf4j
@SpringBootApplication(scanBasePackages = {"com.aidemo.api.warehouse", "com.aidemo.common"})
@EnableDiscoveryClient
@MapperScan({"com.aidemo.api.warehouse.mapper", "com.aidemo.api.warehouse.semantic.metadata.mapper"})
@org.springframework.scheduling.annotation.EnableScheduling
@OpenAPIDefinition(
        info = @Info(
                title = "数据仓库 API",
                description = "数据源管理、数据集定义、SeaTunnel 数据同步、Doris OLAP 查询",
                version = "1.0.0",
                contact = @Contact(name = "ai-demo")
        )
)
public class DataWarehouseApplication {
    public static void main(String[] args) {
        SpringApplication.run(DataWarehouseApplication.class, args);
        log.info("========================================");
        log.info("Data Warehouse 服务启动成功！");
        log.info("数据源管理 / 数据集 / SeaTunnel + Doris");
        log.info("API 文档: http://localhost:9087/swagger-ui/index.html");
        log.info("========================================");
    }
}
