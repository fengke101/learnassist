package com.learnassist.service;

import java.util.List;
import java.util.Map;

public interface ReviewService {

    /** 取某个知识点的题目（含选项，不含答案） */
    Map<String, Object> question(Long userId, Long itemId);

    /** 提交答案，返回判定与解析，并更新掌握度 */
    Map<String, Object> answer(Long userId, Long itemId, String chosenKey);

    /** 开一轮复习，返回本次要做的 itemId 列表 */
    Map<String, Object> start(Long userId, List<Long> itemIds);
}
