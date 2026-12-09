package com.learnassist.service;

import com.learnassist.model.vo.DocumentVO;
import org.springframework.web.multipart.MultipartFile;

public interface IngestService {

    /** 上传文件并触发解析。返回时 document 状态是 PARSING */
    DocumentVO upload(Long userId, MultipartFile file, Long courseId);

    /** 新建空白文档（不解析） */
    DocumentVO createBlank(Long userId, String title);

    /** 重试解析 */
    void retry(Long userId, Long documentId);

    void remove(Long userId, Long documentId);
}
