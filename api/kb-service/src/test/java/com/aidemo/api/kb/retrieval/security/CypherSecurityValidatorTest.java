package com.aidemo.api.kb.retrieval.security;

import com.aidemo.api.kb.ingestion.config.IngestionProperties;
import com.aidemo.api.kb.retrieval.store.HybridRetrievalStoreClient;
import com.aidemo.common.exception.BusinessException;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class CypherSecurityValidatorTest {

    @Test
    void validatorShouldBlockWriteKeywordsAndExcessiveHopsOrLimit() {
        assertThrows(BusinessException.class, () ->
                CypherSecurityValidator.validateReadOnly("MATCH (n) DELETE n RETURN n LIMIT 10"));
        assertThrows(BusinessException.class, () ->
                CypherSecurityValidator.validateReadOnly("CREATE (n:KbEntity {name: 'x'}) RETURN n LIMIT 1"));
        assertThrows(BusinessException.class, () ->
                CypherSecurityValidator.validateReadOnly("CALL db.labels() YIELD label RETURN label LIMIT 10"));
        assertThrows(BusinessException.class, () ->
                CypherSecurityValidator.validateReadOnly("MATCH (a)-[*1..3]->(b) RETURN a LIMIT 10"));
        assertThrows(BusinessException.class, () ->
                CypherSecurityValidator.validateReadOnly("MATCH (a)-[r]->(b) RETURN a LIMIT 100"));
        assertThrows(BusinessException.class, () ->
                CypherSecurityValidator.validateReadOnly("MATCH (a)-[r]->(b) RETURN a"));

        assertDoesNotThrow(() ->
                CypherSecurityValidator.validateReadOnly(
                        "MATCH (s:KbEntity {tenant_id: $tenantId})-[r:KB_REL]->(t) RETURN s LIMIT 20"));
    }

    @Test
    void hybridStoreShouldRejectMissingTenantContext() {
        HybridRetrievalStoreClient client = new HybridRetrievalStoreClient(new IngestionProperties());
        BusinessException ex = assertThrows(BusinessException.class, () ->
                client.searchWiki(0L, Set.of(), 1L, List.of(), "query", 5));
        assertEquals(401, ex.getCode());
    }
}
