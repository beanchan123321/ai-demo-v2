//@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar 整改：S8688 .now() 显式 TimeZones.CN；S3776 export 拆分加载/表头/数据行；S1192 SYSTEM 事件类型常量化；S1488 methodText 直接返回
package com.aidemo.api.monitor.service.impl;

import com.aidemo.api.monitor.entity.MonitorAlertEvent;
import com.aidemo.api.monitor.mapper.MonitorAlertEventMapper;
import com.aidemo.api.monitor.service.AlertEventService;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.result.PageResult;
import com.aidemo.common.util.TimeZones;
import com.alibaba.excel.EasyExcel;
import com.alibaba.excel.write.style.column.LongestMatchColumnWidthStyleStrategy;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import com.aidemo.common.util.SqlLikeEscape;

/**
 * 告警事件服务实现（需求 5.9 告警管理）
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AlertEventServiceImpl implements AlertEventService {

    private final MonitorAlertEventMapper alertEventMapper;
    //@AI-GEN:2026-10-27 [NEW] by [GLM] CHB（SYSTEM 事件可见性：管理员 ∪ 规则渠道配置的接收人）
    private final com.aidemo.api.monitor.service.SystemAlertVisibilityService systemAlertVisibilityService;

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    /** 分页 COUNT 上限：超过后 total 展示为封顶值，避免告警表大范围 COUNT 拖住分页 */
    private static final int COUNT_CAP = 10000;

    /** 分页参数护栏：深翻页与大 pageSize 都在服务层再夹一次 */
    private static final int MAX_PAGE_NUM = 2000;
    private static final int MAX_PAGE_SIZE = 200;

    /** 系统预置告警类型标识（S1192 常量化；列表/导出/可见性判定共用） */
    private static final String ALERT_TYPE_SYSTEM = "SYSTEM";

    /**
     * 无权查看 SYSTEM 类事件的用户访问时统一处理：
     * 显式按 SYSTEM 过滤的查询直接视为空集；不带类型的查询追加排除条件。
     */
    //@AI-GEN:2026-10-27 [NEW] by [GLM] CHB
    private boolean hideSystem(Long operatorUserId) {
        return !systemAlertVisibilityService.canView(operatorUserId);
    }

    @Override
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR（新增 alertLevel 过滤）
    public PageResult<MonitorAlertEvent> page(Long operatorUserId, String keyword, String alertType, String alertLevel,
                                              Integer siteRead, Integer pageNum, Integer pageSize) {
        int actualPageNum = pageNum != null && pageNum > 0 ? Math.min(pageNum, MAX_PAGE_NUM) : 1;
        int actualPageSize = pageSize != null && pageSize > 0 ? Math.min(pageSize, MAX_PAGE_SIZE) : 10;
        int offset = (actualPageNum - 1) * actualPageSize;

        boolean excludeSystem = false;
        if (hideSystem(operatorUserId)) {
            if (ALERT_TYPE_SYSTEM.equalsIgnoreCase(alertType)) {
                return PageResult.of(List.of(), 0L, actualPageNum, actualPageSize);
            }
            excludeSystem = true;
        }
        //@AI-GEN:2026-11-19 [FIX] by [GLM] CHB COD-SQL-04：LIKE 模糊字段预转义（%/_/反斜杠 按字面匹配，XML 已配 ESCAPE）
        String escKeyword = SqlLikeEscape.escape(keyword);
        Integer total = alertEventMapper.selectCount(escKeyword, alertType, alertLevel, siteRead, excludeSystem, COUNT_CAP);
        List<MonitorAlertEvent> list = alertEventMapper.selectPage(escKeyword, alertType, alertLevel, siteRead, excludeSystem, offset, actualPageSize);
        return PageResult.of(list, (long) total, actualPageNum, actualPageSize);
    }

    @Override
    //@AI-GEN:2026-11-15 [FIX] by [GLM] CHB（P1读鉴权：detail 曾是唯一不传操作人的读路径，SYSTEM 事件可被任意持有菜单权限者按 id 枚举，COD-AUTH）
    public MonitorAlertEvent getById(Long operatorUserId, Long id) {
        MonitorAlertEvent event = alertEventMapper.selectById(id);
        if (event == null) {
            throw new BusinessException("告警事件不存在");
        }
        if (hideSystem(operatorUserId) && ALERT_TYPE_SYSTEM.equals(event.getAlertType())) {
            throw new BusinessException("系统预置告警仅规则配置的接收人或管理员可查看");
        }
        return event;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    //@AI-GEN:2026-10-27 [MOD] by [GLM] CHB（SYSTEM 事件仅管理员可删）
    public void delete(Long operatorUserId, Long id) {
        guardSystemEventOp(operatorUserId, id, "删除");
        int rows = alertEventMapper.delete(id);
        if (rows == 0) {
            throw new BusinessException("删除失败，记录可能已被删除");
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    //@AI-GEN:2026-10-27 [MOD] by [GLM] CHB（SYSTEM 事件仅管理员可删）
    public void batchDelete(Long operatorUserId, List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            throw new BusinessException("请先勾选要删除的告警记录");
        }
        if (hideSystem(operatorUserId)) {
            ids.forEach(id -> guardSystemEventOp(operatorUserId, id, "删除"));
        }
        alertEventMapper.batchDelete(ids);
    }

    @Override
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR（新增 alertLevel 过滤）
    //@AI-GEN:2026-10-27 [MOD] by [GLM] CHB（非管理员导出不含 SYSTEM 事件）
    //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S3776：导出拆分事件加载/表头/数据行私有方法（查询分支与列口径不变）
    public void export(Long operatorUserId, List<Long> ids, String keyword, String alertType, String alertLevel, Integer siteRead,
                       HttpServletResponse response) {
        boolean excludeSystem = false;
        if (hideSystem(operatorUserId)) {
            if (ALERT_TYPE_SYSTEM.equalsIgnoreCase(alertType)) {
                ids = List.of();
            }
            excludeSystem = true;
        }
        List<MonitorAlertEvent> events = loadExportEvents(ids, keyword, alertType, alertLevel, siteRead, excludeSystem);
        writeExportWorkbook(response, buildExportRows(events));
    }

    /** 导出事件加载：勾选 ids 走一次 IN 查询（非管理员过滤 SYSTEM），否则按当前过滤条件导出全部 */
    private List<MonitorAlertEvent> loadExportEvents(List<Long> ids, String keyword, String alertType,
                                                     String alertLevel, Integer siteRead, boolean excludeSystem) {
        if (ids != null && !ids.isEmpty()) {
            // //@AI-GEN:2026-11-07 [FIX] by [GLM] CHB 一次 IN 查询替代循环 selectById
            final boolean excludeSystemEvents = excludeSystem;
            return alertEventMapper.selectByIds(ids).stream()
                    .filter(event -> !(excludeSystemEvents && ALERT_TYPE_SYSTEM.equals(event.getAlertType())))
                    .toList();
        }
        // 无勾选时按当前过滤条件导出全部
        //@AI-GEN:2026-11-19 [FIX] by [GLM] CHB COD-SQL-04：LIKE 模糊字段预转义（%/_/反斜杠 按字面匹配，XML 已配 ESCAPE）
        String escKeyword = SqlLikeEscape.escape(keyword);
        Integer total = alertEventMapper.selectCount(escKeyword, alertType, alertLevel, siteRead, excludeSystem, COUNT_CAP);
        int limit = total != null ? Math.max(total, 1) : 1000;
        limit = Math.min(limit, 10000);
        return alertEventMapper.selectPage(escKeyword, alertType, alertLevel, siteRead, excludeSystem, 0, limit);
    }

    /** 写出 xlsx 到响应流（文件名/表头/工作表契约不变） */
    private void writeExportWorkbook(HttpServletResponse response, List<List<Object>> data) {
        try {
            response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
            String filename = URLEncoder.encode("告警管理_" + java.time.LocalDate.now(TimeZones.CN), StandardCharsets.UTF_8);
            response.setHeader("Content-Disposition", "attachment; filename=" + filename + ".xlsx");
            EasyExcel.write(response.getOutputStream())
                    .head(buildExportHead())
                    .sheet("告警管理")
                    .registerWriteHandler(new LongestMatchColumnWidthStyleStrategy())
                    .doWrite(data);
        } catch (IOException e) {
            log.error("[export] 告警导出失败: {}", e.getMessage(), e);
            throw new BusinessException("告警导出失败：" + e.getMessage());
        }
    }

    /** 导出表头（与既有列契约一致） */
    private List<List<String>> buildExportHead() {
        List<List<String>> head = new ArrayList<>();
        head.add(List.of("规则名称"));
        head.add(List.of("类型"));
        head.add(List.of("告警等级")); //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
        head.add(List.of("指标名称"));
        head.add(List.of("触发值"));
        head.add(List.of("运算符"));
        head.add(List.of("阈值"));
        head.add(List.of("告警方式"));
        head.add(List.of("触发时间"));
        head.add(List.of("站内已读"));
        return head;
    }

    /** 导出数据行（列顺序与表头一致） */
    private List<List<Object>> buildExportRows(List<MonitorAlertEvent> events) {
        List<List<Object>> data = new ArrayList<>();
        for (MonitorAlertEvent e : events) {
            data.add(Arrays.asList(
                    nullSafe(e.getRuleName()),
                    ALERT_TYPE_SYSTEM.equals(e.getAlertType()) ? "系统预置告警" : "自定义数据集指标",
                    levelText(e.getAlertLevel()), //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
                    nullSafe(e.getMetricName()),
                    nullSafe(e.getTriggerValue()),
                    nullSafe(e.getOperator()),
                    nullSafe(e.getExpectedValue()),
                    methodText(e.getAlertMethods()),
                    e.getTriggerTime() != null ? e.getTriggerTime().format(TIME_FMT) : "",
                    Integer.valueOf(1).equals(e.getSiteRead()) ? "已读" : "未读"
            ));
        }
        return data;
    }

    @Override
    //@AI-GEN:2026-10-27 [MOD] by [GLM] CHB（非管理员轮询不含 SYSTEM 事件，弹窗不再全站广播）
    public List<MonitorAlertEvent> listUnread(Long operatorUserId, int limit) {
        int actualLimit = limit > 0 ? Math.min(limit, 50) : 20;
        return alertEventMapper.selectUnread(actualLimit, hideSystem(operatorUserId));
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    //@AI-GEN:2026-10-27 [MOD] by [GLM] CHB（SYSTEM 事件仅管理员可标记已读）
    public void markRead(Long operatorUserId, Long id) {
        guardSystemEventOp(operatorUserId, id, "标记已读");
        alertEventMapper.markSiteRead(id);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    //@AI-GEN:2026-10-27 [MOD] by [GLM] CHB（非管理员的"全部已读"不碰 SYSTEM 事件）
    public void markAllRead(Long operatorUserId) {
        alertEventMapper.markAllSiteRead(hideSystem(operatorUserId));
    }

    /**
     * 非管理员操作 SYSTEM 事件的统一拦截
     */
    //@AI-GEN:2026-10-27 [NEW] by [GLM] CHB
    private void guardSystemEventOp(Long operatorUserId, Long id, String action) {
        if (hideSystem(operatorUserId)) {
            MonitorAlertEvent event = alertEventMapper.selectById(id);
            if (event != null && ALERT_TYPE_SYSTEM.equals(event.getAlertType())) {
                throw new BusinessException("系统预置告警仅规则配置的接收人或管理员可" + action);
            }
        }
    }

    private String nullSafe(String value) {
        return value == null ? "" : value;
    }

    /**
     * 告警等级中文文案
     */
    //@AI-GEN:2026-10-14 [NEW] by [GLM] ZR
    private String levelText(String level) {
        if (level == null) return "";
        return switch (level.toUpperCase()) {
            case "HIGH" -> "紧急";
            case "LOW" -> "一般";
            case "MEDIUM" -> "重要";
            default -> level;
        };
    }

    private String methodText(String alertMethods) {
        if (alertMethods == null || alertMethods.isBlank()) {
            return "";
        }
        return alertMethods.replace("SITE_POPUP", "站内弹窗")
                .replace("SITE_GLOBAL", "全局提示")
                .replace("EMAIL", "邮箱")
                .replace("[", "").replace("]", "").replace("\"", "");
    }
}
