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
    private static final String FIELD_DOC_ID_NEO = "doc_id";

    private final IngestionProperties properties;
    private volatile Driver driver;

    @Override
    public void deleteByDoc(long tenantId, long docId) {
        if (!properties.getNeo4j().isEnabled()) {
            return;
        }
        try (Session session = getDriver().session()) {
            session.executeWrite(tx -> {
                tx.run("""
                        MATCH ()-[r {tenant_id: $tenantId, doc_id: $docId}]-()
                        DELETE r
                        """, Map.of(PARAM_TENANT_ID, tenantId, PARAM_DOC_ID, docId));
                tx.run("""
                        MATCH (n:KbEntity {tenant_id: $tenantId, doc_id: $docId})
                        WHERE NOT (n)--()
                        DELETE n
                        """, Map.of(PARAM_TENANT_ID, tenantId, PARAM_DOC_ID, docId));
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
                if (nodes != null) {
                    for (GraphEntityNode node : nodes) {
                        tx.run("""
                                MERGE (n:KbEntity {tenant_id: $tenantId, canonical_name: $name})
                                ON CREATE SET n.class_code = $classCode,
                                              n.doc_id = $docId,
                                              n.chunk_id = $chunkId,
                                              n.chunk_ids = $chunkIds,
                                              n.props = $props
                                ON MATCH SET n.class_code = $classCode,
                                             n.doc_id = $docId,
                                             n.chunk_id = $chunkId,
                                             n.chunk_ids = $chunkIds
                                """, Map.of(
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
                if (edges != null) {
                    for (GraphRelationEdge edge : edges) {
                        tx.run("""
                                MATCH (s:KbEntity {tenant_id: $tenantId, canonical_name: $source})
                                MATCH (t:KbEntity {tenant_id: $tenantId, canonical_name: $target})
                                MERGE (s)-[r:KB_REL {
                                    tenant_id: $tenantId,
                                    doc_id: $docId,
                                    chunk_id: $chunkId,
                                    relation_code: $relCode
                                }]->(t)
                                SET r.chunk_ids = $chunkIds
                                """, Map.of(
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
                return null;
            });
        }
    }

    @Override
    public void mergeEntities(long tenantId, String sourceCanonicalName, String targetCanonicalName) {
        if (!properties.getNeo4j().isEnabled()) {
            return;
        }
        try (Session session = getDriver().session()) {
            session.executeWrite(tx -> {
                tx.run("""
                        MATCH (s:KbEntity {tenant_id: $tenantId, canonical_name: $source})-[r:KB_REL]->(other:KbEntity {tenant_id: $tenantId})
                        MATCH (t:KbEntity {tenant_id: $tenantId, canonical_name: $target})
                        MERGE (t)-[nr:KB_REL {tenant_id: $tenantId, doc_id: r.doc_id, chunk_id: r.chunk_id, relation_code: r.relation_code}]->(other)
                        SET nr.chunk_ids = r.chunk_ids
                        DELETE r
                        """, Map.of(PARAM_TENANT_ID, tenantId, PARAM_SOURCE, sourceCanonicalName, PARAM_TARGET, targetCanonicalName));
                tx.run("""
                        MATCH (other:KbEntity {tenant_id: $tenantId})-[r:KB_REL]->(s:KbEntity {tenant_id: $tenantId, canonical_name: $source})
                        MATCH (t:KbEntity {tenant_id: $tenantId, canonical_name: $target})
                        MERGE (other)-[nr:KB_REL {tenant_id: $tenantId, doc_id: r.doc_id, chunk_id: r.chunk_id, relation_code: r.relation_code}]->(t)
                        SET nr.chunk_ids = r.chunk_ids
                        DELETE r
                        """, Map.of(PARAM_TENANT_ID, tenantId, PARAM_SOURCE, sourceCanonicalName, PARAM_TARGET, targetCanonicalName));
                tx.run("""
                        MATCH (s:KbEntity {tenant_id: $tenantId, canonical_name: $source})
                        DELETE s
                        """, Map.of(PARAM_TENANT_ID, tenantId, PARAM_SOURCE, sourceCanonicalName));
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
                tx.run("""
                        MATCH (s:KbEntity {tenant_id: $tenantId, canonical_name: $source})
                              -[r:KB_REL {tenant_id: $tenantId, relation_code: $relCode}]->
                              (t:KbEntity {tenant_id: $tenantId, canonical_name: $target})
                        DELETE r
                        """, Map.of(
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
