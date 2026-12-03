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

    int insertRestTool(AiToolRegistry tool);

    int updateRestTool(AiToolRegistry tool);

    int upsertMcpTool(AiToolRegistry tool);
}
