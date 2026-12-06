package com.aidemo.api.agent.service;

import com.aidemo.api.agent.config.AiAgentProperties;
import com.aidemo.api.agent.entity.AiContentChangeLog;
import com.aidemo.api.agent.entity.AiContentVersion;
import com.aidemo.api.agent.mapper.AiContentVersionMapper;
import com.aidemo.common.id.SnowflakeIdGenerator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DuplicateKeyException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ContentVersionServiceTest {

    private static final long TENANT = 1L;
    private static final String TYPE = ContentVersionService.TYPE_AGENT_PROMPT;
    private static final String CODE = "supervisor";

    @Mock
    private AiContentVersionMapper mapper;

    private ContentVersionService service;

    @BeforeEach
    void setUp() {
        service = new ContentVersionService(mapper, new SnowflakeIdGenerator(1, 1),
                new AgentErrorMessages(new AiAgentProperties()), new AiAgentProperties());
    }

    @Test
    void publishedBodyShouldCacheUntilExplicitEviction() {
        when(mapper.findPublished(TENANT, TYPE, CODE)).thenReturn(row(1, "PUBLISHED", "old"));

        assertEquals("old", service.publishedBody(TENANT, TYPE, CODE).orElseThrow());
        assertEquals("old", service.publishedBody(TENANT, TYPE, CODE).orElseThrow());
        verify(mapper, times(1)).findPublished(TENANT, TYPE, CODE);

        service.evict(TENANT, TYPE, CODE);
        when(mapper.findPublished(TENANT, TYPE, CODE)).thenReturn(row(2, "PUBLISHED", "new"));
        assertEquals("new", service.publishedBody(TENANT, TYPE, CODE).orElseThrow());
        verify(mapper, times(2)).findPublished(TENANT, TYPE, CODE);
    }

    @Test
    void publishShouldBeIdempotentWhenTargetAlreadyPublished() {
        when(mapper.findVersion(TENANT, TYPE, CODE, 1)).thenReturn(row(1, "PUBLISHED", "same"));

        service.publish(TENANT, TYPE, CODE, 1, "repeat", "bean");

        verify(mapper, never()).archivePublished(anyLong(), anyString(), anyString());
        verify(mapper, never()).markPublished(anyLong(), anyLong(), anyString(), any());
        verify(mapper, never()).insertLog(any());
    }

    @Test
    void publishShouldArchivePreviousAndAuditVersionChange() {
        AiContentVersion target = row(2, "DRAFT", "new");
        when(mapper.findVersion(TENANT, TYPE, CODE, 2)).thenReturn(target);
        when(mapper.findPublished(TENANT, TYPE, CODE)).thenReturn(row(1, "PUBLISHED", "old"));

        service.publish(TENANT, TYPE, CODE, 2, "switch", "bean");

        verify(mapper).archivePublished(TENANT, TYPE, CODE);
        verify(mapper).markPublished(TENANT, target.getId(), "bean", null);
        ArgumentCaptor<AiContentChangeLog> log = ArgumentCaptor.forClass(AiContentChangeLog.class);
        verify(mapper).insertLog(log.capture());
        assertEquals("PUBLISH", log.getValue().getAction());
        assertEquals(1, log.getValue().getFromVersion());
        assertEquals(2, log.getValue().getToVersion());
        assertEquals("bean", log.getValue().getOperator());
    }

    @Test
    void publishShouldTreatConcurrentUniqueConflictAsAlreadyEffective() {
        AiContentVersion target = row(2, "DRAFT", "new");
        when(mapper.findVersion(TENANT, TYPE, CODE, 2)).thenReturn(target);
        when(mapper.findPublished(TENANT, TYPE, CODE)).thenReturn(row(1, "PUBLISHED", "old"));
        when(mapper.markPublished(TENANT, target.getId(), "bean", null))
                .thenThrow(new DuplicateKeyException("uk_content_published"));

        service.publish(TENANT, TYPE, CODE, 2, "race", "bean");

        verify(mapper, never()).insertLog(any());
    }

    @Test
    void rollbackShouldRepublishHistoryAndRecordSourceVersion() {
        AiContentVersion target = row(1, "ARCHIVED", "old");
        when(mapper.findVersion(TENANT, TYPE, CODE, 1)).thenReturn(target);
        when(mapper.findPublished(TENANT, TYPE, CODE)).thenReturn(row(3, "PUBLISHED", "newest"));

        service.rollback(TENANT, TYPE, CODE, 1, "bad release", "bean");

        verify(mapper).markPublished(TENANT, target.getId(), "bean", 3);
        ArgumentCaptor<AiContentChangeLog> log = ArgumentCaptor.forClass(AiContentChangeLog.class);
        verify(mapper).insertLog(log.capture());
        assertEquals("ROLLBACK", log.getValue().getAction());
        assertEquals(3, log.getValue().getFromVersion());
        assertEquals(1, log.getValue().getToVersion());
    }

    @Test
    void syncPublishedBodyShouldSkipUnchangedContent() {
        when(mapper.findPublished(TENANT, TYPE, CODE)).thenReturn(row(1, "PUBLISHED", "same"));

        Integer version = service.syncPublishedBody(TENANT, TYPE, CODE, "same", "bean", "save");

        assertEquals(1, version);
        verify(mapper, never()).insert(any());
        verify(mapper, never()).markPublished(anyLong(), anyLong(), anyString(), any());
    }

    @Test
    void syncPublishedBodyShouldCreateDraftAndPublishWhenChanged() {
        AiContentVersion current = row(1, "PUBLISHED", "old");
        AiContentVersion draft = row(2, "DRAFT", "new");
        when(mapper.findPublished(TENANT, TYPE, CODE)).thenReturn(current);
        when(mapper.maxVersion(TENANT, TYPE, CODE)).thenReturn(1);
        when(mapper.findVersion(TENANT, TYPE, CODE, 2)).thenReturn(draft);

        Integer version = service.syncPublishedBody(TENANT, TYPE, CODE, "new", "bean", "save");

        assertEquals(2, version);
        verify(mapper).insert(any(AiContentVersion.class));
        verify(mapper).markPublished(TENANT, draft.getId(), "bean", null);
        verify(mapper, times(2)).insertLog(any(AiContentChangeLog.class));
    }

    @Test
    void resolveShouldFallbackWhenNoPublishedContent() {
        when(mapper.findPublished(TENANT, TYPE, CODE)).thenReturn(null);

        assertEquals("yaml-fallback", service.resolve(TENANT, TYPE, CODE, "yaml-fallback"));
    }

    @Test
    void archivedOrBlankBodyShouldNotBecomeEffective() {
        when(mapper.findPublished(TENANT, TYPE, CODE)).thenReturn(row(1, "PUBLISHED", "  "));

        assertTrue(service.publishedBody(TENANT, TYPE, CODE).isEmpty());
    }

    private AiContentVersion row(int version, String status, String body) {
        AiContentVersion row = new AiContentVersion();
        row.setId(1000L + version);
        row.setTenantId(TENANT);
        row.setContentType(TYPE);
        row.setContentCode(CODE);
        row.setVersion(version);
        row.setStatus(status);
        row.setBody(body);
        return row;
    }
}
