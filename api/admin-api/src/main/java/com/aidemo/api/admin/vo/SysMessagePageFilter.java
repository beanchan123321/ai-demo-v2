package com.aidemo.api.admin.vo;

/**
 * 系统消息分页筛选条件（S107 参数打包 //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB）：
 * Controller 组装，Service 透传，Mapper 以单 @Param("f") 引用（XML #{f.xxx}）。
 *
 * @param userId         当前用户（所有查询第一条件）
 * @param readFlag       已读/未读过滤
 * @param msgType        消息类型精确过滤
 * @param refType        关联类型精确过滤（如 TERMINAL_RESTART，取手动重启待确认消息）
 * @param excludeRestart 是否排除终端重启类消息（普通告警弹窗与重启弹窗分窗口）
 * @param unexpired      是否只看未过期消息（手动重启确认时效内）
 */
public record SysMessagePageFilter(Long userId, Integer readFlag, String msgType, String refType,
                                   Boolean excludeRestart, Boolean unexpired) {
}
