// @AI-GEN:2026-11-12 [NEW] by [GLM] ZR（系统配置 Service 实现）
package com.aidemo.api.admin.service.impl;

import com.aidemo.api.admin.entity.SysConfig;
import com.aidemo.api.admin.mapper.SysConfigMapper;
import com.aidemo.api.admin.service.SysConfigService;
import com.aidemo.common.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 系统配置服务实现：键值 upsert；公开 Map 供登录前免鉴权读取。
 * 键白名单校验在 Controller 层（防任意键注入），此处只管读写。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SysConfigServiceImpl implements SysConfigService {

    private final SysConfigMapper sysConfigMapper;

    /** 可维护键白名单：与表种子一致，防任意键注入 */
    public static final List<String> ALLOWED_KEYS = List.of(
            "system.name", "system.version", "system.copyright", "system.logo"
    );

    /** 普通文本配置值上限（与 VARCHAR(500) 口径一致） */
    private static final int MAX_TEXT_LENGTH = 500;

    /** Logo 配置值上限（data URI 字符数）：前端限制图片 ≤100KB，base64 后约 136KB */
    private static final int MAX_LOGO_LENGTH = 200_000;

    /** Logo 图片 data URI：仅允许常见光栅格式，避免 svg/html 等可执行内容进入配置 */
    private static final Pattern LOGO_DATA_URI =
            Pattern.compile("^data:image/(?:png|jpeg|jpg|webp|gif);base64,[A-Za-z0-9+/=]+$");

    /** Logo 也允许配置为 http(s) 图片地址（由浏览器加载） */
    private static final Pattern LOGO_URL = Pattern.compile("^https?://[^\\s\"'<>]+$");

    @Override
    public List<SysConfig> listAll() {
        return sysConfigMapper.selectAll();
    }

    @Override
    public Map<String, String> getPublicMap() {
        Map<String, String> map = new HashMap<>();
        for (SysConfig c : sysConfigMapper.selectPublic()) {
            // MEDIUMTEXT 列不允许 DEFAULT ''，历史空值可能是 NULL；统一归一为空串，前端按空值走默认
            map.put(c.getConfigKey(), c.getConfigValue() == null ? "" : c.getConfigValue());
        }
        return map;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void saveAll(Map<String, String> values, Long operatorId) {
        for (Map.Entry<String, String> e : values.entrySet()) {
            String key = e.getKey();
            if (!ALLOWED_KEYS.contains(key)) {
                throw new BusinessException(400, "不支持修改的配置键：" + key);
            }
            String value = e.getValue() == null ? "" : e.getValue();
            validateValue(key, value);
            sysConfigMapper.upsert(key, value, 1, operatorId);
        }
        log.info("[SysConfig] 批量保存系统配置, keys={}, operator={}", values.keySet(), operatorId);
    }

    /**
     * 配置值校验：普通文本 ≤500 字符；Logo 允许空（前端回退内置图）、图片 data URI 或 http(s) 地址。
     */
    private void validateValue(String key, String value) {
        if ("system.logo".equals(key)) {
            if (value.isEmpty()) {
                return;
            }
            if (value.length() > MAX_LOGO_LENGTH) {
                throw new BusinessException(400, "Logo 图片过大，请上传不超过 100KB 的图片");
            }
            if (!LOGO_DATA_URI.matcher(value).matches() && !LOGO_URL.matcher(value).matches()) {
                throw new BusinessException(400, "Logo 仅支持 PNG/JPEG/WebP/GIF 图片或 http(s) 地址");
            }
            return;
        }
        if (value.length() > MAX_TEXT_LENGTH) {
            throw new BusinessException(400, "配置值长度不能超过500个字符：" + key);
        }
    }
}
