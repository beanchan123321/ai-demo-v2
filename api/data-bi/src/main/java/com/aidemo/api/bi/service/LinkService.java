package com.aidemo.api.bi.service;

import com.aidemo.api.bi.vo.LinkRequest;
import com.aidemo.api.bi.vo.LinkVO;
import com.aidemo.api.bi.vo.PanelVO;

public interface LinkService {

    /**
     * 获取或创建公开链接。
     * //@AI-GEN:2026-11-11 [FIX] by [GLM] CHB P0-1：公开链接 token 即免登录凭证，铸造前先校验
     * 调用者对大屏的写权限（operatorName：创建者本人或 admin 才允许）。
     */
    LinkVO getOrCreate(Long panelId, LinkRequest request, String userId, String username, Long deptId,
                       java.util.List<String> deptIds, String operatorName);

    LinkVO getByPanelId(Long panelId);

    void deleteByPanelId(Long panelId);

    PanelVO viewByLinkId(String token, String pwd);

    java.util.Map<String, Object> getContextSnapshot(String token);
}
