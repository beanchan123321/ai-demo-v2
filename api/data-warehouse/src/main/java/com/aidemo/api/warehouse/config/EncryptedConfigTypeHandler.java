package com.aidemo.api.warehouse.config;

import org.apache.ibatis.type.BaseTypeHandler;
import org.apache.ibatis.type.JdbcType;

import java.sql.CallableStatement;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

/**
 * dw_datasource.configuration 的透明加解密。
 *
 * <p>写：落库前把 password / ssh.password / API 认证头等敏感字段加密；
 * 读：查询后解密，业务代码（连接池、连接测试、元数据采集）拿到的始终是明文，
 * 因此不需要在 10 多个调用点各自解密。</p>
 *
 * <p>通过在 mapper XML 中显式引用使用，不注册为全局 TypeHandler，避免影响其他 String 字段。</p>
 */
//@AI-GEN:2026-10-22 [NEW] by [Bolt]
public class EncryptedConfigTypeHandler extends BaseTypeHandler<String> {

    @Override
    public void setNonNullParameter(PreparedStatement ps, int i, String parameter, JdbcType jdbcType)
            throws SQLException {
        ps.setString(i, DatasourceConfigCipher.encrypt(parameter));
    }

    @Override
    public String getNullableResult(ResultSet rs, String columnName) throws SQLException {
        return DatasourceConfigCipher.decrypt(rs.getString(columnName));
    }

    @Override
    public String getNullableResult(ResultSet rs, int columnIndex) throws SQLException {
        return DatasourceConfigCipher.decrypt(rs.getString(columnIndex));
    }

    @Override
    public String getNullableResult(CallableStatement cs, int columnIndex) throws SQLException {
        return DatasourceConfigCipher.decrypt(cs.getString(columnIndex));
    }
}
