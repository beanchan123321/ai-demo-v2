package com.aidemo.api.agent.mapper;

import com.aidemo.api.agent.entity.AiMcpServer;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface AiMcpServerMapper {

    List<AiMcpServer> list(@Param("tenantId") long tenantId, @Param("keyword") String keyword);

    AiMcpServer findById(@Param("tenantId") long tenantId, @Param("id") long id);

    AiMcpServer findByCode(@Param("tenantId") long tenantId, @Param("code") String code);

    int insert(AiMcpServer server);

    int update(AiMcpServer server);

    int updateLastSynced(@Param("tenantId") long tenantId, @Param("id") long id);

    int delete(@Param("tenantId") long tenantId, @Param("id") long id);
}
