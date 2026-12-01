package com.aidemo.api.agent.mapper;

import com.aidemo.api.agent.entity.AiRouteEvalCase;
import com.aidemo.api.agent.entity.AiRouteEvalRun;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface AiRouteEvalMapper {

    List<AiRouteEvalCase> listCases(@Param("tenantId") long tenantId, @Param("enabled") Boolean enabled);

    int insertCase(AiRouteEvalCase item);

    int deleteCase(@Param("tenantId") long tenantId, @Param("id") long id);

    int insertRun(AiRouteEvalRun run);

    List<AiRouteEvalRun> listRuns(@Param("tenantId") long tenantId, @Param("limit") int limit);
}
