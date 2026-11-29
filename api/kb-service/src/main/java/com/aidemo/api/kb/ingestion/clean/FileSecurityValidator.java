package com.aidemo.api.kb.ingestion.clean;

import com.aidemo.common.exception.BusinessException;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Locale;
import java.util.Set;

/**
 * 上传文件安全校验器：大小限制、真实魔数检测与 SHA-256 计算（防伪造后缀）。
 */
@Component
public class FileSecurityValidator {

    public static final long MAX_FILE_BYTES = 20L * 1024 * 1024;
    private static final Set<String> TEXT_TYPES = Set.of("txt", "md", "markdown", "csv", "json");

    public String validateAndHash(String filename, byte[] bytes) {
        if (bytes == null || bytes.length == 0) {
            throw new BusinessException(400, "上传文件不能为空");
        }
        if (bytes.length > MAX_FILE_BYTES) {
            throw new BusinessException(400, "上传文件超过 20MB 限制");
        }
        String ext = extractExt(filename);
        validateMagicNumber(ext, bytes);
        return sha256Hex(bytes);
    }

    public static String sha256Hex(byte[] bytes) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(md.digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 不可用", e);
        }
    }

    public static String sha256Hex(String text) {
        return sha256Hex((text == null ? "" : text).getBytes(StandardCharsets.UTF_8));
    }

    /** PDF 魔数校验（S3776/S1541：自 validateMagicNumber 拆分，语义不变） */
    private void checkPdfMagic(String ext, byte[] bytes) {
        if (!startsWith(bytes, new byte[]{'%', 'P', 'D', 'F', '-'})) {
            throw new BusinessException(400, "文件内容与 .pdf 后缀不匹配（魔数校验失败）");
        }
    }

    /** OOXML/ZIP 魔数校验 */
    private void checkZipMagic(String ext, byte[] bytes) {
        if (!startsWith(bytes, new byte[]{0x50, 0x4B, 0x03, 0x04})) {
            throw new BusinessException(400, "文件内容与 ." + ext + " 后缀不匹配（魔数校验失败）");
        }
    }

    /** OLE2 老版 Office 魔数校验 */
    private void checkOle2Magic(String ext, byte[] bytes) {
        if (!startsWith(bytes, new byte[]{(byte) 0xD0, (byte) 0xCF, 0x11, (byte) 0xE0})) {
            throw new BusinessException(400, "文件内容与 ." + ext + " 后缀不匹配（魔数校验失败）");
        }
    }

    /** 可执行二进制文件头检测（PE/EXE、ELF、Mach-O） */
    private static void rejectExecutableMagic(byte[] bytes) {
        if (startsWith(bytes, new byte[]{0x4D, 0x5A}) // MZ (PE/EXE)
                || startsWith(bytes, new byte[]{0x7F, 'E', 'L', 'F'}) // ELF
                || startsWith(bytes, new byte[]{(byte) 0xCA, (byte) 0xFE, (byte) 0xBA, (byte) 0xBE})) {
            throw new BusinessException(400, "检测到可执行二进制文件头，禁止上传");
        }
    }

    private static final String EXT_PDF = "pdf";
    private static final String EXT_ZIP = "zip";

    private void validateMagicNumber(String ext, byte[] bytes) {
        if (EXT_PDF.equals(ext)) {
            checkPdfMagic(ext, bytes);
            return;
        }
        if ("docx".equals(ext) || "xlsx".equals(ext) || "pptx".equals(ext) || EXT_ZIP.equals(ext)) {
            checkZipMagic(ext, bytes);
            return;
        }
        if ("doc".equals(ext) || "xls".equals(ext) || "ppt".equals(ext)) {
            checkOle2Magic(ext, bytes);
            return;
        }
        if (TEXT_TYPES.contains(ext) || ext.isEmpty()) {
            // 禁止可执行文件 / PE / ELF / 脚本二进制伪装为纯文本
            rejectExecutableMagic(bytes);
            return;
        }
        throw new BusinessException(400, "不支持的文件类型: " + ext);
    }

    private static String extractExt(String filename) {
        if (filename == null) {
            return "";
        }
        int dot = filename.lastIndexOf('.');
        if (dot < 0 || dot == filename.length() - 1) {
            return "";
        }
        return filename.substring(dot + 1).trim().toLowerCase(Locale.ROOT);
    }

    private static boolean startsWith(byte[] data, byte[] prefix) {
        if (data.length < prefix.length) {
            return false;
        }
        for (int i = 0; i < prefix.length; i++) {
            if (data[i] != prefix[i]) {
                return false;
            }
        }
        return true;
    }
}
