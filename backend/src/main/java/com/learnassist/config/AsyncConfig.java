package com.learnassist.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.Executor;

/**
 * 异步执行器。文档解析走这里，避免上传请求被解析拖住。
 *
 * <p>{@code @EnableAsync(order = 0)} 把异步代理放到代理链最外层：
 * 默认它与事务代理同为最低优先级，先后不确定，于是
 * {@link ChunkVectorIndexingAspect} 有几率在任务刚提交、还没开始解析时就触发，
 * 那次索引必然算到空知识块。把异步钉在最外层，内层的切面看到的才是解析后的真实数据。
 */
@Configuration
@EnableAsync(order = 0)
public class AsyncConfig {

    @Bean("ingestExecutor")
    public Executor ingestExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(4);
        executor.setQueueCapacity(50);
        executor.setThreadNamePrefix("ingest-");
        executor.setRejectedExecutionHandler(
                new java.util.concurrent.ThreadPoolExecutor.CallerRunsPolicy());
        executor.initialize();
        return executor;
    }
}
