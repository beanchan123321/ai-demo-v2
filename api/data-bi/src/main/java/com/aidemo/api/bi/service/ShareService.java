package com.aidemo.api.bi.service;

import com.aidemo.api.bi.vo.ShareRequest;
import com.aidemo.api.bi.vo.ShareVO;

import java.util.List;

public interface ShareService {

    List<ShareVO> listByPanelId(Long panelId);

    /**
     * 分享大屏。
     * //@AI-GEN:2026-11-11 [FIX] by [GLM] CHB P0-4：分享/改授权属写操作，先做大屏所有权校验
     * （operatorName：创建者本人或 admin）。
     */
    void share(ShareRequest request, String operatorName);

    /**
     * 取消单条分享。
     * //@AI-GEN:2026-11-11 [FIX] by [GLM] CHB P0-4：先反查分享记录所属大屏并做所有权校验。
     */
    void unshare(Long id, String operatorName);

    void unshareByPanelId(Long panelId);
}
