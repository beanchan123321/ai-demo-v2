package com.aidemo.api.aigateway.mapper;

import com.aidemo.api.aigateway.entity.AiModelConfig;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

/**
 * 动态模型配置 Mapper。
 */
@Mapper
public interface AiModelConfigMapper {

    @Select("""
            <script>
            SELECT id, tenant_id, logic_code, model_type, provider, base_url,
                   api_key_encrypted, actual_model_name, timeout_ms, is_enabled,
                   is_deleted, created_at, updated_at
            FROM ai_model_config
            WHERE tenant_id = #{tenantId}
              AND is_deleted = 0
            <if test="modelType != null and modelType != ''">
              AND model_type = #{modelType}
            </if>
            <if test="keyword != null and keyword != ''">
              AND (logic_code LIKE CONCAT('%', #{keyword}, '%')
                   OR actual_model_name LIKE CONCAT('%', #{keyword}, '%'))
            </if>
            ORDER BY updated_at DESC, id DESC
            </script>
            """)
    /**
     * 按租户查询模型配置列表，支持类型与关键字过滤。
     *
     * @param tenantId 租户 ID
     * @param modelType 模型类型（可空）
     * @param keyword 关键字（可空）
     * @return 配置列表
     */
    List<AiModelConfig> selectList(@Param("tenantId") Long tenantId,
                                   @Param("modelType") String modelType,
                                   @Param("keyword") String keyword);

    @Select("""
            SELECT id, tenant_id, logic_code, model_type, provider, base_url,
                   api_key_encrypted, actual_model_name, timeout_ms, is_enabled,
                   is_deleted, created_at, updated_at
            FROM ai_model_config
            WHERE id = #{id} AND tenant_id = #{tenantId} AND is_deleted = 0
            """)
    /**
     * 按主键与租户查询未删除的配置。
     *
     * @param id 配置 ID
     * @param tenantId 租户 ID
     * @return 配置实体，不存在返回 null
     */
    AiModelConfig selectById(@Param("id") Long id, @Param("tenantId") Long tenantId);

    @Select("""
            SELECT id, tenant_id, logic_code, model_type, provider, base_url,
                   api_key_encrypted, actual_model_name, timeout_ms, is_enabled,
                   is_deleted, created_at, updated_at
            FROM ai_model_config
            WHERE tenant_id = #{tenantId}
              AND logic_code = #{logicCode}
              AND is_deleted = 0
            LIMIT 1
            """)
    /**
     * 按租户与逻辑编码查询未删除的配置。
     *
     * @param tenantId 租户 ID
     * @param logicCode 逻辑模型编码
     * @return 配置实体，不存在返回 null
     */
    AiModelConfig selectByLogicCode(@Param("tenantId") Long tenantId,
                                    @Param("logicCode") String logicCode);

    @Insert("""
            INSERT INTO ai_model_config (
                id, tenant_id, logic_code, model_type, provider, base_url,
                api_key_encrypted, actual_model_name, timeout_ms, is_enabled, is_deleted
            ) VALUES (
                #{id}, #{tenantId}, #{logicCode}, #{modelType}, #{provider}, #{baseUrl},
                #{apiKeyEncrypted}, #{actualModelName}, #{timeoutMs}, #{isEnabled}, 0
            )
            """)
    /**
     * 新增配置记录。
     *
     * @param entity 配置实体
     * @return 影响行数
     */
    int insert(AiModelConfig entity);

    @Update("""
            UPDATE ai_model_config
            SET logic_code = #{logicCode},
                model_type = #{modelType},
                provider = #{provider},
                base_url = #{baseUrl},
                api_key_encrypted = #{apiKeyEncrypted},
                actual_model_name = #{actualModelName},
                timeout_ms = #{timeoutMs},
                is_enabled = #{isEnabled}
            WHERE id = #{id} AND tenant_id = #{tenantId} AND is_deleted = 0
            """)
    /**
     * 更新配置记录。
     *
     * @param entity 配置实体
     * @return 影响行数
     */
    int update(AiModelConfig entity);

    @Update("""
            UPDATE ai_model_config
            SET is_enabled = #{isEnabled}
            WHERE id = #{id} AND tenant_id = #{tenantId} AND is_deleted = 0
            """)
    /**
     * 更新启用状态。
     *
     * @param id 配置 ID
     * @param tenantId 租户 ID
     * @param isEnabled 启用标志（1/0）
     * @return 影响行数
     */
    int updateEnabled(@Param("id") Long id,
                      @Param("tenantId") Long tenantId,
                      @Param("isEnabled") Integer isEnabled);

    @Update("""
            UPDATE ai_model_config
            SET is_deleted = #{id}
            WHERE id = #{id} AND tenant_id = #{tenantId} AND is_deleted = 0
            """)
    /**
     * 软删除配置。
     *
     * @param id 配置 ID
     * @param tenantId 租户 ID
     * @return 影响行数
     */
    int softDelete(@Param("id") Long id, @Param("tenantId") Long tenantId);
}
