package com.aidemo.api.kb.chat.entity;

import lombok.Getter;
import lombok.Setter;

import java.time.LocalDateTime;

@Getter
@Setter
public class KbChatSession {
    private Long id;
    private Long tenantId;
    private Long kbId;
    private Long userId;
    private String title;
    private Long deleted;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
