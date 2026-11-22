package com.aidemo.api.warehouse.service;

/**
 * Doris Schema 管理服务接口
 * 负责自动创建/同步 Doris 表结构，为 SeaTunnel CDC 同步铺路
 */
public interface DorisSchemaService {

    /**
     * 在 Doris 中创建对应的 OLAP 表
     * @param tableName Doris 表名
     * @param sourceDatasourceId 源数据源 ID（获取字段信息）
     * @param sourceTable 源表名
     */
    void createDorisTable(String tableName, Long sourceDatasourceId, String sourceTable);

    /**
     * 基于数据集 ID 创建 Doris 表（推荐入口）
     * @param datasetTableId 数据集表 ID
     */
    void createDorisTable(Long datasetTableId);

    /**
     * 检查 Doris 中表是否存在
     */
    boolean tableExists(String tableName);
}
