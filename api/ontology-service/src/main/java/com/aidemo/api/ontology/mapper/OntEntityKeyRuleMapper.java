package com.aidemo.api.ontology.mapper;

import com.aidemo.api.ontology.entity.OntEntityKeyRule;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

@Mapper
public interface OntEntityKeyRuleMapper {

    OntEntityKeyRule findByClass(@Param("tenantId") long tenantId, @Param("classId") long classId);

    int insert(OntEntityKeyRule item);

    int update(OntEntityKeyRule item);
}
