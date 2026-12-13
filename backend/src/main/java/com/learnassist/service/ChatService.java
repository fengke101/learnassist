package com.learnassist.service;

import com.learnassist.model.vo.ChatMessageVO;
import com.learnassist.model.vo.ConversationVO;

import java.util.List;
import java.util.function.Consumer;

/**
 * 对话服务。接口不继承 IService，只暴露业务方法。
 */
public interface ChatService {

    List<ConversationVO> listConversations(Long userId);

    ConversationVO createConversation(String title, Long userId);

    List<ChatMessageVO> listMessages(Long conversationId, Long userId);

    /** 发一条消息并等待完整回答 */
    ChatMessageVO send(Long conversationId, String content, String helpLevel,
                       Long presetId, Long userId);

    /**
     * 流式发消息。onDelta 每收到一段文本回调一次，返回值是完整回答。
     * 前端接入 SSE 后使用。
     */
    ChatMessageVO sendStream(Long conversationId, String content, String helpLevel,
                             Long presetId, Long userId, Consumer<String> onDelta);

    /**
     * 流式发消息（带工具事件）。
     *
     * @param onTool 模型每请求调用一个工具回调一次工具名，前端据此显示"正在翻查资料"。
     *               可以为 null。
     */
    ChatMessageVO sendStream(Long conversationId, String content, String helpLevel,
                             Long presetId, Long userId, Consumer<String> onDelta,
                             Consumer<String> onTool);
}
