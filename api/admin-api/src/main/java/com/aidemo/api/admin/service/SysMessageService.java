//@AI-GEN:2026-10-27 [NEW] by [GLM] CHB
package com.aidemo.api.admin.service;

import com.aidemo.api.admin.entity.SysMessage;
import com.aidemo.common.result.PageResult;

import java.util.List;

/**
 * 系统消息服务接口（每人只能看到自己的消息）
 */
public interface SysMessageService {

    /**
     * 分页查询当前用户消息。
     *
     * @param refType        关联类型精确过滤（如 TERMINAL_RESTART，取手动重启待确认消息）
     * @param excludeRestart 是否排除终端重启类消息（普通告警弹窗与重启弹窗分窗口，避免未读重启消息占满分页）
     * @param unexpired      是否只看未过期消息（手动重启确认时效内）
     */
    PageResult<SysMessage> page(com.aidemo.api.admin.vo.SysMessagePageFilter filter,
                                Integer pageNum, Integer pageSize); //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB S107 参数打包

    /** 当前用户未读数（角标轮询） */
    Integer countUnread(Long userId);

    /** 标记单条已读（仅自己的消息） */
    void markRead(Long userId, Long id);

    /** 当前用户全部标记已读 */
    void markAllRead(Long userId);

    /**
     * 删除当前用户勾选的消息（行内单条删除即 ids 只有一个元素）。
     *
     * <p>只删自己的消息：SQL 强制 user_id 条件；重复 ID 会先去重，实际删除条数由数据库返回。</p>
     *
     * @param userId 当前登录用户（服务端从可信身份解析，不接受前端传入）
     * @param ids    待删除的消息 ID 列表
     * @return 实际删除条数
     */
    int deleteBatch(Long userId, List<Long> ids);

    /**
     * 清空当前用户的全部消息（忽略列表页的状态/类型筛选）。
     *
     * @param userId 当前登录用户
     * @return 实际清空条数
     */
    int clearAll(Long userId);
}
