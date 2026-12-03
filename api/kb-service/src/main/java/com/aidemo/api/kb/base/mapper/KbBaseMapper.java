package com.aidemo.api.kb.base.mapper;

import com.aidemo.api.kb.base.entity.KbBase;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

/** 所有方法显式带 tenant_id，逻辑删除统一 deleted=0。 */
public interface KbBaseMapper {

    @Insert("""
            INSERT INTO kb_base (id, tenant_id, name, description, acl_roles, acl_dept_ids, acl_user_ids, security_level,
                                 rag_chunk_size, rag_chunk_overlap, rag_top_k, rag_vector_weight, rag_bm25_weight,
                                 rag_rerank_enabled, rag_rerank_threshold, rag_model_logic_code, created_by, updated_by)
            VALUES (#{id}, #{tenantId}, #{name}, #{description}, #{aclRoles}, #{aclDeptIds}, #{aclUserIds},
                    COALESCE(#{securityLevel}, 'NORMAL'),
                    #{ragChunkSize}, #{ragChunkOverlap}, #{ragTopK}, #{ragVectorWeight}, #{ragBm25Weight},
                    #{ragRerankEnabled}, #{ragRerankThreshold}, #{ragModelLogicCode}, #{createdBy}, #{updatedBy})
            """)
    int insert(KbBase e);

    @Select("SELECT * FROM kb_base WHERE id = #{id} AND tenant_id = #{tenantId} AND deleted = 0")
    KbBase selectById(@Param("tenantId") long tenantId, @Param("id") long id);

    @Update("""
            UPDATE kb_base SET name = #{name}, description = #{description}, acl_roles = #{aclRoles},
                   acl_dept_ids = #{aclDeptIds}, acl_user_ids = #{aclUserIds},
                   security_level = COALESCE(#{securityLevel}, security_level),
                   rag_chunk_size = #{ragChunkSize}, rag_chunk_overlap = #{ragChunkOverlap},
                   rag_top_k = #{ragTopK}, rag_vector_weight = #{ragVectorWeight}, rag_bm25_weight = #{ragBm25Weight},
                   rag_rerank_enabled = #{ragRerankEnabled}, rag_rerank_threshold = #{ragRerankThreshold},
                   rag_model_logic_code = #{ragModelLogicCode}, updated_by = #{updatedBy}
            WHERE id = #{id} AND tenant_id = #{tenantId} AND deleted = 0
            """)
    int update(KbBase e);

    @Update("""
            UPDATE kb_base SET deleted = id, updated_by = #{userId}
            WHERE id = #{id} AND tenant_id = #{tenantId} AND deleted = 0
            """)
    int softDelete(@Param("tenantId") long tenantId, @Param("id") long id, @Param("userId") long userId);

    @Select("""
            <script>
            SELECT * FROM kb_base WHERE tenant_id = #{tenantId} AND deleted = 0
            <if test="keyword != null and keyword != ''"> AND name LIKE CONCAT('%', #{keyword}, '%')</if>
            ORDER BY id DESC LIMIT #{offset}, #{size}
            </script>
            """)
    List<KbBase> selectPage(@Param("tenantId") long tenantId, @Param("keyword") String keyword,
                            @Param("offset") int offset, @Param("size") int size);

    @Select("""
            <script>
            SELECT * FROM kb_base WHERE tenant_id = #{tenantId} AND deleted = 0
            <if test="keyword != null and keyword != ''"> AND name LIKE CONCAT('%', #{keyword}, '%')</if>
            ORDER BY id DESC
            </script>
            """)
    List<KbBase> selectAllByTenant(@Param("tenantId") long tenantId, @Param("keyword") String keyword);

    @Select("""
            <script>
            SELECT COUNT(*) FROM kb_base WHERE tenant_id = #{tenantId} AND deleted = 0
            <if test="keyword != null and keyword != ''"> AND name LIKE CONCAT('%', #{keyword}, '%')</if>
            </script>
            """)
    long count(@Param("tenantId") long tenantId, @Param("keyword") String keyword);
}