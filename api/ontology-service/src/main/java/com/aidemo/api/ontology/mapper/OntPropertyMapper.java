package com.aidemo.api.ontology.mapper;

import com.aidemo.api.ontology.entity.OntProperty;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface OntPropertyMapper {
    List<OntProperty> selectByClass(@Param("tenantId") long tenantId, @Param("classId") long classId);
    List<OntProperty> selectByClassIds(@Param("classIds") List<Long> classIds);
    List<OntProperty> selectAllByTenant(@Param("tenantId") long tenantId);
    OntProperty selectById(@Param("tenantId") long tenantId, @Param("id") long id);
    int insert(OntProperty entity);
    int update(OntProperty entity);
    int softDelete(@Param("tenantId") long tenantId, @Param("id") long id, @Param("updatedBy") long updatedBy);
    int softDeleteAllByTenant(@Param("tenantId") long tenantId, @Param("updatedBy") long updatedBy);
}
