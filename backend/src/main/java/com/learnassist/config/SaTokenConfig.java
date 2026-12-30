package com.learnassist.config;

import cn.dev33.satoken.fun.strategy.SaCorsHandleFunction;
import cn.dev33.satoken.interceptor.SaInterceptor;
import cn.dev33.satoken.router.SaHttpMethod;
import cn.dev33.satoken.router.SaRouter;
import cn.dev33.satoken.stp.StpUtil;
import com.learnassist.support.lan.LanAccessInterceptor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.regex.Pattern;

/**
 * Sa-Token 鉴权与跨域配置。
 *
 * <p>默认所有 /api/** 都要登录，白名单放登录、注册、找回密码与文档端点。
 * 新增一个不需要登录的接口时，记得加进 {@link #PUBLIC_PATHS}。
 *
 * <p>跨域不做二次实现，全部交给 Sa-Token 自带的
 * {@code SaTokenCorsFilterForJakartaServlet}：它读取这里注册的
 * {@link SaCorsHandleFunction} 写响应头，并在预检请求上直接 {@code back()}。
 * 这一点很关键——CORS 是 Filter 层，SaInterceptor 是 HandlerInterceptor 层，
 * 只有前者能把 OPTIONS 挡在 DispatcherServlet 之前；否则预检会落到鉴权拦截器上，
 * 没带 token 的预检被判定未登录，浏览器拿到 500，真实请求根本发不出去。
 */
@Slf4j
@Configuration
public class SaTokenConfig implements WebMvcConfigurer {

    /** 无需登录即可访问的路径 */
    private static final String[] PUBLIC_PATHS = {
            "/api/auth/login",
            "/api/auth/local-login",
            "/api/auth/register",
            "/api/auth/reset-code",
            "/api/auth/reset-password",
            "/api/health",
            "/api/lan/**",
            // 接口文档
            "/v3/api-docs/**",
            "/swagger-ui/**",
            "/swagger-ui.html",
            "/error",
    };

    /**
     * 允许跨域的来源，支持 * 通配。
     *
     * <p>默认只放本机端口，够开发用；部署时在 application-prod.yml 里覆盖成真实域名，
     * 不要图省事写 *：本接口带 Access-Control-Allow-Credentials，回显任意来源等于
     * 允许任何站点带着用户凭据调后端。
     */
    @Value("${learnassist.cors.allowed-origins:http://localhost,https://localhost,http://localhost:*,http://127.0.0.1:*}")
    private String[] allowedOrigins;

    private final LanAccessInterceptor lanAccessInterceptor;

    public SaTokenConfig(LanAccessInterceptor lanAccessInterceptor) {
        this.lanAccessInterceptor = lanAccessInterceptor;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        // 先执行掌上服务来源校验，再执行 Sa-Token 登录校验
        registry.addInterceptor(lanAccessInterceptor)
                .addPathPatterns("/api/**", "/v3/api-docs/**", "/swagger-ui/**", "/swagger-ui.html")
                .order(Ordered.HIGHEST_PRECEDENCE);
        registry.addInterceptor(new SaInterceptor(handle -> StpUtil.checkLogin()))
                .addPathPatterns("/api/**")
                .excludePathPatterns(PUBLIC_PATHS)
                .order(Ordered.HIGHEST_PRECEDENCE + 1);
        log.info("Sa-Token 拦截器已注册，放行路径 {} 个", PUBLIC_PATHS.length);
    }

    /**
     * CORS 处理策略。
     *
     * <p>Access-Control-Allow-Headers 直接回显浏览器问的那一份，不写死白名单：
     * 前端要发 la-token，将来还可能加自定义头，写死一个就漏一个。
     */
    @Bean
    public SaCorsHandleFunction corsHandle() {
        return (req, res, sto) -> {
            String origin = req.getHeader("Origin");
            if (origin == null || origin.isBlank()) {
                origin = req.getHeader("Referer");
            }

            // Vary 让中间缓存按来源分桶，避免把一个域的响应喂给另一个域
            res.setHeader("Vary", "Origin");
            res.setHeader("Access-Control-Allow-Methods", "GET, POST, PUT, PATCH, DELETE, OPTIONS");
            res.setHeader("Access-Control-Max-Age", "3600");

            if (origin != null && !origin.isBlank() && isOriginAllowed(origin)) {
                res.setHeader("Access-Control-Allow-Origin", origin);
                res.setHeader("Access-Control-Allow-Credentials", "true");
            }

            String asked = req.getHeader("Access-Control-Request-Headers");
            res.setHeader("Access-Control-Allow-Headers",
                    (asked == null || asked.isBlank()) ? "*" : asked);

            // 预检到此为止，不往下走。back() 抛 BackResultException，
            // 由 Sa-Token 的 CORS 过滤器捕获后写响应，请求不再进 Spring MVC。
            SaRouter.match(SaHttpMethod.OPTIONS)
                    .free(r -> log.debug("[cors] OPTIONS 预检已放行：{}", req.getRequestPath()))
                    .back();
        };
    }

    /** 通配匹配：把 * 当任意串，其余字符原样比较 */
    private boolean isOriginAllowed(String origin) {
        for (String pattern : allowedOrigins) {
            if (pattern == null || pattern.isBlank()) {
                continue;
            }
            String p = pattern.trim();
            if (p.equals(origin)) {
                return true;
            }
            if (p.contains("*")) {
                String regex = Pattern.quote(p).replace("*", "\\E.*\\Q");
                if (origin.matches(regex)) {
                    return true;
                }
            }
        }
        return false;
    }
}
