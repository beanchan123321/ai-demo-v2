//@AI-GEN:2026-11-11 [FIX] by [GLM] CHB P0-4 大屏分享归属校验回归
package com.aidemo.api.bi.service.impl;

import com.aidemo.api.bi.entity.BiPanelShare;
import com.aidemo.api.bi.mapper.BiPanelShareMapper;
import com.aidemo.api.bi.service.PanelService;
import com.aidemo.api.bi.vo.ShareRequest;
import com.aidemo.common.exception.BusinessException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * ShareServiceImpl 单元测试（P0-4 IDOR 修复回归）：
 * 分享会改写大屏可见授权，必须复用 assureWriteAccess；取消分享需先反查分享记录所属大屏。
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("ShareServiceImpl - 大屏分享归属校验")
class ShareServiceImplTest {

    @Mock
    private BiPanelShareMapper shareMapper;
    @Mock
    private PanelService panelService;

    @InjectMocks
    private ShareServiceImpl shareService;

    private ShareRequest shareRequest(Long panelId, Long... targetIds) {
        ShareRequest request = new ShareRequest();
        request.setPanelId(panelId);
        request.setTargetType("user");
        request.setTargetIds(List.of(targetIds));
        return request;
    }

    @Test
    @DisplayName("属主分享 → 校验写权限后幂等写入（先删后插）")
    void shouldShareForOwner() {
        shareService.share(shareRequest(100L, 1L, 2L), "op");

        verify(panelService).assureWriteAccess(100L, "op");
        verify(shareMapper).deleteByTarget(100L, "user", 1L);
        verify(shareMapper).deleteByTarget(100L, "user", 2L);
        verify(shareMapper, times(2)).insert(any(BiPanelShare.class));
    }

    @Test
    @DisplayName("越权分享 → 403，不写入任何分享记录")
    void shouldRejectShareWhenNotOwner() {
        doThrow(new BusinessException(403, "仅大屏创建者可执行该操作"))
                .when(panelService).assureWriteAccess(100L, "mallory");

        BusinessException e = assertThrows(BusinessException.class,
                () -> shareService.share(shareRequest(100L, 1L), "mallory"));
        assertEquals(403, e.getCode());
        verify(shareMapper, never()).insert(any(BiPanelShare.class));
    }

    @Test
    @DisplayName("缺大屏ID → 400，不触发归属校验")
    void shouldRejectShareWithoutPanelId() {
        BusinessException e = assertThrows(BusinessException.class,
                () -> shareService.share(shareRequest(null, 1L), "op"));
        assertTrue(e.getMessage().contains("驾驶舱ID")); // @AI-GEN:2026-11-11 [MOD] by [GLM] ZR 对齐 ShareServiceImpl 文案改动（大屏ID→驾驶舱ID）
        verifyNoInteractions(panelService);
    }

    @Test
    @DisplayName("属主取消分享 → 反查所属大屏校验写权限后删除")
    void shouldUnshareForOwner() {
        BiPanelShare share = new BiPanelShare();
        share.setId(9L);
        share.setPanelId(100L);
        when(shareMapper.selectById(9L)).thenReturn(share);

        shareService.unshare(9L, "op");

        verify(panelService).assureWriteAccess(100L, "op");
        verify(shareMapper).deleteById(9L);
    }

    @Test
    @DisplayName("越权取消分享 → 403，不执行删除")
    void shouldRejectUnshareWhenNotOwner() {
        BiPanelShare share = new BiPanelShare();
        share.setId(9L);
        share.setPanelId(100L);
        when(shareMapper.selectById(9L)).thenReturn(share);
        doThrow(new BusinessException(403, "仅大屏创建者可执行该操作"))
                .when(panelService).assureWriteAccess(100L, "mallory");

        BusinessException e = assertThrows(BusinessException.class, () -> shareService.unshare(9L, "mallory"));
        assertEquals(403, e.getCode());
        verify(shareMapper, never()).deleteById(anyLong());
    }

    @Test
    @DisplayName("分享记录不存在 → 抛业务异常")
    void shouldThrowWhenShareMissing() {
        when(shareMapper.selectById(99L)).thenReturn(null);

        BusinessException e = assertThrows(BusinessException.class, () -> shareService.unshare(99L, "op"));
        assertTrue(e.getMessage().contains("不存在"));
        verify(shareMapper, never()).deleteById(anyLong());
    }
}
