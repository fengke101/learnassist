package com.learnassist.service;

import com.learnassist.model.entity.ExamPaper;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;
import java.util.Map;

/** 出卷：按课程资料生成试卷（可选参考试卷模仿题型/难度/风格），查看/下载/删除。 */
public interface ExamPaperService {

    List<Map<String, Object>> list(Long userId);

    Map<String, Object> detail(Long userId, Long id);

    /** 入参：{courseId, title?, counts:{SINGLE,MULTI,JUDGE,FILL,SHORT}, referenceText?, referenceTitle?} */
    Map<String, Object> generate(Long userId, Map<String, Object> body);

    void remove(Long userId, Long id);

    /** 解析参考试卷文件（pdf/docx/doc/pptx/txt/md）成纯文本，供出卷时参考 */
    Map<String, Object> parseReference(MultipartFile file);

    ExamPaper requireOwned(Long userId, Long id);
}
