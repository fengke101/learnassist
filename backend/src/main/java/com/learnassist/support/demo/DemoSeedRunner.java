package com.learnassist.support.demo;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * 演示种子启动器：仅当 {@code learnassist.demo-seed.enabled=true} 时注册。
 *
 * <p>放在 ApplicationRunner 里：等容器就绪后再灌，失败只记日志，不影响服务启动。
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "learnassist.demo-seed.enabled", havingValue = "true")
public class DemoSeedRunner implements ApplicationRunner {

    private final DemoSeeder seeder;

    @Override
    public void run(ApplicationArguments args) {
        try {
            seeder.seed();
        } catch (Exception e) {
            log.error("演示种子灌入失败（不影响服务启动）：{}", e.getMessage(), e);
        }
    }
}
