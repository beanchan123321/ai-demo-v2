//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S1068/S1192：删除未用注入字段 objectMapper；"default" 提取常量
//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID：含 ID 类参数 orgId 的 GET（month/day/day-detail）翻转为
// POST + JSON body（orgId 可空，body 不传该字段即查全部组织）；/setting 无参数保持 GET（契约豁免）
package com.aidemo.api.bi.controller;

import com.aidemo.api.bi.vo.MeetingBoardDayQuery;
import com.aidemo.api.bi.vo.MeetingBoardMonthQuery;
import com.aidemo.common.annotation.OperationLog;
import com.aidemo.api.bi.service.MeetingBoardService;
import com.aidemo.common.result.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import com.aidemo.api.bi.entity.BiMeetingBoardSetting;
import com.aidemo.api.bi.mapper.BiMeetingBoardSettingMapper;
import com.fasterxml.jackson.core.JsonProcessingException;

/**
 * 会议看板（BI 模块）
 * <p>看板聚合逻辑在 BI 侧；数据通过数据仓库（数据集/物化表）获取。</p>
 */
@Slf4j
@Tag(name = "会议看板")
@RestController
@RequestMapping("/api/bi/meeting-board")
@RequiredArgsConstructor
public class MeetingBoardController {
    //@AI-GEN:2026-11-18 [FIX] by [GLM] CHB Sonar S1192：重复字面量提取常量
    private static final String KEY_DEFAULT_SETTING = "default";


    private final MeetingBoardService meetingBoardService;
    private final BiMeetingBoardSettingMapper settingMapper;

    /** 获取会议看板设置。豁免：无参数（单配置无 ID 类参数），保持 GET（契约豁免清单） //@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID */
    @Operation(summary = "获取会议看板设置")
    @GetMapping("/setting")
    public Result<BiMeetingBoardSetting> setting() {
        return Result.success(settingMapper.selectDefault(KEY_DEFAULT_SETTING));
    }

    @Operation(summary = "保存会议看板设置")
    @OperationLog(module = "会议看板", operation = "保存设置", description = "保存会议看板设置")
    @PostMapping("/setting")
    public Result<Void> saveSetting(@org.springframework.web.bind.annotation.RequestBody BiMeetingBoardSetting setting) {
        setting.setSettingKey(KEY_DEFAULT_SETTING);
        if (setting.getDisplayMode() == null) setting.setDisplayMode("basic");
        if (setting.getResolutionWidth() == null) setting.setResolutionWidth(1920);
        if (setting.getResolutionHeight() == null) setting.setResolutionHeight(1080);
        if (setting.getMonthFieldsJson() == null) setting.setMonthFieldsJson("[\\\"meetingCount\\\",\\\"importantCount\\\"]");
        if (setting.getDayFieldsJson() == null) setting.setDayFieldsJson("[\\\"subject\\\",\\\"important\\\",\\\"supportStaffs\\\"]");
        if (setting.getBasicMonthFieldsJson() == null) setting.setBasicMonthFieldsJson(setting.getMonthFieldsJson());
        if (setting.getBasicDayFieldsJson() == null) setting.setBasicDayFieldsJson(setting.getDayFieldsJson());
        if (setting.getLargeMonthFieldsJson() == null) setting.setLargeMonthFieldsJson("[\\\"importantSubjects\\\",\\\"importantStaffs\\\",\\\"importantRooms\\\",\\\"importantTime\\\"]");
        if (setting.getLargeDayFieldsJson() == null) setting.setLargeDayFieldsJson("[\\\"subject\\\",\\\"important\\\",\\\"supportStaffs\\\",\\\"rooms\\\",\\\"terminals\\\"]");
        if (setting.getAutoHeight() == null) setting.setAutoHeight(Boolean.TRUE);
        if (settingMapper.selectDefault(KEY_DEFAULT_SETTING) == null) {
            setting.setId(com.aidemo.common.util.IdUtil.nextId());
            settingMapper.insert(setting);
        } else {
            settingMapper.update(setting);
        }
        return Result.success(null);
    }

    /**
     * 月看板数据。//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID：GET year+month+orgId+supportStaffs →
     * POST body MeetingBoardMonthQuery（orgId 属 ID 类参数；body 不传该字段即查全部组织，与原可空语义一致）。
     */
    @Operation(summary = "月看板数据")
    @PostMapping("/month")
    public Result<Map<String, Object>> month(@jakarta.validation.Valid @RequestBody MeetingBoardMonthQuery query) {
        log.info("[MeetingBoardController#month] year={}, month={}, orgId={}, supportStaffs={}",
                query.getYear(), query.getMonth(), query.getOrgId(), query.getSupportStaffs());
        return Result.success(meetingBoardService.monthBoard(query.getYear(), query.getMonth(), query.getOrgId(), query.getSupportStaffs()));
    }

    /**
     * 日看板数据。//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID：GET date+orgId+supportStaffs →
     * POST body MeetingBoardDayQuery（orgId 可空：不传即查全部组织）。
     */
    @Operation(summary = "日看板数据")
    @PostMapping("/day")
    public Result<Map<String, Object>> day(@jakarta.validation.Valid @RequestBody MeetingBoardDayQuery query) {
        log.info("[MeetingBoardController#day] date={}, orgId={}, supportStaffs={}",
                query.getDate(), query.getOrgId(), query.getSupportStaffs());
        return Result.success(meetingBoardService.dayBoard(query.getDate(), query.getOrgId(), query.getSupportStaffs()));
    }

    /** 月看板详情弹窗数据（含会场明细）。//@AI-GEN:2026-11-11 [MOD] by [GLM] CHB URL去ID：GET → POST body MeetingBoardDayQuery（与 /day 同 DTO 复用）。 */
    @Operation(summary = "月看板详情弹窗数据（含会场明细）")
    @PostMapping("/day-detail")
    public Result<Map<String, Object>> dayDetail(@jakarta.validation.Valid @RequestBody MeetingBoardDayQuery query) {
        return Result.success(meetingBoardService.dayBoardDetail(query.getDate(), query.getOrgId(), query.getSupportStaffs()));
    }
}
