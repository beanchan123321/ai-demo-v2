package com.aidemo.api.bi.service.impl;
import com.aidemo.api.bi.entity.BiPanelFilter;
import com.aidemo.api.bi.mapper.BiPanelFilterMapper;
import com.aidemo.api.bi.service.FilterService;
import com.aidemo.api.bi.service.PanelService;
import com.aidemo.api.bi.vo.FilterSaveRequest;
import com.aidemo.api.bi.vo.FilterVO;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.util.IdUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
// by [GLM] CHB P0-4 IDOR：过滤组件删除补大屏所有权校验（先反查所属大屏）
// by [GLM] CHB 等保遗留 #6：过滤组件保存（/filter/save）补目标大屏写权限校验
/**
 * FilterServiceImpl：业务服务实现。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FilterServiceImpl implements FilterService {
    /** HTTP 400：请求参数非法。 */
    private static final int HTTP_BAD_REQUEST = 400;

    private final BiPanelFilterMapper filterMapper;
    /** 复用 PanelServiceImpl#assureWriteAccess 的统一所有权判定（创建者本人/admin/历史无主大屏） // by [GLM] CHB */
    private final PanelService panelService;
    /**
     * 根据大屏 ID 查询其下所有过滤组件列表。
     */
    @Override
    public List<FilterVO> listByPanelId(Long panelId) {
        log.info("[listByPanelId] 查询过滤组件列表, panelId={}", panelId);
        List<FilterVO> list = filterMapper.selectByPanelId(panelId).stream()
                .map(FilterVO::fromEntity)
                .collect(Collectors.toList());
        log.debug("[listByPanelId] 查询完成, panelId={}, 过滤组件数={}", panelId, list.size());
        return list;
    }
    /**
     * 保存过滤组件（新增或更新）。
     * 根据 request 中是否携带 id 判断走 insert 还是 update 分支。
     * // by [GLM] CHB P0-4 IDOR：保存属写操作——新建用请求 panelId、
     * 更新用组件实际所属大屏，都先复用 assureWriteAccess 校验目标大屏写权限
     * （创建者本人/admin/历史无主大屏），防止把过滤组件挂到/改写到任意他人大屏。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public Long save(Long panelId, FilterSaveRequest request, String operatorName) {
        log.info("[save] 保存过滤组件, panelId={}, type={}, label={}, operator={}",
                panelId, request.getFilterType(), request.getLabel(), operatorName);
        BiPanelFilter entity;
        if (request.getId() != null) {
            entity = filterMapper.selectById(request.getId());
            if (entity == null) {
                throw new BusinessException("过滤组件不存在");
            }
            // 更新分支：组件实际所属大屏须可写（request.panelId 仅新建时生效，更新不改挂载）
            panelService.assureWriteAccess(entity.getPanelId(), operatorName);
        } else {
            assurePanelWritable(panelId, operatorName);
            entity = new BiPanelFilter();
            entity.setId(IdUtil.nextId());
            entity.setPanelId(panelId);
            if (request.getComponentId() != null) {
                entity.setComponentId(request.getComponentId());
            } else {
                entity.setComponentId(UUID.randomUUID().toString());
            }
        }
        if (request.getFilterType() != null) {
            entity.setFilterType(request.getFilterType());
        } else {
            entity.setFilterType("select");
        }
        entity.setFieldName(request.getFieldName());
        entity.setDatasetId(request.getDatasetId());
        entity.setLabel(request.getLabel());
        entity.setDefaultValue(request.getDefaultValue());
        entity.setOptionsJson(request.getOptionsJson());
        entity.setStyleJson(request.getStyleJson());
        if (request.getRequired() != null) {
            entity.setRequired(request.getRequired());
        } else {
            entity.setRequired(0);
        }
        if (request.getId() != null) {
            filterMapper.updateById(entity);
        } else {
            filterMapper.insert(entity);
        }
        log.info("[save] 过滤组件保存完成, filterId={}", entity.getId());
        return entity.getId();
    }
    /**
     * 根据 ID 删除单个过滤组件。
     * // by [GLM] CHB P0-4 IDOR：原实现裸 deleteById 可删任意他人大屏的过滤组件，
     * 现先反查所属大屏并做所有权校验（创建者本人/admin）；组件不存在时抛业务异常。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void delete(Long id, String operatorName) {
        log.info("[delete] 删除过滤组件, id={}, operator={}", id, operatorName);
        BiPanelFilter filter = filterMapper.selectById(id);
        if (filter == null) {
            throw new BusinessException("过滤组件不存在");
        }
        panelService.assureWriteAccess(filter.getPanelId(), operatorName);
        filterMapper.deleteById(id);
        log.info("[delete] 过滤组件删除完成, id={}", id);
    }
    /**
     * 根据大屏 ID 批量删除其下所有过滤组件。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void deleteByPanelId(Long panelId) {
        log.info("[deleteByPanelId] 删除大屏下所有过滤组件, panelId={}", panelId);
        filterMapper.deleteByPanelId(panelId);
        log.info("[deleteByPanelId] 删除完成, panelId={}", panelId);
    }
    /**
     * 新建分支的大屏可写校验：panelId 缺失直接 400；归属判定复用 assureWriteAccess
     * （创建者本人/admin/历史无主大屏），与 ChartServiceImpl#assurePanelWritable 同口径。
     * // by [GLM] CHB
     */
    private void assurePanelWritable(Long panelId, String operatorName) {
        if (panelId == null) {
            throw new BusinessException(HTTP_BAD_REQUEST, "过滤组件所属驾驶舱ID不能为空");
        }
        panelService.assureWriteAccess(panelId, operatorName);
    }
}
