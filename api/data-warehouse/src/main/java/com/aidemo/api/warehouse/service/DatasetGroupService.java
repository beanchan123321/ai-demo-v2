package com.aidemo.api.warehouse.service;

import com.aidemo.api.warehouse.vo.DatasetGroupRequest;
import com.aidemo.api.warehouse.vo.DatasetGroupVO;
import java.util.List;

public interface DatasetGroupService {
    List<DatasetGroupVO> tree();
    void save(DatasetGroupRequest request);
    void update(Long id, DatasetGroupRequest request);
    void delete(Long id);
}
