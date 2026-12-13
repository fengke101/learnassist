package com.learnassist.support.doc;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 图片 OCR。本地没有可用的 OCR 引擎，走外部服务，不做「假装能识别」的兜底。
 */
@Component
public class ExternalOcrParser extends ExternalDocumentParser {

    public ExternalOcrParser(@Value("${learnassist.ingest.ocr-endpoint:}") String endpoint) {
        super("OCR", endpoint, "application.yml 的 learnassist.ingest.ocr-endpoint");
    }

    @Override
    public List<String> supports() {
        return List.of("png", "jpg", "jpeg", "webp");
    }
}
