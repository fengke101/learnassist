package com.learnassist.service;

import com.learnassist.model.entity.Course;

import java.util.List;
import java.util.Map;

/**
 * 课程：资料组（document.course_id）+ 对话组（conversation.course_id）+ 题库（review_item.course_id）。
 * 复习与出题都围绕课程进行。
 */
public interface CourseService {

    /** 当前用户的课程列表（含资料/对话/题库/待复习/平均掌握度统计） */
    List<Map<String, Object>> list(Long userId);

    /** 课程详情：资料组、对话组、题库、可选候选 */
    Map<String, Object> detail(Long userId, Long courseId);

    Map<String, Object> create(Long userId, String name, String color);

    Map<String, Object> update(Long userId, Long courseId, String name, String color);

    void remove(Long userId, Long courseId);

    /** 把文档加入课程的资料组；该文档已有的复习项一并归入课程 */
    void attachDocument(Long userId, Long courseId, Long documentId);

    /** 把文档移出资料组；文档在该课程题库里的复习项转为未归课程 */
    void detachDocument(Long userId, Long courseId, Long documentId);

    /** 把对话加入课程的对话组 */
    void attachConversation(Long userId, Long courseId, Long conversationId);

    void detachConversation(Long userId, Long courseId, Long conversationId);

    Course getOwned(Long userId, Long courseId);
}
