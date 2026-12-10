package com.aidemo.api.kb.retrieval.mapper;

import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * chunk 级实体映射 Mapper（ENTITY_RECALL_MODE：命中 chunk/doc 后回表得到实体主键）。
 */
public interface KbChunkEntityMapper {

    /** chunk 命中行（只读投影，POJO 以保证 MyBatis 别名映射稳定）。 */
    @lombok.Data
    class Row {
        private long chunkId;
        private long docId;
        private String entityId;
        private String idKind;
    }

    @Select("""
            <script>
            SELECT chunk_id AS chunkId, doc_id AS docId, entity_id AS entityId, id_kind AS idKind
            FROM kb_chunk_entity
            WHERE tenant_id = #{tenantId} AND entity_type = #{entityType}
              AND chunk_id IN
              <foreach collection="chunkIds" item="cid" open="(" separator="," close=")">#{cid}</foreach>
            </script>
            """)
    List<Row> selectByChunkIds(@Param("tenantId") long tenantId,
                               @Param("entityType") String entityType,
                               @Param("chunkIds") List<Long> chunkIds);

    @Insert("""
            <script>
            INSERT IGNORE INTO kb_chunk_entity (id, tenant_id, kb_id, doc_id, chunk_id, entity_type, entity_id, id_kind)
            VALUES
            <foreach collection="rows" item="r" separator=",">
              (#{r.id}, #{tenantId}, #{r.kbId}, #{r.docId}, #{r.chunkId}, #{r.entityType}, #{r.entityId}, #{r.idKind})
            </foreach>
            </script>
            """)
    int insertBatch(@Param("tenantId") long tenantId, @Param("rows") List<InsertRow> rows);

    @Delete("DELETE FROM kb_chunk_entity WHERE tenant_id = #{tenantId} AND doc_id = #{docId}")
    int deleteByDoc(@Param("tenantId") long tenantId, @Param("docId") long docId);

    /** 批量写入行。 */
    record InsertRow(long id, long kbId, long docId, long chunkId, String entityType, String entityId, String idKind) {}
}
