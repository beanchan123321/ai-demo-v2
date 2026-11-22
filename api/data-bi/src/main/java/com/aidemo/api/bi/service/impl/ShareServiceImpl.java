package com.aidemo.api.bi.service.impl;

import com.aidemo.api.bi.entity.BiPanelShare;
import com.aidemo.api.bi.mapper.BiPanelShareMapper;
import com.aidemo.api.bi.service.PanelService;
import com.aidemo.api.bi.service.ShareService;
import com.aidemo.api.bi.vo.ShareRequest;
import com.aidemo.api.bi.vo.ShareVO;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.util.IdUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

//@AI-GEN:2026-11-11 [FIX] by [GLM] CHB P0-4 IDOR：大屏分享/取消分享补所有权校验（先反查所属大屏）
@Slf4j
@Service
@RequiredArgsConstructor
public class ShareServiceImpl implements ShareService {

    private final BiPanelShareMapper shareMapper;
    /** 复用 PanelServiceImpl#assureWriteAccess 的统一所有权判定（创建者本人/admin/历史无主大屏） //@AI-GEN:2026-11-11 [FIX] by [GLM] CHB */
    private final PanelService panelService;

    /**
     * 查询指定大屏的分享记录列表。
     */
    @Override
    public List<ShareVO> listByPanelId(Long panelId) {
        log.info("[listByPanelId] 查询大屏分享列表, panelId={}", panelId);
        List<ShareVO> list = shareMapper.selectByPanelId(panelId).stream()
                .map(ShareVO::fromEntity)
                .toList();
        log.debug("[listByPanelId] 查询完成, panelId={}, 分享数={}", panelId, list.size());
        return list;
    }

    /**
     * 分享大屏给指定目标（幂等处理：先删后插）。
     * //@AI-GEN:2026-11-11 [FIX] by [GLM] CHB P0-4 IDOR：分享会改写大屏可见授权，等同编辑大屏，
     * 先复用 assureWriteAccess 校验调用者所有权（创建者本人/admin），同时覆盖原"大屏不存在"判定。
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public void share(ShareRequest request, String operatorName) {
        log.info("[share] 分享大屏, panelId={}, targetType={}, targetIds={}, operator={}",
                request.getPanelId(), request.getTargetType(), request.getTargetIds(), operatorName);
        if (request.getPanelId() == null) {
            throw new BusinessException("驾驶舱ID不能为空");
        }
        panelService.assureWriteAccess(request.getPanelId(), operatorName);
        if (request.getTargetIds() == null || request.getTargetIds().isEmpty()) {
            throw new BusinessException("分享目标不能为空");
        }

        for (Long targetId : request.getTargetIds()) {
            // 幂等：先删除已存在的同目标分享
            shareMapper.deleteByTarget(request.getPanelId(), request.getTargetType(), targetId);

            BiPanelShare share = new BiPanelShare();
            share.setId(IdUtil.nextId());
            share.setPanelId(request.getPanelId());
            share.setTargetType(request.getTargetType());
            share.setTargetId(targetId);
            shareMapper.insert(share);
        }
        log.info("[share] 分享完成, panelId={}, targetType={}, 分享数={}",
                request.getPanelId(), request.getTargetType(), request.getTargetIds().size());
    }

    /**
     * 取消单条分享。
     * //@AI-GEN:2026-11-11 [FIX] by [GLM] CHB P0-4 IDOR：原实现裸 deleteById 可删任意大屏的分享授权，
     * 现先反查分享记录所属大屏并做所有权校验（创建者本人/admin）；记录不存在时抛业务异常。
     */
    @Override
    public void unshare(Long id, String operatorName) {
        log.info("[unshare] 取消分享, id={}, operator={}", id, operatorName);
        BiPanelShare share = shareMapper.selectById(id);
        if (share == null) {
            throw new BusinessException("分享记录不存在");
        }
        panelService.assureWriteAccess(share.getPanelId(), operatorName);
        shareMapper.deleteById(id);
        log.info("[unshare] 取消分享完成, id={}", id);
    }

    /**
     * 根据大屏 ID 取消所有分享。
     */
    @Override
    public void unshareByPanelId(Long panelId) {
        log.info("[unshareByPanelId] 取消大屏所有分享, panelId={}", panelId);
        shareMapper.deleteByPanelId(panelId);
        log.info("[unshareByPanelId] 取消完成, panelId={}", panelId);
    }
}
