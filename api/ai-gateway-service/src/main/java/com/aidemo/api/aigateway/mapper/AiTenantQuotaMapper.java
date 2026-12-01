package com.aidemo.api.aigateway.mapper;

import com.aidemo.api.aigateway.entity.AiTenantQuota;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/**
 * 租户配额 Mapper。
 */
@Mapper
public interface AiTenantQuotaMapper {

    /**
     * 查询租户启用的配额配置。
     *
     * @param tenantId 租户 ID
     * @return 配额配置，不存在返回 null
     */
    @Select("""
            SELECT id, tenant_id, qps_limit, daily_token_limit, is_enabled, created_at, updated_at
            FROM ai_tenant_quota
            WHERE tenant_id = #{tenantId} AND is_enabled = 1
            LIMIT 1
            """)
    AiTenantQuota selectEnabledByTenant(@Param("tenantId") Long tenantId);

    @Select("""
            SELECT id, tenant_id, qps_limit, daily_token_limit, is_enabled, created_at, updated_at
            FROM ai_tenant_quota
            WHERE tenant_id = #{tenantId}
            LIMIT 1
            """)
    AiTenantQuota selectByTenant(@Param("tenantId") Long tenantId);

    @Insert("""
            INSERT INTO ai_tenant_quota (id, tenant_id, qps_limit, daily_token_limit, is_enabled)
            VALUES (#{id}, #{tenantId}, #{qpsLimit}, #{dailyTokenLimit}, #{isEnabled})
            """)
    int insert(AiTenantQuota quota);

    @Update("""
            UPDATE ai_tenant_quota
            SET qps_limit = #{qpsLimit}, daily_token_limit = #{dailyTokenLimit}, is_enabled = #{isEnabled}
            WHERE id = #{id} AND tenant_id = #{tenantId}
            """)
    int updateById(AiTenantQuota quota);
}
