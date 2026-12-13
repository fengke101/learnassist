package com.learnassist.config;

import com.learnassist.support.ai.retrieve.ChunkVectorIndexer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.annotation.AfterReturning;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * 解析完成后补算本地向量。
 *
 * <p>挂在 {@code ParseWorker.parse} 上，而不是在解析器里直接调索引：
 * 解析只负责"文件 → 知识块"，索引只负责"知识块 → 向量"，两件事的失败各管各的。
 * 用切面接起来，以后换索引实现（比如换成外部嵌入模型批量写入）不用动解析代码。
 *
 * <p><b>必须在事务提交之后写。</b>{@code @AfterReturning} 触发时事务可能还没提交，
 * 那时新写的知识块在别的事务里读不到，算出来的向量会漏块。所以这里优先注册
 * {@code afterCommit} 回调；没有活跃事务（已经提交完）时才直接执行。
 *
 * <p>order 取最低优先级：{@code @Async} 必须在这层外面，见
 * {@link AsyncConfig#ingestExecutor()} 所在类的 {@code @EnableAsync(order = 0)}——
 * 否则这个切面会在提交异步任务后立刻触发，那时文档还没开始解析。
 */
@Slf4j
@Aspect
@Component
@Order(Ordered.LOWEST_PRECEDENCE)
@RequiredArgsConstructor
public class ChunkVectorIndexingAspect {

    private final ChunkVectorIndexer vectorIndexer;

    @AfterReturning(
            pointcut = "execution(* com.learnassist.service.impl.ParseWorker.parse(..)) && args(documentId)",
            argNames = "documentId")
    public void indexAfterParse(Long documentId) {
        if (documentId == null) {
            return;
        }
        Runnable task = () -> {
            try {
                vectorIndexer.indexDocument(documentId);
            } catch (Exception e) {
                // afterCommit 里抛异常会向上冒泡到调用方，索引失败不该冒这个险
                log.warn("解析后向量索引失败 document#{}：{}", documentId, e.getMessage());
            }
        };

        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    task.run();
                }
            });
        } else {
            task.run();
        }
    }
}
