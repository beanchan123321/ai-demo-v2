package com.aidemo.api.agent.mapper;

import com.aidemo.api.agent.entity.AiToolRegistry;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface AiToolRegistryMapper {

    List<AiToolRegistry> list(@Param("targetService") String targetService,
                              @Param("riskLevel") String riskLevel,
                              @Param("enabled") Boolean enabled);

    AiToolRegistry findByCode(@Param("code") String code);

    AiToolRegistry findById(@Param("id") long id);

    List<AiToolRegistry> listByCodes(@Param("codes") List<String> codes);

    int updateEnabled(@Param("id") long id, @Param("enabled") boolean enabled);

    /**
     * 只更新治理元数据（风险等级、权限码），不动端点与启停状态。
     *
     * <p>治理对齐以本体动作为准，端点字段属于注册表自身事实，不能被对齐覆盖。
     */
    int updateGovernanceMetadata(@Param("id") long id,
                                 @Param("riskLevel") String riskLevel,
                                 @Param("requiredPerm") String requiredPerm);

    int insertRestTool(AiToolRegistry tool);

    int updateRestTool(AiToolRegistry tool);

    int upsertMcpTool(AiToolRegistry tool);
}
