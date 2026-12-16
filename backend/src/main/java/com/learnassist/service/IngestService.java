package com.learnassist.service;

import com.learnassist.model.vo.DocumentVO;
import org.springframework.web.multipart.MultipartFile;

public interface IngestService {

    /** 上传文件并触发解析。返回时 document 状态是 PARSING */
    default DocumentVO upload(Long userId, MultipartFile file, Long courseId) {
        return upload(userId, file, courseId, null);
    }

    /**
     * 带浏览器端预转写结果的上传（音频本地 ASR）。
     * transcript 是 {"durationMs":123,"segments":[{"startMs":0,"endMs":1200,"text":"..."}]} 的 JSON，可为 null。
     */
    DocumentVO upload(Long userId, MultipartFile file, Long courseId, String transcript);

    /** 新建空白文档（不解析） */
    DocumentVO createBlank(Long userId, String title);

    /** 重试解析 */
    void retry(Long userId, Long documentId);

    void remove(Long userId, Long documentId);
}
