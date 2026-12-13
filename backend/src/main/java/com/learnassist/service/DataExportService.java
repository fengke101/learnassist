package com.learnassist.service;

import java.util.Map;

/**
 * 学习数据导入导出。
 *
 * <p>只导元信息，不导原始文件——一学期几百兆的 PDF 塞进 JSON 既传不动也没意义，
 * 原始文件留在对象存储里，元信息足够说明「有哪些资料」。
 * 导入是后续版本的事，这里先把数据格式定下来（{@code learnassist.data/v1}）。
 */
public interface DataExportService {

    /** 各类数据的条数，给前端保存前确认用 */
    Map<String, Object> summary(Long userId);

    /** 打包当前用户的文档元信息、对话与消息、复习记录、人设包 */
    Map<String, Object> export(Long userId);
}
