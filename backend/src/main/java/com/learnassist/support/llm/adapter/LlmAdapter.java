package com.learnassist.support.llm.adapter;

import com.learnassist.support.llm.ResolvedEndpoint;

import java.util.List;

/**
 * 厂商协议适配器。
 *
 * <p>对应数据库 llm_provider.protocol 的多态分派：
 * 新增一种协议就加一个实现并标 @Component，LlmGateway 会自动收进去，
 * 调用方一行不用改。
 */
public interface LlmAdapter {

    /** 处理的协议标识，如 OPENAI_COMPAT */
    String protocol();

    /**
     * 拉取该端点下可用的模型。
     * 厂商不提供 /models 端点时返回空列表，由上层降级到预设列表。
     */
    List<RemoteModel> listModels(ResolvedEndpoint endpoint);

    /**
     * 测试连接。成功返回延迟等指标，失败抛 {@link LlmCallException}。
     */
    ConnectionTest test(ResolvedEndpoint endpoint);

    /** 厂商返回的模型 */
    record RemoteModel(String id, String ownedBy, Integer contextLength) {
    }

    /** 连接测试结果 */
    record ConnectionTest(boolean ok, int latencyMs, List<String> models,
                          Integer tokenIn, Integer tokenOut, Double costEstimate) {
    }
}
