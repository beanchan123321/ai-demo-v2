package com.aidemo.api.warehouse.service;

import com.aidemo.api.warehouse.entity.DwDatasetJoin;
import org.springframework.stereotype.Service;

import java.util.List;

/**
 * Dataset JOIN 服务接口 - 暂时存根，防止编译错误
 */
@Service
public interface DatasetJoinService {
    /** 根据数据集 ID 查询 JOIN 配置列表 */
    List<DwDatasetJoin> listByDatasetId(Long datasetId);
    
    /** 保存 JOIN 配置 */
    Long save(DwDatasetJoin entity);
    
    /** 删除 JOIN 配置 */
    void delete(Long id);
    
    /** 根据数据集 ID 删除所有 JOIN 配置 */
    void deleteByDatasetId(Long datasetId);
}
