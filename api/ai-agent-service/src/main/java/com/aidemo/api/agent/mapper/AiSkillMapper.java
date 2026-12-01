package com.aidemo.api.agent.mapper;

import com.aidemo.api.agent.entity.AiSkill;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface AiSkillMapper {

    List<AiSkill> list(@Param("tenantId") long tenantId,
                       @Param("keyword") String keyword,
                       @Param("status") String status);

    AiSkill findById(@Param("tenantId") long tenantId, @Param("id") long id);

    AiSkill findByCode(@Param("tenantId") long tenantId, @Param("code") String code);

    List<AiSkill> listPublishedByAgent(@Param("tenantId") long tenantId, @Param("agentId") long agentId);

    int insert(AiSkill skill);

    int update(AiSkill skill);

    int publish(@Param("tenantId") long tenantId, @Param("id") long id);

    int softDelete(@Param("tenantId") long tenantId, @Param("id") long id);

    List<String> listToolCodes(@Param("tenantId") long tenantId, @Param("skillId") long skillId);

    int deleteToolRels(@Param("tenantId") long tenantId, @Param("skillId") long skillId);

    int insertToolRel(@Param("id") long id, @Param("tenantId") long tenantId,
                      @Param("skillId") long skillId, @Param("toolCode") String toolCode);
}
