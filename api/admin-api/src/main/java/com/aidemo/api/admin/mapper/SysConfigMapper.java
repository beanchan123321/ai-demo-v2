// @AI-GEN:2026-11-12 [NEW] by [GLM] ZR（系统配置 Mapper）
package com.aidemo.api.admin.mapper;

import com.aidemo.api.admin.entity.SysConfig;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 系统配置 Mapper（键值模式，config_key 唯一）
 */
@Mapper
public interface SysConfigMapper {

    /** 全量配置（按 key 排序，管理端列表用） */
    List<SysConfig> selectAll();

    /** 公开配置（is_public=1，登录前免鉴权读取） */
    List<SysConfig> selectPublic();

    /** 按 key 精确查单条 */
    SysConfig selectByKey(@Param("configKey") String configKey);

    /** 按 key upsert（存在则更新值/公开标志/操作人，不存在则插入） */
    int upsert(@Param("configKey") String configKey,
               @Param("configValue") String configValue,
               @Param("isPublic") Integer isPublic,
               @Param("updateBy") Long updateBy);
}
