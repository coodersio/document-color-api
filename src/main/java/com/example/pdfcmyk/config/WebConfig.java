package com.example.pdfcmyk.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Web MVC配置
 * 配置跨域映射和其他Web相关设置
 */
@Configuration
public class WebConfig implements WebMvcConfigurer {

    // 禁用Spring Boot CORS配置，由Nginx统一处理
    // @Override
    public void addCorsMappingsDisabled(CorsRegistry registry) {
        registry.addMapping("/**")
                .allowedOriginPatterns("*")
                .allowedOrigins("null") // 允许静态文件的null origin
                .allowedMethods("GET", "POST", "PUT", "DELETE", "OPTIONS", "PATCH", "HEAD")
                .allowedHeaders("*")
                .allowCredentials(false)
                .maxAge(3600);
    }
}