// ADV-152 修复单元 B：统一动态 SQL 标识符白名单校验（Sonar S2077 修复基础设施）。
// 动态标识符（表名/列名/分区名）无法用 PreparedStatement 参数化，统一走本类的
// 严格白名单正则 + 长度上限校验；值参数一律保持 #{} 或 PreparedStatement 占位符。
package com.aidemo.api.warehouse.util;

import com.aidemo.common.exception.BusinessException;

import java.util.regex.Pattern;

/**
 * SQL 标识符白名单校验器（ADV-152 / Sonar S2077）。
 * <p>白名单：{@code ^[A-Za-z0-9_$]+$}，长度 1..64（Doris/MySQL 标识符长度上限为 64）。
 * 校验失败抛出 {@link IllegalArgumentException}，调用方负责将异常映射为业务错误。</p>
 */
public final class SqlIdentifier {
    /** 允许字母/数字/下划线/$；Doris 与 MySQL 标识符长度上限 64 字符。 */
    private static final Pattern SAFE = Pattern.compile("^[A-Za-z0-9_$]+$");
    private static final int MAX_LENGTH = 64;

    private SqlIdentifier() {
    }

    /** 校验动态标识符；非法或超长抛 IllegalArgumentException。 */
    public static String validate(String identifier) {
        if (identifier == null
                || identifier.length() > MAX_LENGTH
                || !SAFE.matcher(identifier).matches()) {
            throw new IllegalArgumentException("SQL 标识符非法（仅允许字母/数字/下划线/$，≤64 字符）：" + describe(identifier));
        }
        return identifier;
    }

    /**
     * 异常信息仅回显限长、去控制字符的摘要，防止超长输入撑爆日志或伪造日志行。
     */
    private static String describe(String identifier) {
        if (identifier == null) {
            return "null";
        }
        String printable = identifier.replaceAll("\\p{Cntrl}", "?");
        return printable.length() > 32
                ? printable.substring(0, 32) + "...(共 " + identifier.length() + " 字符)"
                : printable;
    }

    /**
     * 校验动态标识符并统一 IAE→BusinessException 映射，供各服务复用；
     * 消息摘要经 describe 截断，不回显完整原始标识符。
     */
    public static String validateOrThrow(String identifier, String label) {
        try {
            return validate(identifier);
        } catch (IllegalArgumentException e) {
            throw new BusinessException(label + "非法：" + describe(identifier), e);
        }
    }
}
