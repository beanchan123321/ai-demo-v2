package com.aidemo.api.bi.service;
import com.aidemo.api.bi.vo.FilterSaveRequest;
import com.aidemo.api.bi.vo.FilterVO;
import java.util.List;
/**
 * FilterService：业务服务接口。
 */
public interface FilterService {
    /** 获取大屏下所有过滤组件 */
/**
 * 对按大屏ID 执行列出 操作。
 */
    List<FilterVO> listByPanelId(Long panelId);
    /**
     * 保存/更新过滤组件。
     * // by [GLM] CHB：保存属写操作，目标大屏须可写
     * （operatorName：创建者本人/admin/历史无主大屏；更新分支校验组件实际所属大屏）。
     */
    Long save(Long panelId, FilterSaveRequest request, String operatorName);
    /**
     * 删除过滤组件。
     * // by [GLM] CHB P0-4：先反查组件所属大屏并做所有权校验
     * （operatorName：创建者本人或 admin），原实现为裸 deleteById（IDOR）。
     */
    void delete(Long id, String operatorName);
    /** 删除大屏下所有过滤组件（级联删除用） */
/**
 * 对按大屏ID 执行删除 操作。
 */
    void deleteByPanelId(Long panelId);
}
