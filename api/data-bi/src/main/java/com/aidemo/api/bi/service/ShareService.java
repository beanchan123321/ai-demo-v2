package com.aidemo.api.bi.service;
import com.aidemo.api.bi.vo.ShareRequest;
import com.aidemo.api.bi.vo.ShareVO;
import java.util.List;
/**
 * ShareService：业务服务接口。
 */
public interface ShareService {
/**
 * 对按大屏ID 执行列出 操作。
 */
    List<ShareVO> listByPanelId(Long panelId);
    /**
     * 分享大屏。
     * // by [GLM] CHB P0-4：分享/改授权属写操作，先做大屏所有权校验
     * （operatorName：创建者本人或 admin）。
     */
    void share(ShareRequest request, String operatorName);
    /**
     * 取消单条分享。
     * // by [GLM] CHB P0-4：先反查分享记录所属大屏并做所有权校验。
     */
    void unshare(Long id, String operatorName);
/**
 * 处理unshare按大屏ID。
 */
    void unshareByPanelId(Long panelId);
}
