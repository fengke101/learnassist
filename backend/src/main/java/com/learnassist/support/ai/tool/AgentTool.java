package com.learnassist.support.ai.tool;

import com.learnassist.support.ai.PipelineContext;

/**
 * 一个可以被模型主动调用的工具。
 *
 * <p>约定：所有工具都必须是**只读**的。模型自己决定要不要调、调几次，
 * 一旦工具带副作用，一次误判就可能改坏学生数据。要写数据的能力走别的路径。
 */
public interface AgentTool {

    /** 声明，会被放进请求的 tools 字段 */
    ToolSpec spec();

    /** 给用户看的中文标签（工具足迹里用；默认用工具名） */
    default String label() {
        return spec().name();
    }

    /**
     * 执行。
     *
     * @param ctx       当前管线上下文，工具可以从中读 userId / conversationId / 已检索结果
     * @param arguments 模型给的 JSON 参数
     * @return 给模型看的文本结果。查不到东西也要返回说明，不要返回空串
     */
    String execute(PipelineContext ctx, String arguments);
}
