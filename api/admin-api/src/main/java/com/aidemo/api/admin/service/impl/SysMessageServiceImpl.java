//@AI-GEN:2026-10-27 [NEW] by [GLM] CHB
package com.aidemo.api.admin.service.impl;

import com.aidemo.api.admin.entity.SysMessage;
import com.aidemo.api.admin.mapper.SysMessageMapper;
import com.aidemo.api.admin.service.SysMessageService;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.result.PageResult;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 系统消息服务实现：所有操作都强制带 userId 条件，天然越权免疫
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SysMessageServiceImpl implements SysMessageService {

    /** 单次删除上限：与前端勾选上限、请求体 @Size 校验保持一致 */
    private static final int MAX_DELETE_BATCH = 200;

    private final SysMessageMapper sysMessageMapper;

    @Override
    public PageResult<SysMessage> page(com.aidemo.api.admin.vo.SysMessagePageFilter filter,
                                       Integer pageNum, Integer pageSize) { //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB S107 参数打包
        int actualPageNum = pageNum != null ? pageNum : 1;
        int actualPageSize = pageSize != null ? pageSize : 10;
        int offset = (actualPageNum - 1) * actualPageSize;
        Integer total = sysMessageMapper.selectCount(filter);
        List<SysMessage> list = sysMessageMapper.selectPage(filter, offset, actualPageSize);
        return PageResult.of(list, total == null ? 0L : total.longValue(), actualPageNum, actualPageSize);
    }

    @Override
    public Integer countUnread(Long userId) {
        Integer count = sysMessageMapper.countUnread(userId);
        return count == null ? 0 : count;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void markRead(Long userId, Long id) {
        SysMessage message = sysMessageMapper.selectByIdAndUser(id, userId);
        if (message == null) {
            throw new BusinessException("消息不存在或不属于当前用户");
        }
        sysMessageMapper.markRead(id, userId);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void markAllRead(Long userId) {
        int rows = sysMessageMapper.markAllRead(userId);
        log.info("[markAllRead] 全部已读完成，userId={}, rows={}", userId, rows);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int deleteBatch(Long userId, List<Long> ids) {
        // 单次上限与前端勾选上限一致，超限直接拒绝，避免超长 IN 列表拖慢数据库
        List<Long> distinctIds = ids == null ? List.of()
                : ids.stream().filter(id -> id != null && id > 0).distinct().toList();
        if (distinctIds.isEmpty()) {
            throw new BusinessException("请选择要删除的消息");
        }
        if (distinctIds.size() > MAX_DELETE_BATCH) {
            throw new BusinessException("单次最多删除 " + MAX_DELETE_BATCH + " 条消息");
        }
        int rows = sysMessageMapper.deleteByIdsAndUser(userId, distinctIds);
        log.info("[deleteBatch] 删除消息完成，userId={}, requested={}, rows={}", userId, distinctIds.size(), rows);
        return rows;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int clearAll(Long userId) {
        int rows = sysMessageMapper.deleteAllByUser(userId);
        log.info("[clearAll] 清空消息完成，userId={}, rows={}", userId, rows);
        return rows;
    }
}
