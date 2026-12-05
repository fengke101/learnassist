package com.learnassist.support.ai.intent;

/** 用户这次提问的意图分类 */
public enum Intent {

    /** 学习求助：需要检索与干预判定 */
    STUDY_HELP,

    /** 闲聊或元问题：直接回答，不走检索 */
    SMALL_TALK,

    /** 明确要求给答案：降为 L1 */
    DIRECT_ANSWER,

    /** 追问上一条回答：沿用上一轮的检索结果 */
    FOLLOW_UP
}
