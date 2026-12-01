package com.aidemo.api.agent.mapper;

import com.aidemo.api.agent.entity.AiAgent;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface AiAgentMapper {

    List<AiAgent> list(@Param("tenantId") long tenantId,
                       @Param("keyword") String keyword,
                       @Param("roleType") String roleType,
                       @Param("enabled") Boolean enabled);

    AiAgent findById(@Param("tenantId") long tenantId, @Param("id") long id);

    AiAgent findByCode(@Param("tenantId") long tenantId, @Param("code") String code);

    List<AiAgent> listEnabledSpecialists(@Param("tenantId") long tenantId);

    int insert(AiAgent agent);

    int update(AiAgent agent);

    int updateEnabled(@Param("tenantId") long tenantId, @Param("id") long id, @Param("enabled") boolean enabled);

    int softDelete(@Param("tenantId") long tenantId, @Param("id") long id);

    List<Long> listSkillIds(@Param("tenantId") long tenantId, @Param("agentId") long agentId);

    int deleteSkillRels(@Param("tenantId") long tenantId, @Param("agentId") long agentId);

    int insertSkillRel(@Param("id") long id, @Param("tenantId") long tenantId,
                       @Param("agentId") long agentId, @Param("skillId") long skillId);

    List<String> listToolCodes(@Param("tenantId") long tenantId, @Param("agentId") long agentId);

    int deleteToolRels(@Param("tenantId") long tenantId, @Param("agentId") long agentId);

    int insertToolRel(@Param("id") long id, @Param("tenantId") long tenantId,
                      @Param("agentId") long agentId, @Param("toolCode") String toolCode);
}
