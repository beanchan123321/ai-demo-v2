// 系统配置 Service 实现
package com.aidemo.api.admin.service.impl;

import com.aidemo.api.admin.entity.SysConfig;
import com.aidemo.api.admin.mapper.SysConfigMapper;
import com.aidemo.api.admin.service.SysConfigService;
import com.aidemo.common.exception.BusinessException;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.Base64;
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

    /** Logo 配置键（白名单、上传落库与校验三处复用，S1192 收口） */
    private static final String KEY_SYSTEM_LOGO = "system.logo";

    /** 可维护键白名单：与表种子一致，防任意键注入 */
    public static final List<String> ALLOWED_KEYS = List.of(
            "system.name", "system.version", "system.copyright", KEY_SYSTEM_LOGO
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

    /** Logo 原图字节上限（与前端约定一致：≤100KB） */
    private static final int MAX_LOGO_BYTES = 102_400;

    /** PNG 文件头：89 50 4E 47 0D 0A 1A 0A */
    private static final byte[] PNG_MAGIC = {(byte) 0x89, 'P', 'N', 'G', 0x0D, 0x0A, 0x1A, 0x0A};

    /** JPEG 文件头：FF D8 FF */
    private static final byte[] JPEG_MAGIC = {(byte) 0xFF, (byte) 0xD8, (byte) 0xFF};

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
     * 上传 Logo：字节数 + 文件头双重校验后转 data URL 落库。
     *
     * <p>类型判定以 magic bytes 为准，扩展名与 Content-Type 均不作信任依据（客户端可任意伪造）；
     * 日志只记录格式与字节数，不打印文件内容。</p>
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public String uploadLogo(MultipartFile file, Long operatorId) {
        if (file == null || file.isEmpty()) {
            throw new BusinessException(400, "请选择要上传的 Logo 图片");
        }
        if (file.getSize() > MAX_LOGO_BYTES) {
            throw new BusinessException(400, "Logo 图片大小不能超过 100KB");
        }
        byte[] content;
        try {
            content = file.getBytes();
        } catch (IOException e) {
            // 读取失败属客户端上传中断，不打印堆栈与内容
            throw new BusinessException(400, "Logo 图片读取失败，请重新上传");
        }
        if (content.length == 0) {
            throw new BusinessException(400, "请选择要上传的 Logo 图片");
        }
        // getSize() 可被伪造（部分容器/包装实现），以实际读取字节数再校验一次
        if (content.length > MAX_LOGO_BYTES) {
            throw new BusinessException(400, "Logo 图片大小不能超过 100KB");
        }
        String mime = detectImageMime(content);
        if (mime == null) {
            throw new BusinessException(400, "Logo 仅支持 PNG/JPEG/WebP 图片");
        }
        String dataUrl = "data:" + mime + ";base64," + Base64.getEncoder().encodeToString(content);
        if (dataUrl.length() > MAX_LOGO_LENGTH) {
            throw new BusinessException(400, "Logo 图片过大，请上传不超过 100KB 的图片");
        }
        sysConfigMapper.upsert(KEY_SYSTEM_LOGO, dataUrl, 1, operatorId);
        log.info("[SysConfig] 上传系统 Logo, mime={}, bytes={}, operator={}", mime, content.length, operatorId);
        return dataUrl;
    }

    /** 按文件头识别真实图片格式；无法识别返回 null（调用方按类型不符拒绝） */
    private static String detectImageMime(byte[] content) {
        if (startsWith(content, PNG_MAGIC)) {
            return "image/png";
        }
        if (startsWith(content, JPEG_MAGIC)) {
            return "image/jpeg";
        }
        if (isWebP(content)) {
            return "image/webp";
        }
        return null;
    }

    /** WebP 文件头判定：RIFF....WEBP（第 4-7 字节为文件长度，不参与判定；S1541/S1067 收口） */
    private static boolean isWebP(byte[] content) {
        return content.length >= 12
                && content[0] == 'R' && content[1] == 'I' && content[2] == 'F' && content[3] == 'F'
                && content[8] == 'W' && content[9] == 'E' && content[10] == 'B' && content[11] == 'P';
    }

    private static boolean startsWith(byte[] content, byte[] magic) {
        if (content.length < magic.length) {
            return false;
        }
        for (int i = 0; i < magic.length; i++) {
            if (content[i] != magic[i]) {
                return false;
            }
        }
        return true;
    }

    /**
     * 配置值校验：普通文本 ≤500 字符；Logo 允许空（前端回退内置图）、图片 data URI 或 http(s) 地址。
     */
    private static void validateValue(String key, String value) {
        if (KEY_SYSTEM_LOGO.equals(key)) {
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
