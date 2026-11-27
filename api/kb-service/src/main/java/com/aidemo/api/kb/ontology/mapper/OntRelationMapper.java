package com.aidemo.api.kb.ontology.mapper;

import com.aidemo.api.kb.ontology.entity.OntRelation;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

public interface OntRelationMapper {

    @Insert("""
            INSERT INTO ont_relation (id, tenant_id, source_class_id, target_class_id, code, name, created_by, updated_by)
            VALUES (#{id}, #{tenantId}, #{sourceClassId}, #{targetClassId}, #{code}, #{name}, #{createdBy}, #{updatedBy})
            """)
    int insert(OntRelation e);

    @Select("SELECT * FROM ont_relation WHERE id = #{id} AND tenant_id = #{tenantId} AND deleted = 0")
    OntRelation selectById(@Param("tenantId") long tenantId, @Param("id") long id);

    /** classId 为空时返回租户下全部关系，否则返回以该类为源或目标的关系。 */
    @Select("""
            <script>
            SELECT * FROM ont_relation WHERE tenant_id = #{tenantId} AND deleted = 0
            <if test="classId != null"> AND (source_class_id = #{classId} OR target_class_id = #{classId})</if>
            ORDER BY id
            </script>
            """)
    List<OntRelation> selectByClass(@Param("tenantId") long tenantId, @Param("classId") Long classId);

    @Update("""
            UPDATE ont_relation SET target_class_id = #{targetClassId}, code = #{code}, name = #{name}, updated_by = #{updatedBy}
            WHERE id = #{id} AND tenant_id = #{tenantId} AND deleted = 0
            """)
    int update(OntRelation e);

    @Update("""
            UPDATE ont_relation SET deleted = id, updated_by = #{userId}
            WHERE id = #{id} AND tenant_id = #{tenantId} AND deleted = 0
            """)
    int softDelete(@Param("tenantId") long tenantId, @Param("id") long id, @Param("userId") long userId);

    @Select("""
            SELECT COUNT(*) FROM ont_relation
            WHERE tenant_id = #{tenantId} AND deleted = 0 AND (source_class_id = #{classId} OR target_class_id = #{classId})
            """)
    long countByClass(@Param("tenantId") long tenantId, @Param("classId") long classId);
}