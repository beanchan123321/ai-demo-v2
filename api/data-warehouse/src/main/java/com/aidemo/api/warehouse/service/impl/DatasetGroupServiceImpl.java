package com.aidemo.api.warehouse.service.impl;
import com.aidemo.api.warehouse.entity.DwDatasetGroup;
import com.aidemo.api.warehouse.mapper.DwDatasetGroupMapper;
import com.aidemo.api.warehouse.service.DatasetGroupService;
import com.aidemo.api.warehouse.vo.DatasetGroupRequest;
import com.aidemo.api.warehouse.vo.DatasetGroupVO;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.util.IdUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
// by [GLM] CHB - Sonar S3864：Stream.peek 换 map（副作用保留在 map 内）
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
@Slf4j
@Service
@RequiredArgsConstructor
public class DatasetGroupServiceImpl implements DatasetGroupService {
    private final DwDatasetGroupMapper groupMapper;
    /**
     * 获取数据集分组树
     *
     * @return 分组树列表
     */
    @Override
    public List<DatasetGroupVO> tree() {
        log.info("获取数据集分组树");
        List<DwDatasetGroup> all = groupMapper.selectAll();
        List<DatasetGroupVO> voList = all.stream()
                .map(DatasetGroupVO::fromEntity)
                .collect(Collectors.toList());
        return buildTree(voList, 0L);
    }
    private List<DatasetGroupVO> buildTree(List<DatasetGroupVO> list, Long pid) {
        return list.stream()
                .filter(g -> Objects.equals(g.getPid(), pid))
                .map(g -> {
                    g.setChildren(buildTree(list, g.getId()));
                    return g;
                })
                .collect(Collectors.toList());
    }
    /**
     * 创建数据集分组
     *
     * @param request 创建请求
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void save(DatasetGroupRequest request) {
        log.info("创建数据集分组: {}", request.getName());
        DwDatasetGroup group = new DwDatasetGroup();
        group.setId(IdUtil.nextId());
        group.setName(request.getName());
        group.setPid(request.getPid());
        group.setType(request.getType());
        // 计算层级
        if (request.getPid() != null && request.getPid() > 0) {
            DwDatasetGroup parent = groupMapper.selectById(request.getPid());
            if (parent == null) {
                throw new BusinessException("父分组不存在");
            }
            group.setLevel(parent.getLevel() + 1);
        } else {
            group.setLevel(1);
        }
        groupMapper.insert(group);
    }
    /**
     * 更新数据集分组
     *
     * @param id      分组 ID
     * @param request 更新请求
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void update(Long id, DatasetGroupRequest request) {
        log.info("更新数据集分组, id={}", id);
        DwDatasetGroup group = groupMapper.selectById(id);
        if (group == null) {
            throw new BusinessException("分组不存在");
        }
        group.setName(request.getName());
        groupMapper.updateById(group);
    }
    /**
     * 删除数据集分组（有子分组时不允许删除）
     *
     * @param id 分组 ID
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id) {
        log.info("删除数据集分组, id={}", id);
        DwDatasetGroup group = groupMapper.selectById(id);
        if (group == null) {
            throw new BusinessException("分组不存在");
        }
        int childCount = groupMapper.countByPid(id);
        if (childCount > 0) {
            throw new BusinessException("该分组下有子分组，无法删除");
        }
        groupMapper.deleteById(id);
    }
}
