package com.learnassist.support.doc;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 音频转写（ASR）。同样依赖外部服务：本地不跑语音模型，端点没配就明确报错。
 */
@Component
public class ExternalAsrParser extends ExternalDocumentParser {

    public ExternalAsrParser(@Value("${learnassist.ingest.asr-endpoint:}") String endpoint) {
        super("ASR", endpoint, "learnassist.ingest.asr-endpoint");
    }

    @Override
    public List<String> supports() {
        return List.of("mp3", "wav", "m4a");
    }
}
