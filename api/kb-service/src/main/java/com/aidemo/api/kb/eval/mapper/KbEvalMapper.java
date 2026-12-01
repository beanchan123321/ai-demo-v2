package com.aidemo.api.kb.eval.mapper;

import com.aidemo.api.kb.eval.entity.KbEvalCase;
import com.aidemo.api.kb.eval.entity.KbEvalRun;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface KbEvalMapper {

    List<KbEvalCase> selectCasesByKb(@Param("tenantId") long tenantId, @Param("kbId") long kbId);

    List<KbEvalCase> selectEnabledCasesByKb(@Param("tenantId") long tenantId, @Param("kbId") long kbId);

    KbEvalCase selectCaseById(@Param("tenantId") long tenantId, @Param("id") long id);

    int insertCase(KbEvalCase item);

    int updateCase(KbEvalCase item);

    int deleteCase(@Param("tenantId") long tenantId, @Param("id") long id);

    int insertRun(KbEvalRun run);

    List<KbEvalRun> selectRunsByKb(@Param("tenantId") long tenantId, @Param("kbId") long kbId);

    KbEvalRun selectRunById(@Param("tenantId") long tenantId, @Param("id") long id);
}
