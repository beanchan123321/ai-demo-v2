//@AI-GEN:2026-10-26 [MOD] by [GLM] CHB
package com.aidemo.api.bi.service;

import java.util.Map;

/**
 * 会议看板服务（BI 模块）
 * <p>看板聚合逻辑归属 BI 模块；数据通过数据仓库（数据集/物化表）获取。</p>
 */
public interface MeetingBoardService {

    /**
     * 月看板：某月的日历聚合数据
     *
     * @param year  年份，如 2026
     * @param month 月份，1-12
     * @param orgId 单位 ID，可选；传入时仅统计该单位的会议
     * @return {year, month, orgs:[{orgId,orgName}], days:[{date, meetingCount, importantCount, meetings:[...]}]}
     *         meetings 为瘦身结构（含 orgNames 参会单位串，不含会场明细 rooms），会场明细走 {@link #dayBoardDetail}
     */
    Map<String, Object> monthBoard(int year, int month, Long orgId, String supportStaffs);

    /**
     * 日看板：某天的时间 × 组织会议室矩阵
     *
     * @param date  日期，格式 yyyy-MM-dd
     * @param orgId 单位 ID，可选；传入时仅展示该单位的会议室列
     * @return {date, timeSlots:[...], orgs:[{orgId,orgName}], columns:[...], matrix:[[...]], meetings:[...]}
     */
    Map<String, Object> dayBoard(String date, Long orgId, String supportStaffs);

    /**
     * 月看板详情弹窗：某天的会议全量明细（含会场/保障员/终端），与月看板使用相同的单位与保障员过滤。
     * <p>月看板响应为控制 SM4 加密体积默认不含会场明细，弹窗按天单独取全量。</p>
     *
     * @param date 日期，格式 yyyy-MM-dd
     * @return {date, meetings:[...]}，meetings 含 rooms 完整明细
     */
    Map<String, Object> dayBoardDetail(String date, Long orgId, String supportStaffs);
}
