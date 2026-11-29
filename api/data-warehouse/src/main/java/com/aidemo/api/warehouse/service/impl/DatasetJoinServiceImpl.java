package com.aidemo.api.warehouse.service.impl;
import com.aidemo.api.warehouse.entity.DwDatasetJoin;
import com.aidemo.api.warehouse.mapper.DwDatasetJoinMapper;
import com.aidemo.api.warehouse.service.DatasetJoinService;
import com.aidemo.common.util.IdUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;
@Slf4j
@Service
@RequiredArgsConstructor
public class DatasetJoinServiceImpl implements DatasetJoinService {
    private final DwDatasetJoinMapper joinMapper;
    /**
     * 根据数据集 ID 查询 JOIN 配置列表
     *
     * @param datasetId 数据集 ID
     * @return JOIN 配置列表
     */
    @Override
    public List<DwDatasetJoin> listByDatasetId(Long datasetId) {
        log.info("[listByDatasetId] 查询JOIN配置, datasetId={}", datasetId);
        List<DwDatasetJoin> result = joinMapper.selectByDatasetId(datasetId);
        log.info("[listByDatasetId] 查询完成, datasetId={}, 返回数量={}", datasetId, result.size());
        return result;
    }
    /**
     * 保存 JOIN 配置（新增或更新）
     *
     * @param entity JOIN 配置实体
     * @return JOIN 配置 ID
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public Long save(DwDatasetJoin entity) {
        log.info("[save] 开始保存JOIN配置: datasetId={}, joinDatasetId={}, joinType={}", entity.getDatasetId(), entity.getJoinDatasetId(), entity.getJoinType());
        if (entity.getId() != null) {
            joinMapper.updateById(entity);
            return entity.getId();
        }
        entity.setId(IdUtil.nextId());
        if (entity.getJoinType() == null) {
            entity.setJoinType("LEFT");
        }
        if (entity.getEnabled() == null) {
            entity.setEnabled(1);
        }
        if (entity.getSortOrder() == null) {
            entity.setSortOrder(0);
        }
        joinMapper.insert(entity);
        log.info("[save] JOIN配置保存完成, id={}", entity.getId());
        return entity.getId();
    }
    /**
     * 删除 JOIN 配置
     *
     * @param id JOIN 配置 ID
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        log.info("[delete] 删除JOIN配置, id={}", id);
        joinMapper.deleteById(id);
        log.info("[delete] JOIN配置删除完成, id={}", id);
    }
    /**
     * 根据数据集 ID 删除所有 JOIN 配置
     *
     * @param datasetId 数据集 ID
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteByDatasetId(Long datasetId) {
        log.info("[deleteByDatasetId] 删除数据集的所有JOIN配置, datasetId={}", datasetId);
        joinMapper.deleteByDatasetId(datasetId);
        log.info("[deleteByDatasetId] 删除完成, datasetId={}", datasetId);
    }
}
