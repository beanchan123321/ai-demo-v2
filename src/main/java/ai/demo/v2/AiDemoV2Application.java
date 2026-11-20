package ai.demo.v2;

import ai.demo.v2.core.PlatformInfo;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * ai-demo-v2 启动入口。
 * 当前只装配 Web + Actuator，用于打通“构建 -> 镜像 -> 指标抓取”的运维链路；
 * 业务模块（MyBatis/Redis/Nacos/RocketMQ/Milvus）接入时再逐个补齐配置。
 */
@SpringBootApplication
public class AiDemoV2Application {

    private static final Logger log = LoggerFactory.getLogger(AiDemoV2Application.class);

    public static void main(String[] args) {
        SpringApplication.run(AiDemoV2Application.class, args);
        log.info("{} started", PlatformInfo.current().displayName());
    }
}
