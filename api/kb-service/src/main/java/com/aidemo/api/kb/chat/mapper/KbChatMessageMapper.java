package com.aidemo.api.kb.chat.mapper;

import com.aidemo.api.kb.chat.entity.KbChatMessage;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

public interface KbChatMessageMapper {

    @Insert("""
            INSERT INTO kb_chat_message (id, tenant_id, session_id, role, content, citations_json, trace_id, feedback, feedback_note, converted_wiki_id)
            VALUES (#{id}, #{tenantId}, #{sessionId}, #{role}, #{content}, #{citationsJson}, #{traceId},
                    COALESCE(#{feedback}, 'NONE'), #{feedbackNote}, #{convertedWikiId})
            """)
    int insert(KbChatMessage message);

    @Select("SELECT * FROM kb_chat_message WHERE id = #{id} AND tenant_id = #{tenantId}")
    KbChatMessage selectById(@Param("tenantId") long tenantId, @Param("id") long id);

    @Select("""
            SELECT * FROM kb_chat_message
            WHERE tenant_id = #{tenantId} AND session_id = #{sessionId}
            ORDER BY id ASC
            """)
    List<KbChatMessage> selectBySession(@Param("tenantId") long tenantId, @Param("sessionId") long sessionId);

    @Select("""
            SELECT * FROM (
                SELECT * FROM kb_chat_message
                WHERE tenant_id = #{tenantId} AND session_id = #{sessionId}
                ORDER BY id DESC LIMIT #{limit}
            ) t ORDER BY id ASC
            """)
    List<KbChatMessage> selectRecentBySession(@Param("tenantId") long tenantId,
                                              @Param("sessionId") long sessionId,
                                              @Param("limit") int limit);

    @Update("""
            UPDATE kb_chat_message SET feedback = #{feedback}, feedback_note = #{feedbackNote}
            WHERE id = #{id} AND tenant_id = #{tenantId}
            """)
    int updateFeedback(@Param("tenantId") long tenantId,
                       @Param("id") long id,
                       @Param("feedback") String feedback,
                       @Param("feedbackNote") String feedbackNote);

    @Select("""
            SELECT * FROM kb_chat_message
            WHERE tenant_id = #{tenantId} AND feedback = 'DISLIKE'
            ORDER BY id DESC LIMIT #{limit}
            """)
    List<KbChatMessage> selectLowRated(@Param("tenantId") long tenantId, @Param("limit") int limit);

    @Update("""
            UPDATE kb_chat_message SET converted_wiki_id = #{wikiId}
            WHERE id = #{id} AND tenant_id = #{tenantId}
            """)
    int markConvertedToWiki(@Param("tenantId") long tenantId,
                            @Param("id") long id,
                            @Param("wikiId") long wikiId);
}
