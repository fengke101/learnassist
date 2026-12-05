package com.learnassist.support.llm;

import com.learnassist.support.llm.adapter.LlmAdapter;
import com.learnassist.support.llm.adapter.LlmCallException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 模型网关，按 protocol 分派到对应适配器。
 *
 * <p>新增一种协议只要写一个 {@link LlmAdapter} 实现并标 @Component，
 * Spring 会把它注入到这里，本类和所有调用方都不用改。
 */
@Slf4j
@Component
public class LlmGateway {

    private final Map<String, LlmAdapter> adapters = new HashMap<>();

    public LlmGateway(List<LlmAdapter> discovered) {
        for (LlmAdapter a : discovered) {
            adapters.put(a.protocol(), a);
        }
        log.info("已装配 {} 个模型协议适配器：{}", adapters.size(), adapters.keySet());
    }

    public LlmAdapter adapterFor(String protocol) {
        LlmAdapter adapter = adapters.get(protocol);
        if (adapter == null) {
            throw new LlmCallException(400,
                    "暂不支持的协议：" + protocol + "，当前支持 " + adapters.keySet());
        }
        return adapter;
    }

    public List<LlmAdapter.RemoteModel> listModels(ResolvedEndpoint ep) {
        return adapterFor(ep.protocol()).listModels(ep);
    }

    public LlmAdapter.ConnectionTest test(ResolvedEndpoint ep) {
        return adapterFor(ep.protocol()).test(ep);
    }
}
