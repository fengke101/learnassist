package com.learnassist.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.resource.PathResourceResolver;

import java.io.IOException;
import java.nio.file.Path;

/**
 * 静态资源与 SPA 回退。
 *
 * <p>单机版只有一个端口（9090）：
 * <ul>
 *   <li>{@code /models/**} → 运行时模型目录（{@code data/models}，一键下载写这里）；</li>
 *   <li>其余路径 → 前端构建产物（Vite 的 dist 被打进 jar 的 {@code classpath:/static/}）；</li>
 *   <li>找不到的路径（如 {@code /chat} 刷新）回退到 {@code index.html}，交给 Vue Router；</li>
 *   <li>{@code /api/**} 的未命中不吞成 index.html，交给 404。</li>
 * </ul>
 */
@Slf4j
@Configuration
public class StaticWebConfig implements WebMvcConfigurer {

    @Value("${learnassist.local-models.dir:./data/models}")
    private String localModelsDir;

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        String dir = Path.of(localModelsDir).toAbsolutePath().normalize().toUri().toString();
        if (!dir.endsWith("/")) {
            dir = dir + "/";
        }
        registry.addResourceHandler("/models/**")
                .addResourceLocations(dir)
                .setCachePeriod(3600);
        log.info("本地模型静态映射 /models/** -> {}", dir);

        registry.addResourceHandler("/**")
                .addResourceLocations("classpath:/static/")
                .resourceChain(true)
                .addResolver(new PathResourceResolver() {
                    @Override
                    protected Resource getResource(String resourcePath, Resource location) throws IOException {
                        Resource requested = location.createRelative(resourcePath);
                        if (requested.exists() && requested.isReadable()) {
                            return requested;
                        }
                        // 接口与模型路径别回退成 index.html（否则前端会把 404 当 JSON 解析）
                        if (resourcePath.startsWith("api/") || resourcePath.startsWith("models/")) {
                            return null;
                        }
                        Resource index = new ClassPathResource("/static/index.html");
                        return index.exists() ? index : null;
                    }
                });
    }
}
