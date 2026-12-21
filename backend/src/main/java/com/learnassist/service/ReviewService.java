package com.learnassist.service;

import java.util.List;
import java.util.Map;

/**
 * 复习（按课程）：队列带来源（课程/资料）；题目由大模型按课程资料生成，可换一题。
 */
public interface ReviewService {

    /** 待复习队列；courseId 为空=全部，0=未归课程，>0=指定课程 */
    List<Map<String, Object>> queue(Long userId, String sort, Long courseId);

    /** 取某个知识点的题目（优先已生成的题；旧固定题会按资料重新生成） */
    Map<String, Object> question(Long userId, Long itemId);

    /** 换一题：根据关联资料重新生成一道单选题 */
    Map<String, Object> regenerateQuestion(Long userId, Long itemId);

    /**
     * 提交答案（带 questionId 时按那道题判定），返回判定与解析并更新掌握度。
     * 选择题/判断题/多选题传 chosenKey（多选为字母串如 ABD）；填空题传 answerText。
     */
    Map<String, Object> answer(Long userId, Long itemId, String chosenKey, String answerText, Long questionId);

    /** 开一轮复习，返回本次要做的 itemId 列表 */
    Map<String, Object> start(Long userId, List<Long> itemIds);

    /**
     * 按课程资料 AI 生成复习题（写入课程题库）。
     * types 为希望生成的题型列表（单选/多选/判断/填空，轮流出题）；为空则默认四种混合。
     */
    Map<String, Object> generate(Long userId, Long courseId, Integer count, List<String> types);

    /** 移除一个复习项及其题目（课程题库管理/清理用） */
    void removeItem(Long userId, Long itemId);
}
