package com.aidemo.api.kb.ontology.mapper;

import com.aidemo.api.kb.ontology.entity.OntProperty;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

public interface OntPropertyMapper {

    @Insert("""
            INSERT INTO ont_property (id, tenant_id, class_id, code, name, data_type, is_required, created_by, updated_by)
            VALUES (#{id}, #{tenantId}, #{classId}, #{code}, #{name}, #{dataType}, #{isRequired}, #{createdBy}, #{updatedBy})
            """)
    int insert(OntProperty e);

    @Select("SELECT * FROM ont_property WHERE id = #{id} AND tenant_id = #{tenantId} AND deleted = 0")
    OntProperty selectById(@Param("tenantId") long tenantId, @Param("id") long id);

    @Select("SELECT * FROM ont_property WHERE tenant_id = #{tenantId} AND class_id = #{classId} AND deleted = 0 ORDER BY id")
    List<OntProperty> selectByClass(@Param("tenantId") long tenantId, @Param("classId") long classId);

    @Update("""
            UPDATE ont_property SET name = #{name}, data_type = #{dataType}, is_required = #{isRequired}, updated_by = #{updatedBy}
            WHERE id = #{id} AND tenant_id = #{tenantId} AND deleted = 0
            """)
    int update(OntProperty e);

    @Update("""
            UPDATE ont_property SET deleted = id, updated_by = #{userId}
            WHERE id = #{id} AND tenant_id = #{tenantId} AND deleted = 0
            """)
    int softDelete(@Param("tenantId") long tenantId, @Param("id") long id, @Param("userId") long userId);

    @Update("""
            UPDATE ont_property SET deleted = id, updated_by = #{userId}
            WHERE class_id = #{classId} AND tenant_id = #{tenantId} AND deleted = 0
            """)
    int softDeleteByClass(@Param("tenantId") long tenantId, @Param("classId") long classId, @Param("userId") long userId);
}