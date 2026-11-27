package com.aidemo.api.kb.chat.entity;

import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
public class KbChatMessage {
    private Long id;
    private Long tenantId;
    private Long sessionId;
    private String role;
    private String content;
    private String citationsJson;
    private String traceId;
    private String feedback;
    private String feedbackNote;
    private Long convertedWikiId;
    private LocalDateTime createdAt;
}
