package com.aidemo.api.bi.mapper;

import com.aidemo.api.bi.entity.BiMeetingBoardSetting;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface BiMeetingBoardSettingMapper {
    BiMeetingBoardSetting selectDefault(@Param("settingKey") String settingKey);
    int insert(BiMeetingBoardSetting entity);
    int update(BiMeetingBoardSetting entity);
}
