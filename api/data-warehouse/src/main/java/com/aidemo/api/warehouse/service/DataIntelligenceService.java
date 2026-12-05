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
    /**
     * 声明单个字段的语义角色。
     *
     * <p>字段元数据行不存在时新建一行；已存在则只更新 semantic_role，
     * 不触碰展示名、枚举与描述等既有元数据。
     *
     * @param datasetId    数据集 ID
     * @param fieldName    物理字段名
     * @param semanticRole 语义角色，取值见 SemanticRole
     * @return 是否写入成功
     */
    boolean declareFieldSemanticRole(Long datasetId, String fieldName, String semanticRole);
    /** 保存/更新推荐 */
    void saveRecommend(DwDatasetRecommend recommend);
}
