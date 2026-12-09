package com.learnassist.support.ai.retrieve;

import com.learnassist.support.llm.ResolvedEndpoint;

/** 向量化客户端。没有可用 EMBED 端点时抛异常，由上层降级。 */
public interface EmbeddingClient {

    /**
     * 把文本转成向量。
     *
     * @param endpoint scope=EMBED 的已解析端点
     */
    float[] embed(String text, ResolvedEndpoint endpoint) throws Exception;
}
