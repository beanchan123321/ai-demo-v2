//@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
//@AI-GEN:2026-11-29 [FIX] by [GLM] CHB ADV-152 Sonar：S1176 方法 Javadoc 补齐
package com.aidemo.api.monitor.service;

import com.aidemo.api.monitor.entity.MonitorAlertEvent;
import com.aidemo.common.result.PageResult;
import jakarta.servlet.http.HttpServletResponse;

import java.util.List;

/**
 * 告警事件服务接口（需求 5.9 告警管理）
 *
 * <p>【2026-10-27】查询/已读接口带 operatorUserId：SYSTEM 类告警事件（系统预置规则产生，
 * 如日志死信）只对管理员（超级管理员/系统管理员）可见，避免全站广播。</p>
 */
public interface AlertEventService {

    /**
     * 分页查询（keyword 匹配规则名称/指标名称，可按类型、等级、站内已读过滤）
     *
     * @param operatorUserId 操作人用户 ID（用于 SYSTEM 事件可见性判定）
     * @param keyword        规则名称/指标名称模糊关键字（可空）
     * @param alertType      告警类型过滤（可空）
     * @param alertLevel     告警等级过滤（可空）
     * @param siteRead       站内已读状态过滤（可空）
     * @param pageNum        页码
     * @param pageSize       每页条数
     * @return 分页结果
     */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR（新增 alertLevel 过滤）
    //@AI-GEN:2026-10-27 [MOD] by [GLM] CHB（operatorUserId：非管理员过滤 SYSTEM 事件）
    PageResult<MonitorAlertEvent> page(Long operatorUserId, String keyword, String alertType, String alertLevel,
                                       Integer siteRead, Integer pageNum, Integer pageSize);

    /**
     * 根据 ID 获取详情（非管理员查看 SYSTEM 事件被拦截）
     *
     * @param operatorUserId 操作人用户 ID（用于 SYSTEM 事件可见性判定）
     * @param id             事件 ID
     * @return 事件详情
     */
    //@AI-GEN:2026-11-15 [FIX] by [GLM] CHB（P1读鉴权：detail 是唯一未传操作人的读路径，COD-AUTH）
    MonitorAlertEvent getById(Long operatorUserId, Long id);

    /**
     * 逻辑删除单条（SYSTEM 事件仅管理员可删）
     *
     * @param operatorUserId 操作人用户 ID（用于 SYSTEM 事件可见性判定）
     * @param id             事件 ID
     */
    //@AI-GEN:2026-10-27 [MOD] by [GLM] CHB
    void delete(Long operatorUserId, Long id);

    /**
     * 批量逻辑删除（SYSTEM 事件仅管理员可删）
     *
     * @param operatorUserId 操作人用户 ID（用于 SYSTEM 事件可见性判定）
     * @param ids            事件 ID 列表
     */
    //@AI-GEN:2026-10-27 [MOD] by [GLM] CHB
    void batchDelete(Long operatorUserId, List<Long> ids);

    /**
     * 导出 Excel（勾选 ids 时导出选中记录，否则导出当前过滤条件全部）
     *
     * @param operatorUserId 操作人用户 ID（用于 SYSTEM 事件可见性判定）
     * @param ids            勾选导出的事件 ID 列表（可空，为空按过滤条件全量导出）
     * @param keyword        规则名称/指标名称模糊关键字（可空）
     * @param alertType      告警类型过滤（可空）
     * @param alertLevel     告警等级过滤（可空）
     * @param siteRead       站内已读状态过滤（可空）
     * @param response       HTTP 响应（Excel 流写出）
     */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR（新增 alertLevel 过滤）
    //@AI-GEN:2026-10-27 [MOD] by [GLM] CHB（非管理员导出不含 SYSTEM 事件）
    void export(Long operatorUserId, List<Long> ids, String keyword, String alertType, String alertLevel,
                Integer siteRead, HttpServletResponse response);

    /**
     * 查询站内未读事件（轮询；非管理员不含 SYSTEM 事件）
     *
     * @param operatorUserId 操作人用户 ID（用于 SYSTEM 事件可见性判定）
     * @param limit          返回条数上限
     * @return 未读事件列表
     */
    //@AI-GEN:2026-10-27 [MOD] by [GLM] CHB
    List<MonitorAlertEvent> listUnread(Long operatorUserId, int limit);

    /**
     * 标记单条站内已读（SYSTEM 事件仅管理员可操作）
     *
     * @param operatorUserId 操作人用户 ID（用于 SYSTEM 事件可见性判定）
     * @param id             事件 ID
     */
    //@AI-GEN:2026-10-27 [MOD] by [GLM] CHB
    void markRead(Long operatorUserId, Long id);

    /**
     * 全部标记站内已读（非管理员只标记非 SYSTEM 事件）
     *
     * @param operatorUserId 操作人用户 ID（用于 SYSTEM 事件可见性判定）
     */
    //@AI-GEN:2026-10-27 [MOD] by [GLM] CHB
    void markAllRead(Long operatorUserId);
}