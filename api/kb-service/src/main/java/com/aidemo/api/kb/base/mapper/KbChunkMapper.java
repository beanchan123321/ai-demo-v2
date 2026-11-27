package com.aidemo.api.kb.base.mapper;

import com.aidemo.api.kb.base.entity.KbChunk;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

public interface KbChunkMapper {

    @Insert("""
            INSERT INTO kb_chunk (id, tenant_id, doc_id, content, window_content, window_start, window_end, page_no, sync_status, created_by, updated_by)
            VALUES (#{id}, #{tenantId}, #{docId}, #{content}, #{windowContent}, #{windowStart}, #{windowEnd}, #{pageNo}, #{syncStatus}, #{createdBy}, #{updatedBy})
            """)
    int insert(KbChunk e);

    @Select("SELECT * FROM kb_chunk WHERE id = #{id} AND tenant_id = #{tenantId} AND deleted = 0")
    KbChunk selectById(@Param("tenantId") long tenantId, @Param("id") long id);

    @Select("SELECT * FROM kb_chunk WHERE tenant_id = #{tenantId} AND doc_id = #{docId} AND deleted = 0 ORDER BY page_no, id")
    List<KbChunk> selectByDoc(@Param("tenantId") long tenantId, @Param("docId") long docId);

    @Update("""
            UPDATE kb_chunk SET content = #{content}, window_content = #{windowContent}, page_no = #{pageNo}, updated_by = #{updatedBy}
            WHERE id = #{id} AND tenant_id = #{tenantId} AND deleted = 0
            """)
    int update(KbChunk e);

    @Update("""
            UPDATE kb_chunk SET deleted = id, updated_by = #{userId}
            WHERE id = #{id} AND tenant_id = #{tenantId} AND deleted = 0
            """)
    int softDelete(@Param("tenantId") long tenantId, @Param("id") long id, @Param("userId") long userId);

    @Update("""
            UPDATE kb_chunk SET deleted = id, updated_by = #{userId}
            WHERE doc_id = #{docId} AND tenant_id = #{tenantId} AND deleted = 0
            """)
    int softDeleteByDoc(@Param("tenantId") long tenantId, @Param("docId") long docId, @Param("userId") long userId);
}