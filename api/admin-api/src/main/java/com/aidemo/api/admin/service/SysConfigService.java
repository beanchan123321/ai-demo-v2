// 系统配置 Service
package com.aidemo.api.admin.service;

import com.aidemo.api.admin.entity.SysConfig;
import org.springframework.web.multipart.MultipartFile;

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

    /**
     * 上传系统 Logo：校验 PNG/JPEG/WebP（文件头为准）与 ≤100KB，转 data URL 写入 system.logo。
     *
     * @param file       上传文件（multipart 字段 file）
     * @param operatorId 操作人（审计 update_by）
     * @return 落库的 data URL（同时回给前端做即时预览）
     */
    String uploadLogo(MultipartFile file, Long operatorId);
}
