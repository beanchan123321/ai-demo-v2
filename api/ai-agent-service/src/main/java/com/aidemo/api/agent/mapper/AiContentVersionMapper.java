package com.aidemo.api.agent.mapper;

import com.aidemo.api.agent.entity.AiContentChangeLog;
import com.aidemo.api.agent.entity.AiContentSummary;
import com.aidemo.api.agent.entity.AiContentVersion;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.util.List;

@Mapper
public interface AiContentVersionMapper {

    AiContentVersion findPublished(@Param("tenantId") long tenantId,
                                   @Param("contentType") String contentType,
                                   @Param("contentCode") String contentCode);

    List<AiContentVersion> listPublishedByType(@Param("tenantId") long tenantId,
                                               @Param("contentType") String contentType);

    List<AiContentVersion> listVersions(@Param("tenantId") long tenantId,
                                        @Param("contentType") String contentType,
                                        @Param("contentCode") String contentCode);

    AiContentVersion findVersion(@Param("tenantId") long tenantId,
                                 @Param("contentType") String contentType,
                                 @Param("contentCode") String contentCode,
                                 @Param("version") int version);

    Integer maxVersion(@Param("tenantId") long tenantId,
                       @Param("contentType") String contentType,
                       @Param("contentCode") String contentCode);

    int insert(AiContentVersion version);

    int archivePublished(@Param("tenantId") long tenantId,
                         @Param("contentType") String contentType,
                         @Param("contentCode") String contentCode);

    int markPublished(@Param("tenantId") long tenantId,
                      @Param("id") long id,
                      @Param("publishedBy") String publishedBy,
                      @Param("rolledBackFrom") Integer rolledBackFrom);

    int archiveById(@Param("tenantId") long tenantId, @Param("id") long id);

    int insertLog(AiContentChangeLog log);

    List<AiContentChangeLog> listLogs(@Param("tenantId") long tenantId,
                                      @Param("contentType") String contentType,
                                      @Param("contentCode") String contentCode,
                                      @Param("limit") int limit);

    List<AiContentSummary> listSummaries(@Param("tenantId") long tenantId,
                                         @Param("contentType") String contentType,
                                         @Param("contentCode") String contentCode,
                                         @Param("limit") int limit);
}
