package com.aidemo.api.kb.chat.controller;

import com.aidemo.api.kb.chat.dto.KbChatRequest;
import com.aidemo.api.kb.chat.service.KbChatService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * 知识库流式 AI 对话接口。
 */
@RestController
@RequestMapping("/api/kb/chat")
@RequiredArgsConstructor
public class KbChatController {

    private final KbChatService kbChatService;

    @PostMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(@Valid @RequestBody KbChatRequest request) {
        return kbChatService.streamChat(request);
    }
}
