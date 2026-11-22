package com.aidemo.api.warehouse.service;

import com.aidemo.api.warehouse.entity.DwDatasetDigest;
import com.aidemo.api.warehouse.entity.DwDatasetFieldMeta;
import com.aidemo.api.warehouse.entity.DwDatasetRecommend;

import java.util.List;

/**
 * 数据智能服务 — 提供 Digest / Schema Discovery / Recommendation 元数据。
 */
public interface DataIntelligenceService {

    /** 获取数据集摘要 */
    DwDatasetDigest getDigest(Long datasetId);

    /** 获取字段扩展元数据 */
    List<DwDatasetFieldMeta> getFieldMetas(Long datasetId);

    /** 获取查询推荐 */
    DwDatasetRecommend getRecommend(Long datasetId);

    /** 保存/更新摘要 */
    void saveDigest(DwDatasetDigest digest);

    /** 批量保存字段元数据（先删后插） */
    void saveFieldMetas(List<DwDatasetFieldMeta> metas);

    /** 保存/更新推荐 */
    void saveRecommend(DwDatasetRecommend recommend);
}
