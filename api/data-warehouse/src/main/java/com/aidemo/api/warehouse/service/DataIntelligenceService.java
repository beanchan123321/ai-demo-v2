package com.aidemo.api.warehouse.service;
import com.aidemo.api.warehouse.entity.DwDatasetDigest;
import com.aidemo.api.warehouse.entity.DwDatasetFieldMeta;
import com.aidemo.api.warehouse.entity.DwDatasetRecommend;
import java.util.List;
import java.util.Map;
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
    /**
     * 清除单个字段的语义角色声明，使其回落到推断值。
     *
     * <p>只把 {@code semantic_role} 置空，保留展示名/枚举/描述等既有元数据；
     * 字段元数据行不存在时视为已是未声明，返回 false。
     *
     * @param datasetId 数据集 ID
     * @param fieldName 物理字段名
     * @return 是否实际清除了声明
     */
    boolean clearFieldSemanticRole(Long datasetId, String fieldName);
    /**
     * 批量声明或清除字段语义角色（租户侧管理页使用）。
     *
     * <p>{@code semanticRoleByField} 的 value 为空表示清除声明；
     * 先全量校验角色取值，再落库，任何一条非法都整体拒绝。
     *
     * @param datasetId           数据集 ID
     * @param semanticRoleByField 物理列名 → 角色编码（可为 null 表示清除）
     * @return 实际写入或清除的字段数
     */
    int applyFieldSemanticRoles(Long datasetId, Map<String, String> semanticRoleByField);
    /** 保存/更新推荐 */
    void saveRecommend(DwDatasetRecommend recommend);
}
