package com.aidemo.api.warehouse.service.impl;
import com.aidemo.api.warehouse.entity.DwDatasetDigest;
import com.aidemo.api.warehouse.entity.DwDatasetFieldMeta;
import com.aidemo.api.warehouse.entity.DwDatasetRecommend;
import com.aidemo.api.warehouse.enums.SemanticRole;
import com.aidemo.api.warehouse.mapper.DwDatasetDigestMapper;
import com.aidemo.api.warehouse.mapper.DwDatasetFieldMetaMapper;
import com.aidemo.api.warehouse.mapper.DwDatasetRecommendMapper;
import com.aidemo.api.warehouse.service.DataIntelligenceService;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.util.IdUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
@Slf4j
@Service
@RequiredArgsConstructor
public class DataIntelligenceServiceImpl implements DataIntelligenceService {
    private final DwDatasetDigestMapper digestMapper;
    private final DwDatasetFieldMetaMapper fieldMetaMapper;
    private final DwDatasetRecommendMapper recommendMapper;
    /**
     * 获取数据集摘要信息
     *
     * @param datasetId 数据集 ID
     * @return 数据集摘要
     */
    @Override
    public DwDatasetDigest getDigest(Long datasetId) {
        log.info("[getDigest] 查询数据集摘要, datasetId={}", datasetId);
        return digestMapper.selectByDatasetId(datasetId);
    }
    /**
     * 获取数据集字段元数据列表
     *
     * @param datasetId 数据集 ID
     * @return 字段元数据列表
     */
    @Override
    public List<DwDatasetFieldMeta> getFieldMetas(Long datasetId) {
        log.info("[getFieldMetas] 查询字段元数据, datasetId={}", datasetId);
        return fieldMetaMapper.selectByDatasetId(datasetId);
    }
    /**
     * 获取数据集查询推荐配置
     *
     * @param datasetId 数据集 ID
     * @return 查询推荐配置
     */
    @Override
    public DwDatasetRecommend getRecommend(Long datasetId) {
        log.info("[getRecommend] 查询推荐配置, datasetId={}", datasetId);
        return recommendMapper.selectByDatasetId(datasetId);
    }
    /**
     * 保存数据集摘要信息
     *
     * @param digest 摘要实体
     */
    @Override
    public void saveDigest(DwDatasetDigest digest) {
        log.info("[saveDigest] 开始保存摘要, datasetId={}", digest.getDatasetId());
        if (digest.getId() == null) {
            digest.setId(IdUtil.nextId());
        }
        digestMapper.upsert(digest);
        log.info("[saveDigest] 摘要保存完成, datasetId={}", digest.getDatasetId());
    }
    /**
     * 批量保存字段元数据（先删后插）
     *
     * @param metas 字段元数据列表
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    @CacheEvict(value = "dw:fields", allEntries = true)
    public void saveFieldMetas(List<DwDatasetFieldMeta> metas) {
        if (metas == null || metas.isEmpty()) {
            return;
        }
        Long datasetId = metas.get(0).getDatasetId();
        log.info("[saveFieldMetas] 开始保存字段元数据, datasetId={}, count={}", datasetId, metas.size());
        // 语义角色是人工/数据侧声明，AI 重新生成元数据时不得清空：先快照，再回填到未声明角色的入参行
        Map<String, String> declaredRoles = existingSemanticRoles(datasetId);
        fieldMetaMapper.deleteByDatasetId(datasetId);
        for (DwDatasetFieldMeta m : metas) {
            if (m.getId() == null) {
                m.setId(IdUtil.nextId());
            }
            if (m.getSemanticRole() == null || m.getSemanticRole().isBlank()) {
                String kept = declaredRoles.get(normalizeFieldName(m.getFieldName()));
                if (kept != null) {
                    m.setSemanticRole(kept);
                }
            }
        }
        fieldMetaMapper.batchInsert(metas);
        log.info("[saveFieldMetas] 字段元数据保存完成, datasetId={}, count={}", datasetId, metas.size());
    }

    private Map<String, String> existingSemanticRoles(Long datasetId) {
        Map<String, String> roles = new LinkedHashMap<>();
        List<DwDatasetFieldMeta> existing = fieldMetaMapper.selectByDatasetId(datasetId);
        if (existing == null) {
            return roles;
        }
        for (DwDatasetFieldMeta meta : existing) {
            if (meta.getSemanticRole() != null && !meta.getSemanticRole().isBlank()) {
                roles.put(normalizeFieldName(meta.getFieldName()), meta.getSemanticRole());
            }
        }
        return roles;
    }

    private static String normalizeFieldName(String fieldName) {
        return fieldName == null ? "" : fieldName.trim().toLowerCase(Locale.ROOT);
    }

    /**
     * 声明单个字段的语义角色：已存在的元数据行只更新角色，缺失时新建最小行。
     *
     * @param datasetId    数据集 ID
     * @param fieldName    物理字段名
     * @param semanticRole 语义角色
     * @return 是否写入成功
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    @CacheEvict(value = "dw:fields", allEntries = true)
    public boolean declareFieldSemanticRole(Long datasetId, String fieldName, String semanticRole) {
        SemanticRole role = SemanticRole.requireValid(semanticRole);
        String field = fieldName == null ? "" : fieldName.trim();
        if (field.isEmpty()) {
            throw new BusinessException(400, "fieldName 不能为空");
        }
        int updated = fieldMetaMapper.updateSemanticRole(datasetId, field, role.name());
        if (updated > 0) {
            log.info("[declareFieldSemanticRole] 更新语义角色, datasetId={}, field={}, role={}",
                    datasetId, field, role.name());
            return true;
        }
        DwDatasetFieldMeta meta = new DwDatasetFieldMeta();
        meta.setId(IdUtil.nextId());
        meta.setDatasetId(datasetId);
        meta.setFieldName(field);
        meta.setSemanticRole(role.name());
        boolean inserted = fieldMetaMapper.insert(meta) > 0;
        log.info("[declareFieldSemanticRole] 新建字段元数据并声明角色, datasetId={}, field={}, role={}, inserted={}",
                datasetId, field, role.name(), inserted);
        return inserted;
    }
    /**
     * 清除单个字段的语义角色声明，使其回落到推断值。
     *
     * @param datasetId 数据集 ID
     * @param fieldName 物理字段名
     * @return 是否实际清除了声明
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    @CacheEvict(value = "dw:fields", allEntries = true)
    public boolean clearFieldSemanticRole(Long datasetId, String fieldName) {
        String field = fieldName == null ? "" : fieldName.trim();
        if (field.isEmpty()) {
            throw new BusinessException(400, "fieldName 不能为空");
        }
        int cleared = fieldMetaMapper.updateSemanticRole(datasetId, field, null);
        log.info("[clearFieldSemanticRole] 清除语义角色声明, datasetId={}, field={}, cleared={}",
                datasetId, field, cleared);
        return cleared > 0;
    }
    /**
     * 批量声明或清除字段语义角色。
     *
     * <p>两段式：先全量校验（字段名 + 角色取值），全部通过后才写库，
     * 避免「前几行已写入、后一行非法」的部分写入。
     *
     * @param datasetId           数据集 ID
     * @param semanticRoleByField 物理列名 → 角色编码（null/空表示清除）
     * @return 实际写入或清除的字段数
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    @CacheEvict(value = "dw:fields", allEntries = true)
    public int applyFieldSemanticRoles(Long datasetId, Map<String, String> semanticRoleByField) {
        if (semanticRoleByField == null || semanticRoleByField.isEmpty()) {
            return 0;
        }
        Map<String, SemanticRole> planned = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : semanticRoleByField.entrySet()) {
            String field = entry.getKey() == null ? "" : entry.getKey().trim();
            if (field.isEmpty()) {
                throw new BusinessException(400, "fieldName 不能为空");
            }
            String raw = entry.getValue();
            planned.put(field, raw == null || raw.isBlank() ? null : SemanticRole.requireValid(raw));
        }
        int affected = 0;
        for (Map.Entry<String, SemanticRole> entry : planned.entrySet()) {
            String role = entry.getValue() == null ? null : entry.getValue().name();
            int updated = fieldMetaMapper.updateSemanticRole(datasetId, entry.getKey(), role);
            if (updated == 0 && role != null) {
                DwDatasetFieldMeta meta = new DwDatasetFieldMeta();
                meta.setId(IdUtil.nextId());
                meta.setDatasetId(datasetId);
                meta.setFieldName(entry.getKey());
                meta.setSemanticRole(role);
                updated = fieldMetaMapper.insert(meta);
            }
            affected += updated > 0 ? 1 : 0;
        }
        log.info("[applyFieldSemanticRoles] 语义角色批量落库完成, datasetId={}, requested={}, affected={}",
                datasetId, planned.size(), affected);
        return affected;
    }
    /**
     * 保存查询推荐配置
     *
     * @param recommend 推荐配置实体
     */
    @Override
    public void saveRecommend(DwDatasetRecommend recommend) {
        log.info("[saveRecommend] 开始保存推荐配置, datasetId={}", recommend.getDatasetId());
        if (recommend.getId() == null) {
            recommend.setId(IdUtil.nextId());
        }
        recommendMapper.upsert(recommend);
        log.info("[saveRecommend] 推荐配置保存完成, datasetId={}", recommend.getDatasetId());
    }
}
