package com.aidemo.api.kb.chat.mapper;

import com.aidemo.api.kb.chat.entity.KbChatSession;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

public interface KbChatSessionMapper {

    @Insert("""
            INSERT INTO kb_chat_session (id, tenant_id, kb_id, user_id, title)
            VALUES (#{id}, #{tenantId}, #{kbId}, #{userId}, #{title})
            """)
    int insert(KbChatSession session);

    @Select("SELECT * FROM kb_chat_session WHERE id = #{id} AND tenant_id = #{tenantId} AND deleted = 0")
    KbChatSession selectById(@Param("tenantId") long tenantId, @Param("id") long id);

    @Select("""
            SELECT * FROM kb_chat_session
            WHERE tenant_id = #{tenantId} AND user_id = #{userId} AND deleted = 0
            ORDER BY updated_at DESC LIMIT #{limit}
            """)
    List<KbChatSession> selectRecentByUser(@Param("tenantId") long tenantId,
                                           @Param("userId") long userId,
                                           @Param("limit") int limit);

    @Update("UPDATE kb_chat_session SET updated_at = NOW() WHERE id = #{id} AND tenant_id = #{tenantId}")
    int touch(@Param("tenantId") long tenantId, @Param("id") long id);
}
