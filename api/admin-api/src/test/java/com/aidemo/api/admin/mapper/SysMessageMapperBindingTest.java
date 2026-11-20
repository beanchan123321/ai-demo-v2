//@AI-GEN:2026-11-19 [NEW] by [GLM] CHB - S107 参数打包回归守护：getBoundSql 渲染级验证 selectPage/selectCount
//的动态 SQL（record @Param("f") OGNL 属性访问 + <if> 条件渲染），不连库；背景：12e765ff 批量打包参数后
//pageFilter 4 处 <if> 第二引用漏 f. 前缀，使用对应筛选即抛 BindingException（mock 型单测无法发现，见 552db7b0 同类 vqa 修复）
package com.aidemo.api.admin.mapper;

import com.aidemo.api.admin.vo.SysMessagePageFilter;
import org.apache.ibatis.binding.MapperMethod;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.apache.ibatis.mapping.BoundSql;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.mapping.MappedStatement;
import org.apache.ibatis.session.Configuration;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * SysMessageMapper 动态 SQL 绑定回归：以运行时同构的 ParamMap 驱动 getBoundSql，
 * 只验证 SQL 文本渲染（OGNL 求值失败会直接抛异常，即本测试要拦的缺陷形态）。
 */
class SysMessageMapperBindingTest {

    private static Configuration configuration;

    @BeforeAll
    static void parseMapperXml() throws Exception {
        configuration = new Configuration();
        configuration.setMapUnderscoreToCamelCase(true);
        configuration.setEnvironment(new Environment("test", new JdbcTransactionFactory(),
                new UnpooledDataSource("com.mysql.cj.jdbc.Driver", "jdbc:mysql://localhost:3306/none", "none", "none")));
        try (InputStream in = SysMessageMapperBindingTest.class.getResourceAsStream("/mapper/SysMessageMapper.xml")) {
            new XMLMapperBuilder(in, configuration, "SysMessageMapper.xml", configuration.getSqlFragments()).parse();
        }
    }

    /** 与 MyBatis 运行时一致的多参数包装形态（ParamMap 对缺失 key 抛 BindingException，与线上行为同构） */
    private static MapperMethod.ParamMap<Object> params(SysMessagePageFilter filter, Integer offset, Integer limit) {
        MapperMethod.ParamMap<Object> params = new MapperMethod.ParamMap<>();
        params.put("f", filter);
        if (offset != null) {
            params.put("offset", offset);
        }
        if (limit != null) {
            params.put("limit", limit);
        }
        return params;
    }

    private static String boundSql(String statementId, Map<String, Object> paramMap) {
        MappedStatement ms = configuration.getMappedStatement(statementId);
        BoundSql boundSql = ms.getBoundSql(paramMap);
        return boundSql.getSql().replaceAll("\\s+", " ").trim();
    }

    @Test
    @DisplayName("record @Param(\"f\") 全筛选：msgType/refType/excludeRestart/unexpired 条件全部渲染（防漏 f. 前缀回归）")
    void allFiltersShouldRender() {
        SysMessagePageFilter f = new SysMessagePageFilter(1L, 0, "ALARM", "TERMINAL_RESTART", true, true);
        String sql = boundSql("com.aidemo.api.admin.mapper.SysMessageMapper.selectPage", params(f, 0, 10));
        assertTrue(sql.contains("msg_type = ?"), "msgType 条件未渲染: " + sql);
        assertTrue(sql.contains("ref_type = ?"), "refType 条件未渲染: " + sql);
        assertTrue(sql.contains("NOT LIKE 'TERMINAL_RESTART%'"), "excludeRestart 条件未渲染: " + sql);
        assertTrue(sql.contains("expire_time IS NOT NULL"), "unexpired 条件未渲染: " + sql);
        assertTrue(sql.contains("read_flag = ?"), "readFlag 条件未渲染: " + sql);
        assertTrue(sql.contains("LIMIT ?, ?"), "分页占位异常: " + sql);
    }

    @Test
    @DisplayName("无可选筛选：不渲染任何可选条件，仅保留 user_id")
    void noOptionalFiltersShouldRenderBareQuery() {
        SysMessagePageFilter f = new SysMessagePageFilter(1L, null, null, null, null, null);
        String sql = boundSql("com.aidemo.api.admin.mapper.SysMessageMapper.selectCount", params(f, null, null));
        assertTrue(sql.contains("user_id = ?"));
        assertFalse(sql.contains("msg_type"), "未筛选却渲染 msg_type: " + sql);
        assertFalse(sql.contains("read_flag"), "未筛选却渲染 read_flag: " + sql);
        assertFalse(sql.contains("expire_time IS NOT NULL"), "未筛选却渲染 unexpired: " + sql);
    }

    @Test
    @DisplayName("空串筛选不渲染条件（f.msgType != '' 分支）")
    void blankStringFilterShouldNotRender() {
        SysMessagePageFilter f = new SysMessagePageFilter(1L, null, "", "", false, false);
        String sql = boundSql("com.aidemo.api.admin.mapper.SysMessageMapper.selectPage", params(f, 0, 10));
        assertFalse(sql.contains("msg_type = ?"), "空串不应渲染 msg_type 条件: " + sql);
        assertFalse(sql.contains("ref_type = ?"), "空串不应渲染 ref_type 条件: " + sql);
        assertFalse(sql.contains("NOT LIKE"), "false 不应渲染 excludeRestart 条件: " + sql);
    }
}
