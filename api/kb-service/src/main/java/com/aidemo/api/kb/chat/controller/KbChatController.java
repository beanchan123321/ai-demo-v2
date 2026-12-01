package com.aidemo.api.kb.chat.controller;

import com.aidemo.api.kb.base.entity.KbWikiPage;
import com.aidemo.api.kb.chat.dto.KbChatRequest;
import com.aidemo.api.kb.chat.entity.KbChatMessage;
import com.aidemo.api.kb.chat.entity.KbChatSession;
import com.aidemo.api.kb.chat.service.KbChatService;
import com.aidemo.common.annotation.OperationLog;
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
@OperationLog(module = "知识库对话", operation = "AI 问答")
@RestController
@RequestMapping("/api/kb/chat")
@RequiredArgsConstructor
public class KbChatController {

    private final KbChatService kbChatService;

    public record FeedbackReq(
            @NotBlank(message = "feedback 不能为空") String feedback,
            String note
    ) {}

    @OperationLog(module = "知识库对话", operation = "流式知识问答", description = "执行多路检索并流式生成知识库问答")
    @PostMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(@Valid @RequestBody KbChatRequest request) {
        return kbChatService.streamChat(request);
    }

    @OperationLog(module = "知识库对话", operation = "查询对话会话", description = "查询用户在知识库下的对话会话列表")
    @GetMapping("/sessions")
    public Result<List<KbChatSession>> listSessions(@RequestParam(defaultValue = "20") int limit) {
        return Result.success(kbChatService.listSessions(limit));
    }

    @OperationLog(module = "知识库对话", operation = "查询会话消息", description = "查询指定对话会话的历史消息列表")
    @GetMapping("/sessions/{sessionId}/messages")
    public Result<List<KbChatMessage>> listMessages(@PathVariable long sessionId) {
        return Result.success(kbChatService.listMessages(sessionId));
    }

    @OperationLog(module = "知识库对话", operation = "提交问答反馈", description = "对AI问答消息提交点赞或点踩反馈")
    @PostMapping("/messages/{id}/feedback")
    public Result<Void> feedback(@PathVariable long id, @Valid @RequestBody FeedbackReq req) {
        kbChatService.submitFeedback(id, req.feedback(), req.note());
        return Result.success();
    }

    @OperationLog(module = "知识库对话", operation = "查询低分问答", description = "查询点踩低分问答记录用于知识运营")
    @GetMapping("/messages/low-rated")
    public Result<List<KbChatMessage>> listLowRated(@RequestParam(defaultValue = "50") int limit) {
        return Result.success(kbChatService.listLowRated(limit));
    }

    @OperationLog(module = "知识库对话", operation = "问答转Wiki词条", description = "将优质问答沉淀转为LLM Wiki词条")
    @PostMapping("/messages/{id}/to-wiki")
    public Result<KbWikiPage> convertToWiki(@PathVariable long id) {
        return Result.success(kbChatService.convertToWiki(id));
    }
}
