package com.aidemo.api.kb.base.mapper;

import com.aidemo.api.kb.base.entity.KbCategory;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

public interface KbCategoryMapper {

    @Insert("""
            INSERT INTO kb_category (id, tenant_id, kb_id, parent_id, ancestors, name, sort_order, created_by, updated_by)
            VALUES (#{id}, #{tenantId}, #{kbId}, #{parentId}, #{ancestors}, #{name}, #{sortOrder}, #{createdBy}, #{updatedBy})
            """)
    int insert(KbCategory e);

    @Select("SELECT * FROM kb_category WHERE id = #{id} AND tenant_id = #{tenantId} AND deleted = 0")
    KbCategory selectById(@Param("tenantId") long tenantId, @Param("id") long id);

    @Select("""
            SELECT * FROM kb_category WHERE tenant_id = #{tenantId} AND kb_id = #{kbId} AND deleted = 0
            ORDER BY sort_order, id
            """)
    List<KbCategory> selectByKb(@Param("tenantId") long tenantId, @Param("kbId") long kbId);

    @Update("""
            UPDATE kb_category SET name = #{name}, sort_order = #{sortOrder}, parent_id = #{parentId},
                   ancestors = #{ancestors}, updated_by = #{updatedBy}
            WHERE id = #{id} AND tenant_id = #{tenantId} AND deleted = 0
            """)
    int update(KbCategory e);

    @Update("""
            UPDATE kb_category SET ancestors = #{ancestors}, updated_by = #{userId}
            WHERE id = #{id} AND tenant_id = #{tenantId} AND deleted = 0
            """)
    int updateAncestors(@Param("tenantId") long tenantId, @Param("id") long id,
                        @Param("ancestors") String ancestors, @Param("userId") long userId);

    @Select("SELECT COUNT(*) FROM kb_category WHERE tenant_id = #{tenantId} AND parent_id = #{id} AND deleted = 0")
    long countChildren(@Param("tenantId") long tenantId, @Param("id") long id);

    @Select("SELECT COUNT(*) FROM kb_category WHERE tenant_id = #{tenantId} AND kb_id = #{kbId} AND deleted = 0")
    long countByKb(@Param("tenantId") long tenantId, @Param("kbId") long kbId);

    @Update("""
            UPDATE kb_category SET deleted = id, updated_by = #{userId}
            WHERE id = #{id} AND tenant_id = #{tenantId} AND deleted = 0
            """)
    int softDelete(@Param("tenantId") long tenantId, @Param("id") long id, @Param("userId") long userId);

    @Select("""
            <script>
            SELECT * FROM kb_category
            WHERE tenant_id = #{tenantId} AND deleted = 0
              AND kb_id IN <foreach collection="kbIds" item="kid" open="(" separator="," close=")">#{kid}</foreach>
            ORDER BY sort_order, id
            </script>
            """)
    List<KbCategory> selectByKbIds(@Param("tenantId") long tenantId, @Param("kbIds") List<Long> kbIds);
}