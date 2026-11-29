package com.aidemo.api.warehouse.service.impl;
import com.aidemo.api.warehouse.entity.DwDatasetDigest;
import com.aidemo.api.warehouse.entity.DwDatasetFieldMeta;
import com.aidemo.api.warehouse.entity.DwDatasetRecommend;
import com.aidemo.api.warehouse.mapper.DwDatasetDigestMapper;
import com.aidemo.api.warehouse.mapper.DwDatasetFieldMetaMapper;
import com.aidemo.api.warehouse.mapper.DwDatasetRecommendMapper;
import com.aidemo.api.warehouse.service.DataIntelligenceService;
import com.aidemo.common.util.IdUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;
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
    public void saveFieldMetas(List<DwDatasetFieldMeta> metas) {
        if (metas == null || metas.isEmpty()) {
            return;
        }
        Long datasetId = metas.get(0).getDatasetId();
        log.info("[saveFieldMetas] 开始保存字段元数据, datasetId={}, count={}", datasetId, metas.size());
        fieldMetaMapper.deleteByDatasetId(datasetId);
        for (DwDatasetFieldMeta m : metas) {
            if (m.getId() == null) {
                m.setId(IdUtil.nextId());
            }
        }
        fieldMetaMapper.batchInsert(metas);
        log.info("[saveFieldMetas] 字段元数据保存完成, datasetId={}, count={}", datasetId, metas.size());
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
