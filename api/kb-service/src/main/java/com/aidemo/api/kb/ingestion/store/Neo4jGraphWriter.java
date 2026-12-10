package com.aidemo.api.kb.ingestion.store;

import com.aidemo.api.kb.ingestion.config.IngestionProperties;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.neo4j.driver.AuthTokens;
import org.neo4j.driver.Driver;
import org.neo4j.driver.GraphDatabase;
import org.neo4j.driver.Session;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/**
 * Neo4j 知识图谱写入实现：所有节点和边均挂载 tenant_id、doc_id、chunk_id。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class Neo4jGraphWriter implements GraphStoreWriter {

    // Sonar S1192：重复参数名/字段名提取常量
    private static final String PARAM_TENANT_ID = "tenantId";
    private static final String PARAM_DOC_ID = "docId";
    private static final String PARAM_CHUNK_ID = "chunkId";
    private static final String PARAM_CHUNK_IDS = "chunkIds";
    private static final String PARAM_SOURCE = "source";
    private static final String PARAM_TARGET = "target";

    // S6203：Cypher 文本块提出 lambda 体，避免在复杂表达式中重复构造（语义不变）
    static final String CYPHER_DELETE_REL_BY_DOC = """
            MATCH ()-[r {tenant_id: $tenantId, doc_id: $docId}]-()
            DELETE r
            """;
    static final String CYPHER_DETACH_DOC_FROM_NODES = """
            MATCH (n:KbEntity {tenant_id: $tenantId})
            WHERE $docId IN coalesce(n.doc_ids, []) OR n.doc_id = $docId
            SET n.doc_ids = [d IN coalesce(n.doc_ids, []) WHERE d <> $docId],
                n.doc_id = CASE WHEN n.doc_id = $docId THEN null ELSE n.doc_id END
            """;
    static final String CYPHER_DELETE_ORPHAN_NODES = """
            MATCH (n:KbEntity {tenant_id: $tenantId})
            WHERE NOT (n)--()
              AND size(coalesce(n.doc_ids, [])) = 0
              AND n.doc_id IS NULL
            DELETE n
            """;
    static final String CYPHER_MERGE_NODE = """
            MERGE (n:KbEntity {tenant_id: $tenantId, canonical_name: $name})
            ON CREATE SET n.class_code = $classCode,
                          n.doc_id = $docId,
                          n.doc_ids = [$docId],
                          n.chunk_id = $chunkId,
                          n.chunk_ids = $chunkIds,
                          n.props = $props
            ON MATCH SET n.class_code = $classCode,
                         n.doc_id = $docId,
                         n.doc_ids = CASE WHEN $docId IN coalesce(n.doc_ids, []) THEN coalesce(n.doc_ids, []) ELSE coalesce(n.doc_ids, []) + $docId END,
                         n.chunk_id = $chunkId,
                         n.chunk_ids = $chunkIds
            """;
    private static final String CYPHER_MERGE_EDGE = """
            MATCH (s:KbEntity {tenant_id: $tenantId, canonical_name: $source})
            MATCH (t:KbEntity {tenant_id: $tenantId, canonical_name: $target})
            MERGE (s)-[r:KB_REL {
                tenant_id: $tenantId,
                doc_id: $docId,
                chunk_id: $chunkId,
                relation_code: $relCode
            }]->(t)
            SET r.chunk_ids = $chunkIds
            """;
    private static final String CYPHER_MERGE_REL_FORWARD = """
            MATCH (s:KbEntity {tenant_id: $tenantId, canonical_name: $source})-[r:KB_REL]->(other:KbEntity {tenant_id: $tenantId})
            MATCH (t:KbEntity {tenant_id: $tenantId, canonical_name: $target})
            MERGE (t)-[nr:KB_REL {tenant_id: $tenantId, doc_id: r.doc_id, chunk_id: r.chunk_id, relation_code: r.relation_code}]->(other)
            SET nr.chunk_ids = r.chunk_ids
            DELETE r
            """;
    private static final String CYPHER_MERGE_REL_BACKWARD = """
            MATCH (other:KbEntity {tenant_id: $tenantId})-[r:KB_REL]->(s:KbEntity {tenant_id: $tenantId, canonical_name: $source})
            MATCH (t:KbEntity {tenant_id: $tenantId, canonical_name: $target})
            MERGE (other)-[nr:KB_REL {tenant_id: $tenantId, doc_id: r.doc_id, chunk_id: r.chunk_id, relation_code: r.relation_code}]->(t)
            SET nr.chunk_ids = r.chunk_ids
            DELETE r
            """;
    private static final String CYPHER_DELETE_SOURCE_NODE = """
            MATCH (s:KbEntity {tenant_id: $tenantId, canonical_name: $source})
            DELETE s
            """;
    private static final String CYPHER_DELETE_RELATION = """
            MATCH (s:KbEntity {tenant_id: $tenantId, canonical_name: $source})
                  -[r:KB_REL {tenant_id: $tenantId, relation_code: $relCode}]->
                  (t:KbEntity {tenant_id: $tenantId, canonical_name: $target})
            DELETE r
            """;

    private final IngestionProperties properties;
    private volatile Driver driver;

    @Override
    public void deleteByDoc(long tenantId, long docId) {
        if (!properties.getNeo4j().isEnabled()) {
            return;
        }
        try (Session session = getDriver().session()) {
            session.executeWrite(tx -> {
                tx.run(CYPHER_DELETE_REL_BY_DOC, Map.of(PARAM_TENANT_ID, tenantId, PARAM_DOC_ID, docId));
                tx.run(CYPHER_DETACH_DOC_FROM_NODES, Map.of(PARAM_TENANT_ID, tenantId, PARAM_DOC_ID, docId));
                tx.run(CYPHER_DELETE_ORPHAN_NODES, Map.of(PARAM_TENANT_ID, tenantId));
                return null;
            });
        }
    }

    @Override
    public void writeGraph(List<GraphEntityNode> nodes, List<GraphRelationEdge> edges) {
        if (!properties.getNeo4j().isEnabled()) {
            return;
        }
        if ((nodes == null || nodes.isEmpty()) && (edges == null || edges.isEmpty())) {
            return;
        }
        try (Session session = getDriver().session()) {
            session.executeWrite(tx -> {
                writeNodes(tx, nodes);
                writeEdges(tx, edges);
                return null;
            });
        }
    }

    /** S3776 拆分辅助：单事务内批量 MERGE 实体节点（ON CREATE/ON MATCH 语义不变）。 // by [GLM] CHB */
    private static void writeNodes(org.neo4j.driver.TransactionContext tx, List<GraphEntityNode> nodes) {
        if (nodes == null) {
            return;
        }
        for (GraphEntityNode node : nodes) {
            tx.run(CYPHER_MERGE_NODE, Map.of(
                    PARAM_TENANT_ID, node.tenantId(),
                    "name", node.canonicalName(),
                    "classCode", node.classCode(),
                    PARAM_DOC_ID, node.docId(),
                    PARAM_CHUNK_ID, node.chunkId(),
                    PARAM_CHUNK_IDS, node.chunkIds() != null ? node.chunkIds() : List.of(node.chunkId()),
                    "props", node.properties() != null ? node.properties().toString() : "{}"
            ));
        }
    }

    /** S3776 拆分辅助：单事务内批量 MERGE 关系边。 // by [GLM] CHB */
    private static void writeEdges(org.neo4j.driver.TransactionContext tx, List<GraphRelationEdge> edges) {
        if (edges == null) {
            return;
        }
        for (GraphRelationEdge edge : edges) {
            tx.run(CYPHER_MERGE_EDGE, Map.of(
                    PARAM_TENANT_ID, edge.tenantId(),
                    PARAM_SOURCE, edge.sourceCanonicalName(),
                    PARAM_TARGET, edge.targetCanonicalName(),
                    PARAM_DOC_ID, edge.docId(),
                    PARAM_CHUNK_ID, edge.chunkId(),
                    PARAM_CHUNK_IDS, edge.chunkIds() != null ? edge.chunkIds() : List.of(edge.chunkId()),
                    "relCode", edge.relationCode()
            ));
        }
    }

    @Override
    public void mergeEntities(long tenantId, String sourceCanonicalName, String targetCanonicalName) {
        if (!properties.getNeo4j().isEnabled()) {
            return;
        }
        try (Session session = getDriver().session()) {
            session.executeWrite(tx -> {
                tx.run(CYPHER_MERGE_REL_FORWARD,
                        Map.of(PARAM_TENANT_ID, tenantId, PARAM_SOURCE, sourceCanonicalName, PARAM_TARGET, targetCanonicalName));
                tx.run(CYPHER_MERGE_REL_BACKWARD,
                        Map.of(PARAM_TENANT_ID, tenantId, PARAM_SOURCE, sourceCanonicalName, PARAM_TARGET, targetCanonicalName));
                tx.run(CYPHER_DELETE_SOURCE_NODE,
                        Map.of(PARAM_TENANT_ID, tenantId, PARAM_SOURCE, sourceCanonicalName));
                return null;
            });
        }
    }

    @Override
    public void deleteRelation(long tenantId, String sourceCanonicalName, String relationCode, String targetCanonicalName) {
        if (!properties.getNeo4j().isEnabled()) {
            return;
        }
        try (Session session = getDriver().session()) {
            session.executeWrite(tx -> {
                tx.run(CYPHER_DELETE_RELATION, Map.of(
                        PARAM_TENANT_ID, tenantId,
                        PARAM_SOURCE, sourceCanonicalName,
                        "relCode", relationCode,
                        PARAM_TARGET, targetCanonicalName
                ));
                return null;
            });
        }
    }

    private Driver getDriver() {
        if (driver == null) {
            synchronized (this) {
                if (driver == null) {
                    IngestionProperties.Neo4j cfg = properties.getNeo4j();
                    driver = GraphDatabase.driver(cfg.getUri(),
                            AuthTokens.basic(cfg.getUsername(), cfg.getPassword() != null ? cfg.getPassword() : ""));
                }
            }
        }
        return driver;
    }

    @PreDestroy
    public void close() {
        if (driver != null) {
            driver.close();
        }
    }
}
