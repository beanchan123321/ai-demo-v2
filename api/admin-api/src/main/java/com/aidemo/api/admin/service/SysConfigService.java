// @AI-GEN:2026-11-12 [NEW] by [GLM] ZR（系统配置 Service）
package com.aidemo.api.admin.service;

import com.aidemo.api.admin.entity.SysConfig;

import java.util.List;
import java.util.Map;

/**
 * 系统配置 Service（展示类/定制类键值配置；运行参数类配置归 Nacos，不入此处）
 */
public interface SysConfigService {

    /** 全量配置（管理端） */
    List<SysConfig> listAll();

    /** 公开配置（is_public=1）键值 Map，登录前免鉴权读取 */
    Map<String, String> getPublicMap();

    /** 批量保存（按 key upsert）；operatorId 为操作人（审计 update_by） */
    void saveAll(Map<String, String> values, Long operatorId);
}
