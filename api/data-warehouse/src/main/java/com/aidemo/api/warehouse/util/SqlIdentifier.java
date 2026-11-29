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
 * <h2>正则差异说明（ADV-152 评审 #3）</h2>
 * <p>本类是动态标识符的<b>权威最外层白名单</b>：调用方入口处的历史正则层
 * （{@code MaterializedTableRefreshService.SAFE_IDENTIFIER} =
 * {@code ^[a-zA-Z_]\w*$}，{@code DatasetServiceImpl.SIMPLE_IDENTIFIER_REGEX} =
 * {@code ^\w+$}）保留作<b>历史兼容层</b>，用于维持既有调用点的先行快速拒绝语义。
 * 三者口径有意不一致，不统一正则：</p>
 * <ul>
 *   <li>历史层禁止首字符为数字且禁止 {@code $}，但无长度上限；本类允许数字开头与
 *       {@code $}，并强制 ≤64 字符。本类是三者的宽松并集，因此经历史层放行的标识符
 *       不会在本类被二次拒绝（长度上限超出 Doris/MySQL 64 字符物理上限的除外），
 *       不破坏既有合法表名。</li>
 *   <li>真正决定执行面的是本类校验：所有拼接点最终必须经
 *       {@link #validateOrThrow}（服务层，映射 BusinessException）或
 *       {@link #validate}（静态配置，IAE 直达调用方）收口。</li>
 *   <li>新增拼接点<b>禁止</b>另立第三套正则：直接复用本类入口；历史层正则
 *       仅限既有调用点继续使用，不作新代码模板。</li>
 * </ul>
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
