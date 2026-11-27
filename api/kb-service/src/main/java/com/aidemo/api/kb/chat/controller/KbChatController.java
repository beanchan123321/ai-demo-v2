package com.aidemo.api.kb.chat.controller;

import com.aidemo.api.kb.base.entity.KbWikiPage;
import com.aidemo.api.kb.chat.dto.KbChatRequest;
import com.aidemo.api.kb.chat.entity.KbChatMessage;
import com.aidemo.api.kb.chat.entity.KbChatSession;
import com.aidemo.api.kb.chat.service.KbChatService;
import com.aidemo.common.result.Result;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;

/**
 * 知识库流式 AI 对话与多轮记忆/反馈接口。
 */
@RestController
@RequestMapping("/api/kb/chat")
@RequiredArgsConstructor
public class KbChatController {

    private final KbChatService kbChatService;

    public record FeedbackReq(
            @NotBlank(message = "feedback 不能为空") String feedback,
            String note
    ) {}

    @PostMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(@Valid @RequestBody KbChatRequest request) {
        return kbChatService.streamChat(request);
    }

    @GetMapping("/sessions")
    public Result<List<KbChatSession>> listSessions(@RequestParam(defaultValue = "20") int limit) {
        return Result.success(kbChatService.listSessions(limit));
    }

    @GetMapping("/sessions/{sessionId}/messages")
    public Result<List<KbChatMessage>> listMessages(@PathVariable long sessionId) {
        return Result.success(kbChatService.listMessages(sessionId));
    }

    @PostMapping("/messages/{id}/feedback")
    public Result<Void> feedback(@PathVariable long id, @Valid @RequestBody FeedbackReq req) {
        kbChatService.submitFeedback(id, req.feedback(), req.note());
        return Result.success();
    }

    @GetMapping("/messages/low-rated")
    public Result<List<KbChatMessage>> listLowRated(@RequestParam(defaultValue = "50") int limit) {
        return Result.success(kbChatService.listLowRated(limit));
    }

    @PostMapping("/messages/{id}/to-wiki")
    public Result<KbWikiPage> convertToWiki(@PathVariable long id) {
        return Result.success(kbChatService.convertToWiki(id));
    }
}
