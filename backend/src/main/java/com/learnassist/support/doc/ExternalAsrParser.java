package com.learnassist.support.doc;

import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 音频转写（ASR）。同样依赖外部服务：本地不跑语音模型，端点没配就明确报错。
 *
 * <p>端点从 {@link AsrEndpointHolder} 现取（app_config 由设置页写入），
 * 不再用 {@code @Value} 注入启动期配置，改完配置不用重启。
 */
@Component
public class ExternalAsrParser extends ExternalDocumentParser {

    private final AsrEndpointHolder endpointHolder;

    public ExternalAsrParser(AsrEndpointHolder endpointHolder) {
        super("ASR", endpointHolder::endpoint, AsrEndpointHolder.CONFIG_HINT);
        this.endpointHolder = endpointHolder;
    }

    @Override
    protected String endpointFor(Long userId) {
        // 端点按文档所属用户取：每个用户可以在设置页各自填
        return endpointHolder.endpoint(userId);
    }

    @Override
    public List<String> supports() {
        return List.of("mp3", "wav", "m4a");
    }
}
