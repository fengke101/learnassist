package com.learnassist.controller;

import com.learnassist.common.result.ApiResult;
import com.learnassist.model.dto.CreateConversationDTO;
import com.learnassist.model.dto.SendMessageDTO;
import com.learnassist.model.vo.ChatMessageVO;
import com.learnassist.model.vo.ConversationVO;
import com.learnassist.service.ChatService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.List;

/**
 * 对话接口。路径与前端 api/modules/conversation.ts 对齐。
 */
@Slf4j
@Tag(name = "对话", description = "发送消息并获取带引用的回答")
@RestController
@RequestMapping("/api/conversations")
@RequiredArgsConstructor
public class ChatController {

    private final ChatService chatService;
    private final com.learnassist.service.AuthService authService;

    @Operation(summary = "会话列表")
    @GetMapping
    public ApiResult<List<ConversationVO>> list() {
        return ApiResult.ok(chatService.listConversations(authService.currentUserId()));
    }

    @Operation(summary = "新建会话")
    @PostMapping
    public ApiResult<ConversationVO> create(@RequestBody(required = false) CreateConversationDTO dto) {
        String title = dto == null ? null : dto.getTitle();
        Long docId = dto == null ? null : dto.getSourceDocumentId();
        return ApiResult.ok(chatService.createConversation(title, authService.currentUserId()));
    }

    @Operation(summary = "会话内的消息")
    @GetMapping("/{id}/messages")
    public ApiResult<List<ChatMessageVO>> messages(@PathVariable Long id) {
        return ApiResult.ok(chatService.listMessages(id, authService.currentUserId()));
    }

    @Operation(summary = "发送消息（等完整回答）")
    @PostMapping("/{id}/messages")
    public ApiResult<ChatMessageVO> send(@PathVariable Long id,
                                         @Valid @RequestBody SendMessageDTO dto) {
        return ApiResult.ok(chatService.send(id, dto.getContent(), dto.getHelpLevel(),
                dto.getPresetId(), authService.currentUserId(),
                dto.getEndpointId(), dto.getModelKey(), dto.getThinkingLevel()));
    }

    /**
     * 流式发送（SSE）。前端接入后使用，返回 text/event-stream。
     */
    @Operation(summary = "发送消息（流式）")
    @PostMapping(value = "/{id}/messages/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter sendStream(@PathVariable Long id, @Valid @RequestBody SendMessageDTO dto) {
        // 预生成（提示词优化 + 计划）+ 工具循环会比原来多几次模型调用，给足 5 分钟
        SseEmitter emitter = new SseEmitter(300_000L);

        // 必须在主线程取 userId：Sa-Token 的登录态存在 ThreadLocal 里，
        // 下面的 worker 是新线程，在那里调 StpUtil 会拿不到登录态
        Long userId = authService.currentUserId();

        // 管线是同步跑的，放到单独线程避免占住 Tomcat 工作线程
        Thread worker = new Thread(() -> {
            try {
                ChatMessageVO vo = chatService.sendStream(id, dto.getContent(), dto.getHelpLevel(),
                        dto.getPresetId(), userId, toFloats(dto.getQueryVector()),
                        delta -> push(emitter, "delta", delta),
                        tool -> push(emitter, "tool", tool),
                        ev -> push(emitter, "ai", ev),
                        dto.getEndpointId(), dto.getModelKey(), dto.getThinkingLevel());
                emitter.send(SseEmitter.event().name("done").data(vo));
                emitter.complete();
            } catch (Exception e) {
                log.error("流式对话失败", e);
                try {
                    emitter.send(SseEmitter.event().name("error")
                            .data(e.getMessage() == null ? "生成失败" : e.getMessage()));
                } catch (IOException ignored) {
                    // 已经断开就不必再推
                }
                emitter.completeWithError(e);
            }
        }, "sse-chat-" + id);
        worker.setDaemon(true);
        worker.start();

        return emitter;
    }

    @Operation(summary = "给会话挂一份文档")
    @PostMapping("/{id}/attach")
    public ApiResult<Void> attach(@PathVariable Long id, @RequestParam Long documentId) {
        chatService.attachDocument(id, documentId, authService.currentUserId());
        return ApiResult.ok();
    }

    @Operation(summary = "讨一个提示（不落用户消息）")
    @PostMapping("/{id}/hint")
    public ApiResult<ChatMessageVO> hint(@PathVariable Long id) {
        return ApiResult.ok(chatService.hint(id, authService.currentUserId()));
    }

    /** DTO 里的 Float 列表转 float[]；空列表返回 null（表示没带向量） */
    private static float[] toFloats(List<Float> list) {
        if (list == null || list.isEmpty()) {
            return null;
        }
        float[] out = new float[list.size()];
        for (int i = 0; i < out.length; i++) {
            Float v = list.get(i);
            out[i] = v == null ? 0f : v;
        }
        return out;
    }

    /**
     * 推一帧。
     *
     * <p>客户端断开后 {@code emitter.send} 会抛 IOException，吞掉就行——
     * 管线要继续跑完，否则这条回答不落库，学生切回来就看不到历史了。
     */
    private void push(SseEmitter emitter, String event, String data) {
        try {
            emitter.send(SseEmitter.event().name(event).data(data));
        } catch (IOException e) {
            log.debug("SSE 推送失败（客户端可能已断开）");
        }
    }
}