package com.aidemo.api.ontology.mapper;

import com.aidemo.api.ontology.entity.OntClass;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface OntClassMapper {
    List<OntClass> selectAll(@Param("tenantId") long tenantId);
    List<OntClass> selectAllWithBaseline(@Param("tenantId") long tenantId);
    OntClass selectById(@Param("tenantId") long tenantId, @Param("id") long id);
    List<OntClass> selectByCodeWithBaseline(@Param("tenantId") long tenantId, @Param("code") String code);
    int insert(OntClass entity);
    int update(OntClass entity);
    int softDelete(@Param("tenantId") long tenantId, @Param("id") long id, @Param("updatedBy") long updatedBy);
    int softDeleteAllByTenant(@Param("tenantId") long tenantId, @Param("updatedBy") long updatedBy);
}
