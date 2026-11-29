// LIKE 模糊查询通配符预转义公共工具（COD-SQL-04：XML LIKE 显式 ESCAPE 必须与 Service 侧预转义配套成对出现；
// 实现口径与 video-detection-service support/SqlLikeEscape 一致，vqa 为历史同实现保留不动，其余服务统一用本类）
package com.aidemo.common.util;

/**
 * LIKE 模糊查询通配符转义（进入 Mapper 前调用）。
 *
 * <p>Mapper 侧使用 {@code #{}} 预编译参数（SQL 注入不可达），但
 * {@code LIKE CONCAT('%', #{kw}, '%')} 会把用户输入中的 {@code %} / {@code _} 当作通配符：
 * 传入单个 {@code %} 即等价于无条件查全量。本工具把 {@code \}、{@code %}、{@code _}
 * 转义为字面字符；对应的 Mapper 语句必须写 {@code ESCAPE '\\'}（MySQL LIKE 默认转义符为反斜杠，
 * 依赖未开 NO_BACKSLASH_ESCAPES 的 sql_mode）。
 *
 * <p><b>使用约束</b>：仅对用于 LIKE 匹配的模糊字段调用，等值/范围/排序字段禁止转义；
 * 转义只做一次，严禁叠加调用（会把转义符再次转义）。
 */
public final class SqlLikeEscape {

    /** 预留 StringBuilder 增长空间：最坏情况每个字符追加一个转义符 */
    private static final int ESCAPE_GROWTH = 8;

    private SqlLikeEscape() {
    }

    /**
     * @param keyword 原始模糊查询关键字（可为 null）
     * @return 转义后的关键字；入参 null/空串原样返回（交由 Mapper &lt;if&gt; 跳过条件）
     */
    public static String escape(String keyword) {
        if (keyword == null || keyword.isEmpty()) {
            return keyword;
        }
        StringBuilder sb = new StringBuilder(keyword.length() + ESCAPE_GROWTH);
        for (int i = 0; i < keyword.length(); i++) {
            char c = keyword.charAt(i);
            if (c == '\\' || c == '%' || c == '_') {
                sb.append('\\');
            }
            sb.append(c);
        }
        return sb.toString();
    }
}
