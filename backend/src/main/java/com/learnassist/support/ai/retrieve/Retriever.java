package com.learnassist.support.ai.retrieve;

import com.learnassist.support.ai.PipelineContext;

import java.util.List;

/** 检索接口。默认实现是关键词检索，向量检索列在 TODO 里。 */
public interface Retriever {

    String name();

    List<RetrievalHit> retrieve(PipelineContext ctx, int limit);
}
