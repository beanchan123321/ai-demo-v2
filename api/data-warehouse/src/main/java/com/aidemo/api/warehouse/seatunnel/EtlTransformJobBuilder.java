//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S1118：纯静态工具类补私有构造器
package com.aidemo.api.warehouse.seatunnel;

/**
 * SeaTunnel ETL 转换 Job HOCON 配置构建器
 * 支持数据清洗、字段映射、类型转换等 ETL 操作
 */
public class EtlTransformJobBuilder {

    private EtlTransformJobBuilder() {
    }

    /**
     * 构建基础 ETL Job 配置（Source → Transform → Sink）
     * @param sourceConfig source 端 HOCON 配置片段
     * @param sinkConfig   sink 端 HOCON 配置片段
     * @param transformConfig transform 端 HOCON 配置片段（可选）
     */
    public static String buildConfig(String sourceConfig, String sinkConfig, String transformConfig) {
        StringBuilder config = new StringBuilder();
        config.append("""
                env {
                    parallelism = 1
                    job.mode = "BATCH"
                }
                
                """);

        config.append("source = ").append(sourceConfig).append("\n\n");

        if (transformConfig != null && !transformConfig.isBlank()) {
            config.append("transform = ").append(transformConfig).append("\n\n");
        }

        config.append("sink = ").append(sinkConfig).append("\n");

        return config.toString();
    }
}
