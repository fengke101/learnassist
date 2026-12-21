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

    /**
     * 流式发消息（带预计算的查询向量）。queryVector 来自浏览器端本地语义模型，
     * 只在 embedding-mode=semantic 时使用，其它模式忽略它。
     */
    ChatMessageVO sendStream(Long conversationId, String content, String helpLevel,
                             Long presetId, Long userId, float[] queryVector,
                             Consumer<String> onDelta, Consumer<String> onTool);

    /**
     * 流式发消息（带 AI 事件）。
     *
     * @param onAiEvent 预生成/计划/操作事件的 JSON 字符串回调（SSE 的 ai 事件）：
     *                  phase（阶段）/ plan（回答计划）/ action（工具执行完成）。
     *                  可以为 null。
     */
    ChatMessageVO sendStream(Long conversationId, String content, String helpLevel,
                             Long presetId, Long userId, float[] queryVector,
                             Consumer<String> onDelta, Consumer<String> onTool,
                             Consumer<String> onAiEvent);

    /**
     * 同步发消息（可选链接与思考强度）。
     *
     * @param endpointId    对话页选的「链接」(llm_endpoint.id，scope=CHAT)；null = 默认链接
     * @param modelKey      该链接下的模型名；null = 链接默认模型
     * @param thinkingLevel 思考强度 AUTO / OFF / HIGH / MAX；null = AUTO
     */
    ChatMessageVO send(Long conversationId, String content, String helpLevel,
                       Long presetId, Long userId, Long endpointId, String modelKey, String thinkingLevel);

    /** 流式发消息（带 AI 事件 + 链接/模型/思考强度） */
    ChatMessageVO sendStream(Long conversationId, String content, String helpLevel,
                             Long presetId, Long userId, float[] queryVector,
                             Consumer<String> onDelta, Consumer<String> onTool,
                             Consumer<String> onAiEvent, Long endpointId, String modelKey,
                             String thinkingLevel);

    /** 把一份文档挂到这个会话上，之后的检索会优先用它 */
    void attachDocument(Long conversationId, Long documentId, Long userId);

    /**
     * 主动讨一个提示。
     *
     * <p>和正常提问的区别：不落一条「请给我提示」的用户消息（那会污染历史，
     * 也会让规则链把它当成一次真实提问），直接把上一个问题包装成提示请求生成一条 L2 回应。
     */
    ChatMessageVO hint(Long conversationId, Long userId);
}
