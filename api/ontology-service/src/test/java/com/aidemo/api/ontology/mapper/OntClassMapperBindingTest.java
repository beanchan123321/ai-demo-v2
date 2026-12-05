package com.aidemo.api.ontology.mapper;

import com.aidemo.api.ontology.entity.OntClass;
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

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * OntClassMapper 审批字段持久化回归：以 getBoundSql 渲染运行时 SQL，确认 approval_status 真正落库。
 *
 * <p>背景：审批门禁把 approval_status 从展示字段变成运行时判定依据，但 update 语句漏列会让
 * 「流转成功」只在内存生效——mock 型服务测试无法发现，本测试直接断言渲染后的 SQL 文本。
 */
class OntClassMapperBindingTest {

    private static Configuration configuration;

    @BeforeAll
    static void parseMapperXml() throws Exception {
        configuration = new Configuration();
        configuration.setMapUnderscoreToCamelCase(true);
        configuration.setEnvironment(new Environment("test", new JdbcTransactionFactory(),
                new UnpooledDataSource("com.mysql.cj.jdbc.Driver", "jdbc:mysql://localhost:3306/none", "none", "none")));
        try (InputStream in = OntClassMapperBindingTest.class.getResourceAsStream("/mapper/OntClassMapper.xml")) {
            assertNotNull(in, "OntClassMapper.xml 未进入测试 classpath");
            new XMLMapperBuilder(in, configuration, "OntClassMapper.xml", configuration.getSqlFragments()).parse();
        }
    }

    private static String boundSql(String statementId, Object parameter) {
        MappedStatement ms = configuration.getMappedStatement(statementId);
        BoundSql boundSql = ms.getBoundSql(parameter);
        return boundSql.getSql().replaceAll("\\s+", " ").trim();
    }

    private static OntClass entity() {
        OntClass entity = new OntClass();
        entity.setId(1L);
        entity.setTenantId(1L);
        entity.setParentId(0L);
        entity.setCode("DwDataset");
        entity.setName("数据集");
        entity.setVersion(1);
        entity.setApprovalStatus("APPROVED");
        entity.setAliasesJson("[]");
        entity.setIsPlatformBase(false);
        entity.setUpdatedBy(1L);
        entity.setCreatedBy(1L);
        return entity;
    }

    @Test
    @DisplayName("update 语句必须持久化 approval_status，否则审批流转只在内存生效")
    void updateShouldPersistApprovalStatus() {
        String sql = boundSql("com.aidemo.api.ontology.mapper.OntClassMapper.update", entity());
        assertTrue(sql.contains("approval_status = ?"), "update 未持久化 approval_status: " + sql);
    }

    @Test
    @DisplayName("insert 语句必须写入 approval_status，新建类初始状态才会落库")
    void insertShouldPersistApprovalStatus() {
        String sql = boundSql("com.aidemo.api.ontology.mapper.OntClassMapper.insert", entity());
        assertTrue(sql.contains("approval_status"), "insert 未写入 approval_status: " + sql);
    }

    @Test
    @DisplayName("selectById 必须读取 approval_status，门禁才有数据来源")
    void selectByIdShouldReadApprovalStatus() {
        String sql = boundSql("com.aidemo.api.ontology.mapper.OntClassMapper.selectById",
                java.util.Map.of("tenantId", 1L, "id", 1L));
        assertTrue(sql.contains("approval_status"), "selectById 未读取 approval_status: " + sql);
    }
}
