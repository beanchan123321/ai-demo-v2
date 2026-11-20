//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S8688：.now() 显式传入项目统一时区 TimeZones.CN
//@AI-GEN:2026-11-07 [MOD] by [GLM] CHB - 新增 getById；分页 COUNT 有界；导出改 keyset 分批流式写 Excel（不含 TEXT）
//@AI-GEN:2026-11-10 [FIX] by [GLM] CHB 导出单元格公式注入中和(COD-INJ-03渗透XSS类:=+-@TAB/CR前缀前置单引号,与vqa VqaExcelWriter同源)
//@AI-GEN:2026-11-15 [FIX] by [GLM] CHB - saveBatch 返回 insertBatch 受影响行数（ON DUPLICATE KEY UPDATE no-op 时为 0=整批重复消息，供消费端判幂等成功）
package com.aidemo.api.log.service.impl;

import com.alibaba.excel.EasyExcel;
import com.alibaba.excel.ExcelWriter;
import com.alibaba.excel.write.metadata.WriteSheet;
import com.aidemo.api.log.entity.UserOperationLog;
import com.aidemo.api.log.mapper.UserOperationLogMapper;
import com.aidemo.api.log.service.UserOperationLogService;
import com.aidemo.api.log.vo.OperationLogPageQuery;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.result.PageResult;
import com.aidemo.common.util.IdUtil;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import com.aidemo.common.util.TimeZones;
import com.aidemo.common.util.SqlLikeEscape;

/**
 * 用户操作日志 Service 实现类
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class UserOperationLogServiceImpl implements UserOperationLogService {

    private final UserOperationLogMapper userOperationLogMapper;

    /** 单次导出上限：更大范围请用时间条件分批导出 */
    private static final int EXPORT_MAX_ROWS = 10000;

    /** 导出 keyset 每批行数：控制单批内存与单条 SQL 耗时 */
    private static final int EXPORT_BATCH_SIZE = 500;

    /** 分页 COUNT 上限：超过后 total 展示为封顶值，避免深表大范围 COUNT 拖住分页请求 */

    private static final DateTimeFormatter EXPORT_TIME_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    /**
     * Excel/CSV 公式注入中和（COD-INJ-03 渗透 XSS 类）：模块/操作/描述/URI/操作人等均为用户侧
     * 可控文本，首字符为 = + - @ TAB CR 时 WPS/另存 CSV 后打开会被按公式求值，前置单引号强制纯文本。
     * 与 video-detection VqaExcelWriter.neutralizeFormula 同源同口径。
     */
    private static String neutralizeFormula(String value) {
        if (value == null || value.isEmpty()) {
            return value;
        }
        char c = value.charAt(0);
        if (c == '=' || c == '+' || c == '-' || c == '@' || c == '\t' || c == '\r') {
            return "'" + value;
        }
        return value;
    }

    @Override
    public void saveLog(UserOperationLog logRecord) {
        log.debug("保存操作日志, module: {}, operation: {}, operator: {}",
                logRecord.getModule(), logRecord.getOperation(), logRecord.getOperatorName());
        logRecord.setId(IdUtil.nextId());
        logRecord.setCreateTime(LocalDateTime.now(TimeZones.CN));
        userOperationLogMapper.insert(logRecord);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public int saveBatch(List<UserOperationLog> logs) {
        if (logs == null || logs.isEmpty()) {
            return 0;
        }
        LocalDateTime now = LocalDateTime.now(TimeZones.CN);
        for (UserOperationLog logRecord : logs) {
            logRecord.setId(IdUtil.nextId());
            logRecord.setCreateTime(now);
        }
        // ON DUPLICATE KEY UPDATE id=id：message_id 唯一键冲突时 no-op 返回 0 行（而非报错），
        // 受影响行数交给消费端判断"整批重复消息"的幂等成功语义
        int affected = userOperationLogMapper.insertBatch(logs);
        log.debug("批量保存操作日志 {} 条, 实际插入 {} 条", logs.size(), affected);
        return affected;
    }

    /**
     * 导出操作日志 Excel（按查询条件，单次上限 EXPORT_MAX_ROWS 条）
     * 读查询不加 @OperationLog：查日志产生日志会形成自反馈，刷屏审计流水。
     * 实现要点（//@AI-GEN:2026-11-07 [MOD] by [GLM] CHB）：
     * 1) keyset 游标（create_time,id）分批查询，不再大 OFFSET / 一次性 limit 全量；
     * 2) SQL 不取 request_params/error_msg TEXT 大字段，单批仅 500 行；
     * 3) 直接流式写入 response（autoCloseStream=false，避免 EasyExcel 关闭 Servlet 流），
     *    万行导出不再把整个 workbook 驻留堆内。
     */
    @Override
    public void export(OperationLogPageQuery query, HttpServletResponse response) throws IOException {
        List<List<String>> head = new ArrayList<>();
        for (String h : new String[]{"模块", "操作", "描述", "请求方法", "请求URI", "操作人", "耗时(ms)", "状态", "IP", "时间"}) {
            head.add(List.of(h));
        }

        String fileName = URLEncoder.encode(
                "操作日志_" + LocalDateTime.now(TimeZones.CN).format(DateTimeFormatter.ofPattern("yyyyMMddHHmmss")) + ".xlsx",
                StandardCharsets.UTF_8);
        response.setContentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");
        response.setCharacterEncoding("utf-8");
        response.setHeader("Content-Disposition", "attachment;filename*=utf-8''" + fileName);

        //@AI-GEN:2026-11-19 [FIX] by [GLM] CHB COD-SQL-04：LIKE 模糊字段预转义（%/_/反斜杠 按字面匹配，XML 已配 ESCAPE）
        query.setOperatorName(SqlLikeEscape.escape(query.getOperatorName()));
        query.setKeyword(SqlLikeEscape.escape(query.getKeyword()));
        LocalDateTime cursorTime = null;
        Long cursorId = null;
        int exported = 0;
        ExcelWriter writer = EasyExcel.write(response.getOutputStream())
                .head(head)
                .autoCloseStream(Boolean.FALSE)
                .build();
        WriteSheet sheet = EasyExcel.writerSheet("操作日志").build();
        try {
            //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB Sonar S3776/S135：行构建提取为 toExportRow，双 break 改 finished 单出口（语义不变）
            boolean finished = false;
            while (!finished && exported < EXPORT_MAX_ROWS) {
                int batchSize = Math.min(EXPORT_BATCH_SIZE, EXPORT_MAX_ROWS - exported);
                List<UserOperationLog> batch = userOperationLogMapper.selectExportBatch(
                        query, cursorTime, cursorId, batchSize);
                if (batch == null || batch.isEmpty()) {
                    finished = true;
                } else {
                    List<List<Object>> rows = new ArrayList<>(batch.size());
                    for (UserOperationLog r : batch) {
                        rows.add(toExportRow(r));
                    }
                    writer.write(rows, sheet);
                    UserOperationLog last = batch.get(batch.size() - 1);
                    cursorTime = last.getCreateTime();
                    cursorId = last.getId();
                    exported += batch.size();
                    if (batch.size() < batchSize) {
                        finished = true;
                    }
                }
            }
            log.info("[export] 导出操作日志完成, 共 {} 条", exported);
        } catch (Exception e) {
            log.error("[export] 操作日志导出失败, 已写出 {} 条", exported, e);
            throw new BusinessException("操作日志导出失败");
        } finally {
            try {
                writer.finish();
            } catch (Exception e) {
                log.warn("[export] 操作日志 Excel 收尾失败", e);
            }
        }
        response.getOutputStream().flush();
    }

    /**
     * 单行导出列（列顺序 = 表头顺序；公式注入中和 + 状态/时间格式化）。
     * //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB Sonar S3776：自 export 提取，语义不变。
     */
    private List<Object> toExportRow(UserOperationLog r) {
        List<Object> row = new ArrayList<>(10);
        row.add(neutralizeFormula(r.getModule()));
        row.add(neutralizeFormula(r.getOperation()));
        row.add(neutralizeFormula(r.getDescription()));
        row.add(neutralizeFormula(r.getHttpMethod()));
        row.add(neutralizeFormula(r.getRequestUri()));
        row.add(neutralizeFormula(r.getOperatorName()));
        row.add(r.getExecutionTime());
        row.add(r.getStatus() != null && r.getStatus() == 1 ? "成功" : "失败");
        row.add(neutralizeFormula(r.getIp()));
        row.add(r.getCreateTime() != null ? r.getCreateTime().format(EXPORT_TIME_FORMAT) : "");
        return row;
    }

    @Override
    public PageResult<UserOperationLog> page(OperationLogPageQuery query) {
        log.debug("[page] 分页查询用户操作日志, pageNum={}, pageSize={}", query.getPageNum(), query.getPageSize());
        //@AI-GEN:2026-11-19 [FIX] by [GLM] CHB COD-SQL-04：LIKE 模糊字段预转义（%/_/反斜杠 按字面匹配，XML 已配 ESCAPE）
        query.setOperatorName(SqlLikeEscape.escape(query.getOperatorName()));
        query.setKeyword(SqlLikeEscape.escape(query.getKeyword()));
        int offset = (query.getPageNum() - 1) * query.getPageSize();
        List<UserOperationLog> records = userOperationLogMapper.selectPage(query, offset, query.getPageSize());
        Long total = userOperationLogMapper.countByCondition(query);
        log.debug("[page] 查询用户操作日志完成, 共 {} 条", total);
        return PageResult.of(records, total, query.getPageNum(), query.getPageSize());
    }

    /** //@AI-GEN:2026-11-07 [NEW] by [GLM] CHB 详情按 id 取全列 */
    @Override
    public UserOperationLog getById(Long id) {
        UserOperationLog detail = userOperationLogMapper.selectDetailById(id);
        if (detail == null) {
            throw new com.aidemo.common.exception.BusinessException("操作日志不存在");
        }
        return detail;
    }
}
