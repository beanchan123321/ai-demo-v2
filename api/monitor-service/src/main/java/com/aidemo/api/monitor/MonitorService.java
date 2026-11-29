//@AI-GEN:2026-11-19 [MOD] by [GLM] CHB 架构债 A9/A13 收尾：aimonitor 包已随 AI 报告下线删除（2026-11-13），
// 清理启动类残留的 scanBasePackages/@MapperScan 死引用
//@AI-GEN:2026-11-29 [FIX] by [GLM] CHB ADV-152 Sonar：S103 长行拆分 / S1176 main 方法 Javadoc
package com.aidemo.api.monitor;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.EnableAspectJAutoProxy;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * 智能监控告警平台
 */
@SpringBootApplication(scanBasePackages = {"com.aidemo.api.monitor", "com.aidemo.common"})
@MapperScan({"com.aidemo.api.monitor.mapper"})
@EnableScheduling
@EnableAspectJAutoProxy
public class MonitorService {

    /**
     * 服务启动入口
     *
     * @param args 命令行参数
     */
    public static void main(String[] args) {
        SpringApplication.run(MonitorService.class, args);
    }
}
