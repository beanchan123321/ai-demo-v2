package com.aidemo.api.warehouse.config;

import org.apache.ibatis.type.BaseTypeHandler;
import org.apache.ibatis.type.JdbcType;

import java.sql.CallableStatement;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

/**
 * dw_published_api.token 的透明加解密。
 *
 * <p>发布接口的访问令牌等同于该数据集的长期密钥，此前以明文存库。现在写入前加密、
 * 读取时解密，Service 层（令牌校验、页面展示、重置令牌）拿到的始终是明文，
 * 开放接口调用方传入的明文令牌也能与解密后的值正常比对。</p>
 *
 * <p>与数据源配置共用同一把密钥（DATASOURCE_SECRET_KEY），密文同样带 {@code ENCv1:} 前缀，
 * 历史明文读取时原样返回，可平滑迁移。</p>
 *
 * <p>注意：随机 IV 决定了同一明文每次加密结果不同，因此<b>不能</b>用 {@code WHERE token = ?} 查库，
 * 只能在拿到记录后比对（当前业务即按 api_code 查询后比对，不受影响）。</p>
 */
//@AI-GEN:2026-10-22 [NEW] by [Bolt]
public class EncryptedTokenTypeHandler extends BaseTypeHandler<String> {

    @Override
    public void setNonNullParameter(PreparedStatement ps, int i, String parameter, JdbcType jdbcType)
            throws SQLException {
        ps.setString(i, DatasourceConfigCipher.crypto().encrypt(parameter));
    }

    @Override
    public String getNullableResult(ResultSet rs, String columnName) throws SQLException {
        return DatasourceConfigCipher.crypto().decrypt(rs.getString(columnName));
    }

    @Override
    public String getNullableResult(ResultSet rs, int columnIndex) throws SQLException {
        return DatasourceConfigCipher.crypto().decrypt(rs.getString(columnIndex));
    }

    @Override
    public String getNullableResult(CallableStatement cs, int columnIndex) throws SQLException {
        return DatasourceConfigCipher.crypto().decrypt(cs.getString(columnIndex));
    }
}
