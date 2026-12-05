package com.learnassist.config;

import cn.dev33.satoken.interceptor.SaInterceptor;
import cn.dev33.satoken.stp.StpUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Sa-Token 鉴权配置。
 *
 * <p>默认所有 /api/** 都要登录，白名单放登录、注册、找回密码与文档端点。
 * 新增一个不需要登录的接口时，记得加进 {@link #PUBLIC_PATHS}。
 */
@Slf4j
@Configuration
public class SaTokenConfig implements WebMvcConfigurer {

    /** 无需登录即可访问的路径 */
    private static final String[] PUBLIC_PATHS = {
            "/api/auth/login",
            "/api/auth/register",
            "/api/auth/reset-code",
            "/api/auth/reset-password",
            "/api/health",
            // 接口文档
            "/v3/api-docs/**",
            "/swagger-ui/**",
            "/swagger-ui.html",
            "/error",
    };

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new SaInterceptor(handle -> StpUtil.checkLogin()))
                .addPathPatterns("/api/**")
                .excludePathPatterns(PUBLIC_PATHS);
        log.info("Sa-Token 拦截器已注册，放行路径 {} 个", PUBLIC_PATHS.length);
    }
}
