package com.aidemo.api.ontology.mapper;

import com.aidemo.api.ontology.entity.OntRelation;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface OntRelationMapper {
    List<OntRelation> selectAll(@Param("tenantId") long tenantId, @Param("classId") Long classId);
    List<OntRelation> selectAllWithBaseline(@Param("tenantId") long tenantId);
    OntRelation selectById(@Param("tenantId") long tenantId, @Param("id") long id);
    int insert(OntRelation entity);
    int update(OntRelation entity);
    int softDelete(@Param("tenantId") long tenantId, @Param("id") long id, @Param("updatedBy") long updatedBy);
    int softDeleteAllByTenant(@Param("tenantId") long tenantId, @Param("updatedBy") long updatedBy);
}
