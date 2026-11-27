package com.aidemo.api.kb.ontology.mapper;

import com.aidemo.api.kb.ontology.entity.OntClass;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

public interface OntClassMapper {

    @Insert("""
            INSERT INTO ont_class (id, tenant_id, parent_id, code, name, version, approval_status, created_by, updated_by)
            VALUES (#{id}, #{tenantId}, #{parentId}, #{code}, #{name}, #{version}, #{approvalStatus}, #{createdBy}, #{updatedBy})
            """)
    int insert(OntClass e);

    @Select("SELECT * FROM ont_class WHERE id = #{id} AND tenant_id = #{tenantId} AND deleted = 0")
    OntClass selectById(@Param("tenantId") long tenantId, @Param("id") long id);

    @Select("SELECT * FROM ont_class WHERE tenant_id = #{tenantId} AND deleted = 0 ORDER BY id")
    List<OntClass> selectAll(@Param("tenantId") long tenantId);

    /** 修改成功版本号 +1；code 创建后不可变。 */
    @Update("""
            UPDATE ont_class SET name = #{name}, parent_id = #{parentId}, version = version + 1, updated_by = #{updatedBy}
            WHERE id = #{id} AND tenant_id = #{tenantId} AND deleted = 0
            """)
    int update(OntClass e);

    @Select("SELECT COUNT(*) FROM ont_class WHERE tenant_id = #{tenantId} AND parent_id = #{id} AND deleted = 0")
    long countChildren(@Param("tenantId") long tenantId, @Param("id") long id);

    @Update("""
            UPDATE ont_class SET deleted = id, updated_by = #{userId}
            WHERE id = #{id} AND tenant_id = #{tenantId} AND deleted = 0
            """)
    int softDelete(@Param("tenantId") long tenantId, @Param("id") long id, @Param("userId") long userId);

    @Select("SELECT approval_status FROM ont_class WHERE id = #{id} AND tenant_id = #{tenantId} AND deleted = 0")
    String selectApprovalStatus(@Param("tenantId") long tenantId, @Param("id") long id);

    @Update("""
            UPDATE ont_class SET approval_status = #{to}, updated_by = #{userId}
            WHERE id = #{id} AND tenant_id = #{tenantId} AND approval_status = #{from} AND deleted = 0
            """)
    int casApprovalStatus(@Param("tenantId") long tenantId, @Param("id") long id,
                          @Param("from") String from, @Param("to") String to, @Param("userId") long userId);
}