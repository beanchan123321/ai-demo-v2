//@AI-GEN:2026-11-18 [FIX] by [GLM] CHB - Sonar S2184：减法操作数 long 化（Integer.MAX_VALUE - 2L，取值不变）
package com.aidemo.api.bi.util;

import com.aidemo.api.bi.vo.PanelVO;
import com.aidemo.common.exception.BusinessException;
import com.aidemo.common.util.JsonMapperFactory;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * N10：PanelTemplateZipUtil ZIP 导入资源预算回归。
 *
 * <p>原实现 zip.readAllBytes() 无上限，恶意 zip（解压炸弹）可打爆堆内存。
 * 回归点：正常模板包解析成功；单条目解压超 10MB 拒绝；条目数超 64 拒绝；
 * 累计解压超 50MB 拒绝；缺 template.json 拒绝（原有语义保持）。
 */
@DisplayName("PanelTemplateZipUtil - ZIP 导入预算")
class PanelTemplateZipUtilTest {

    private final ObjectMapper mapper = JsonMapperFactory.create();

    /** 写一个最小模板包（仅 template.json），content 由调用方给定 */
    private byte[] zipOf(String entryName, byte[] content) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bos, StandardCharsets.UTF_8)) {
            zip.putNextEntry(new ZipEntry(entryName));
            zip.write(content);
            zip.closeEntry();
        }
        return bos.toByteArray();
    }

    private String manifestJson(int paddingBytes) {
        StringBuilder sb = new StringBuilder();
        sb.append("{\"formatVersion\":1,\"name\":\"模板A\",\"panelStyle\":\"{}\",\"panelData\":\"{}\"");
        if (paddingBytes > 0) {
            sb.append(",\"snapshot\":\"");
            for (int i = 0; i < paddingBytes; i++) {
                sb.append('a');
            }
            sb.append("\"");
        }
        sb.append("}");
        return sb.toString();
    }

    @Nested
    @DisplayName("正常包")
    class HappyPathTests {

        @Test
        @DisplayName("正常 template.json → 解析出名称/样式/布局")
        void shouldParseNormalZip() throws IOException {
            byte[] bytes = zipOf(PanelTemplateZipUtil.TEMPLATE_JSON_ENTRY,
                    manifestJson(0).getBytes(StandardCharsets.UTF_8));

            PanelTemplateZipUtil.TemplatePackage pkg =
                    PanelTemplateZipUtil.parse(new ByteArrayInputStream(bytes), mapper);

            assertNotNull(pkg);
            assertEquals("模板A", pkg.name());
            assertEquals("{}", pkg.panelStyle());
            assertEquals("{}", pkg.panelData());
        }
    }

    @Nested
    @DisplayName("资源预算")
    class BudgetTests {

        @Test
        @DisplayName("单条目解压超过 10MB → 友好业务异常拒绝（解压炸弹打不爆堆）")
        void shouldRejectOversizedEntry() throws IOException {
            // ZipOutputStream 压缩重复字节后物理体积很小，但解压量超过预算即拒绝
            byte[] bytes = zipOf(PanelTemplateZipUtil.TEMPLATE_JSON_ENTRY,
                    manifestJson((int) Math.min(PanelTemplateZipUtil.MAX_ENTRY_BYTES + 1, Integer.MAX_VALUE - 2L)).getBytes(StandardCharsets.UTF_8));

            BusinessException e = assertThrows(BusinessException.class, () ->
                    PanelTemplateZipUtil.parse(new ByteArrayInputStream(bytes), mapper));
            assertTrue(e.getMessage().contains("10MB"), "应提示单条目预算: " + e.getMessage());
        }

        @Test
        @DisplayName("条目数超过 64 → 拒绝")
        void shouldRejectTooManyEntries() throws IOException {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            try (ZipOutputStream zip = new ZipOutputStream(bos, StandardCharsets.UTF_8)) {
                for (int i = 0; i < 65; i++) {
                    zip.putNextEntry(new ZipEntry("noise-" + i + ".txt"));
                    zip.write("x".getBytes(StandardCharsets.UTF_8));
                    zip.closeEntry();
                }
            }
            BusinessException e = assertThrows(BusinessException.class, () ->
                    PanelTemplateZipUtil.parse(new ByteArrayInputStream(bos.toByteArray()), mapper));
            assertTrue(e.getMessage().contains("条目过多"), "应提示条目预算: " + e.getMessage());
        }

        @Test
        @DisplayName("累计解压（含非清单条目）超过 50MB → 拒绝")
        void shouldRejectTotalUncompressedOverBudget() throws IOException {
            // 清单本身很小，但拖带 6 个 10MB 的噪声条目 → 累计解压 60MB 超预算
            byte[] noise = new byte[(int) PanelTemplateZipUtil.MAX_ENTRY_BYTES];
            java.util.Arrays.fill(noise, (byte) 'x');
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            try (ZipOutputStream zip = new ZipOutputStream(bos, StandardCharsets.UTF_8)) {
                zip.putNextEntry(new ZipEntry(PanelTemplateZipUtil.TEMPLATE_JSON_ENTRY));
                zip.write(manifestJson(0).getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
                for (int i = 0; i < 6; i++) {
                    zip.putNextEntry(new ZipEntry("noise-" + i + ".bin"));
                    zip.write(noise);
                    zip.closeEntry();
                }
            }
            BusinessException e = assertThrows(BusinessException.class, () ->
                    PanelTemplateZipUtil.parse(new ByteArrayInputStream(bos.toByteArray()), mapper));
            assertTrue(e.getMessage().contains("50MB"), "应提示累计预算: " + e.getMessage());
        }

        @Test
        @DisplayName("缺 template.json → 保持原有 400 语义")
        void shouldRejectMissingManifest() throws IOException {
            byte[] bytes = zipOf("other.json", "{\"a\":1}".getBytes(StandardCharsets.UTF_8));

            BusinessException e = assertThrows(BusinessException.class, () ->
                    PanelTemplateZipUtil.parse(new ByteArrayInputStream(bytes), mapper));
            assertTrue(e.getMessage().contains("template.json"));
        }

        @Test
        @DisplayName("导出 writeZip → parse 往返一致（导出侧行为不变）")
        void shouldRoundTripWriteAndParse() throws IOException {
            PanelVO panel = new PanelVO();
            panel.setName("驾驶舱");
            panel.setPanelStyle("{}");
            panel.setPanelData("{\"widgets\":1}");
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            PanelTemplateZipUtil.writeZip(panel, mapper, bos);

            try (ZipInputStream check = new ZipInputStream(new ByteArrayInputStream(bos.toByteArray()), StandardCharsets.UTF_8)) {
                assertEquals(PanelTemplateZipUtil.TEMPLATE_JSON_ENTRY, check.getNextEntry().getName());
            }

            PanelTemplateZipUtil.TemplatePackage pkg =
                    PanelTemplateZipUtil.parse(new ByteArrayInputStream(bos.toByteArray()), mapper);
            assertEquals("驾驶舱", pkg.name());
            assertEquals("{\"widgets\":1}", pkg.panelData());
        }
    }
}
