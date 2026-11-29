package com.aidemo.api.bi.service;
import com.aidemo.api.bi.vo.LinkRequest;
import com.aidemo.api.bi.vo.LinkVO;
import com.aidemo.api.bi.vo.PanelVO;
import java.util.List;
import java.util.Map;
/**
 * LinkService：业务服务接口。
 */
public interface LinkService {
    /**
     * 获取或创建公开链接。
     * // by [GLM] CHB P0-1：公开链接 token 即免登录凭证，铸造前先校验
     * 调用者对大屏的写权限（operatorName：创建者本人或 admin 才允许）。
     */
    LinkVO getOrCreate(Long panelId, LinkRequest request, String userId, String username, Long deptId,
                       List<String> deptIds, String operatorName);
/**
 * 对按大屏ID 执行获取 操作。
 */
    LinkVO getByPanelId(Long panelId);
/**
 * 对按大屏ID 执行删除 操作。
 */
    void deleteByPanelId(Long panelId);
    /**
    * 处理视图按链接ID。
     *
    * @param token 参数。
     */
    PanelVO viewByLinkId(String token, String pwd);
/**
 * 对上下文快照 执行获取 操作。
 */
    Map<String, Object> getContextSnapshot(String token);
}
