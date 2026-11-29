// by [GLM] CHB - Sonar S8688：.now() 显式传入项目统一时区 TimeZones.CN；S1192：formatVersion 复用 KEY_FORMAT_VERSION 常量
package com.aidemo.api.bi.util;
import com.aidemo.api.bi.vo.PanelVO;
import com.aidemo.common.exception.BusinessException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import com.aidemo.common.util.TimeZones;
/**
 * 大屏模板压缩包（.zip）打包与解析工具。
 *
 * <p>包内仅含一个 {@code template.json} 清单文件，字段：
 * formatVersion / name / panelStyle / panelData / snapshot(dataURL) / exportedAt。
 * 导出是设计器样式与布局的独立副本，导入后与大屏不再保持同步。
 */
public final class PanelTemplateZipUtil {
    private static final Logger log = LoggerFactory.getLogger(PanelTemplateZipUtil.class);
    public static final String TEMPLATE_JSON_ENTRY = "template.json";
    private static final int SUPPORTED_FORMAT_VERSION = 1;
    // by [GLM] CHB Sonar S1192：清单键名常量化
    private static final String KEY_FORMAT_VERSION = "formatVersion";
    private static final String KEY_PANEL_STYLE = "panelStyle";
    private static final String KEY_PANEL_DATA = "panelData";
    private static final String KEY_CHARTS = "charts";
    private static final String KEY_SNAPSHOT = "snapshot";
    /** ZIP 导入防御预算（N10）：条目数上限 // by [GLM] CHB */
    private static final int MAX_ENTRIES = 64;
    // by [GLM] CHB Sonar S109：HTTP 状态码与 IO 缓冲区字面量提取常量
    private static final int HTTP_BAD_REQUEST = 400;
    /** 解压流复制缓冲区大小 */
    private static final int IO_BUFFER_SIZE = 8192;

    /** ZIP 导入防御预算（N10）：单条目解压大小上限（template.json 清单） */
    public static final long MAX_ENTRY_BYTES = 10L * 1024 * 1024;
    /** ZIP 导入防御预算（N10）：累计解压总量上限（压缩比/解压炸弹防御） */
    public static final long MAX_TOTAL_BYTES = 50L * 1024 * 1024;
    private PanelTemplateZipUtil() {
    }
    /** 模板包解析结果，仅包含落库 bi_panel_template 所需字段。 */
    /**
    * 处理模板Package。
     *
    * @param name 参数。
    * @param panelStyle 参数。
    * @param panelData 参数。
    * @param charts 参数。
    * @return 结果。
     */
    public record TemplatePackage(String name, String panelStyle, String panelData, String charts, String snapshot) {
    }
    /**
     * 将大屏打包为模板 zip 写入输出流。
     */
    public static void writeZip(PanelVO panel, ObjectMapper mapper, OutputStream out) throws IOException {
        Map<String, Object> manifest = new LinkedHashMap<>();
        manifest.put(KEY_FORMAT_VERSION, SUPPORTED_FORMAT_VERSION);
        manifest.put("name", panel.getName());
        manifest.put(KEY_PANEL_STYLE, panel.getPanelStyle());
        manifest.put(KEY_PANEL_DATA, panel.getPanelData());
        manifest.put(KEY_CHARTS, panel.getCharts());
        manifest.put(KEY_SNAPSHOT, panel.getSnapshot());
        manifest.put("exportedAt", LocalDateTime.now(TimeZones.CN).toString());
        try (ZipOutputStream zip = new ZipOutputStream(out, StandardCharsets.UTF_8)) {
            zip.putNextEntry(new ZipEntry(TEMPLATE_JSON_ENTRY));
            zip.write(mapper.writeValueAsBytes(manifest));
            zip.closeEntry();
        }
    }
    /**
     * 从上传的模板 zip 解析清单，缺失 template.json 或格式不符时抛业务异常。
     * <p>// by [GLM] CHB N10：原实现 zip.readAllBytes() 无上限，
     * 恶意 zip（解压炸弹）可直接打爆堆内存。现改为流式读取并施加预算：
     * 条目数 ≤{@value MAX_ENTRIES}、单条目解压 ≤{@value MAX_ENTRY_BYTES} 字节、
     * 累计解压总量 ≤{@value MAX_TOTAL_BYTES} 字节；超限即抛友好业务异常。
     * 仍保持 template.json 精确匹配与全程不落盘语义。
     */
    // by [GLM] CHB Sonar S3776/S1192：zip 扫描提取为 scanZip，清单键名常量化（预算与校验口径不变）
    /**
    * 对目标数据 执行解析 操作。
     *
    * @param in 参数。
    * @return 结果。
     */
    public static TemplatePackage parse(InputStream in, ObjectMapper mapper) throws IOException {
        String json = scanZip(in);
        if (json == null || json.isBlank()) {
            throw new BusinessException(HTTP_BAD_REQUEST, "模板包缺少 " + TEMPLATE_JSON_ENTRY + "，请确认上传的是驾驶舱模板导出文件");
        }
        JsonNode root;
        try {
            root = mapper.readTree(json);
        } catch (IOException e) {
            throw new BusinessException(HTTP_BAD_REQUEST, "模板清单不是合法的 JSON");
        }
        int version = root.path(KEY_FORMAT_VERSION).asInt(0);
        if (version > SUPPORTED_FORMAT_VERSION) {
            throw new BusinessException(HTTP_BAD_REQUEST, "模板包版本过高（" + version
                    + "），当前支持到 v" + SUPPORTED_FORMAT_VERSION);
        }
        String panelStyle = textFieldOrNull(root, KEY_PANEL_STYLE);
        String panelData = textFieldOrNull(root, KEY_PANEL_DATA);
        if (panelStyle == null || panelStyle.isBlank()) {
            throw new BusinessException(HTTP_BAD_REQUEST, "模板清单缺少 panelStyle，无法导入");
        }
        String name = root.path("name").asText(null);
        String snapshot = textFieldOrNull(root, KEY_SNAPSHOT);
        // charts 为原始 JSON 串透传（数组或 null），保留完整图表配置供使用模板时重建
        JsonNode chartsNode = root.path(KEY_CHARTS);
        String charts;
        if (chartsNode.isMissingNode() || !chartsNode.isArray()) {
            charts = null;
        } else {
            charts = chartsNode.toString();
        }
        return new TemplatePackage(name, panelStyle, panelData, charts, snapshot);
    }
    /** 清单文本字段读取（缺失返回 null） */
    private static String textFieldOrNull(JsonNode root, String key) {
        JsonNode v = root.path(key);
        if (v.isMissingNode()) {
            return null;
        }
        return v.asText(null);
    }
    /**
     * 流式扫描 zip：预算内读出 template.json 内容；非清单条目计费跳过。
     */
    private static String scanZip(InputStream in) throws IOException {
        String json = null;
        long[] totalUncompressed = {0};
        int[] entries = {0};
        try (ZipInputStream zip = new ZipInputStream(in, StandardCharsets.UTF_8)) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (++entries[0] > MAX_ENTRIES) {
                    throw new BusinessException(HTTP_BAD_REQUEST, "模板包含条目过多，疑似非法文件，请重新导出后再上传");
                }
                if (TEMPLATE_JSON_ENTRY.equals(entry.getName())) {
                    json = readManifestEntry(zip, totalUncompressed);
                } else {
                    skipForeignEntry(zip, entry.getName(), totalUncompressed);
                }
                zip.closeEntry();
            }
        }
        return json;
    }
    /** 单条目预算内流式读取清单（不落盘） */
    private static String readManifestEntry(ZipInputStream zip, long[] totalUncompressed) throws IOException {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        byte[] chunk = new byte[IO_BUFFER_SIZE];
        int n;
        while ((n = zip.read(chunk)) != -1) {
            totalUncompressed[0] += n;
            if (buffer.size() + n > MAX_ENTRY_BYTES) {
                throw new BusinessException(HTTP_BAD_REQUEST, "模板清单文件过大（解压后超过 10MB），疑似非法文件");
            }
            if (totalUncompressed[0] > MAX_TOTAL_BYTES) {
                throw new BusinessException(HTTP_BAD_REQUEST, "模板包解压总量超出限制（超过 50MB），疑似非法文件");
            }
            buffer.write(chunk, 0, n);
        }
        return buffer.toString(StandardCharsets.UTF_8);
    }
    /** 非清单条目同样计费：跳过内容但计入累计解压预算，防借冗余条目放大解压量 */
    private static void skipForeignEntry(ZipInputStream zip, String entryName,
            long[] totalUncompressed) throws IOException {
        long skipped = 0;
        byte[] chunk = new byte[IO_BUFFER_SIZE];
        int n;
        while ((n = zip.read(chunk)) != -1) {
            skipped += n;
            totalUncompressed[0] += n;
            if (totalUncompressed[0] > MAX_TOTAL_BYTES) {
                throw new BusinessException(HTTP_BAD_REQUEST, "模板包解压总量超出限制（超过 50MB），疑似非法文件");
            }
        }
        log.debug("[parse] 跳过非清单条目, name={}, uncompressedBytes={}", entryName, skipped);
    }
}
