package com.example.pdfcmyk.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.web.filter.CorsFilter;

import java.util.Arrays;
import java.util.List;

/**
 * CORS跨域配置
 * 当前启用：直接由应用处理CORS（无Nginx/网关时使用）
 */
@Configuration
public class CorsConfig {

    // CORS配置 - 生产环境若有网关可下线此配置
    @Bean
    public CorsFilter corsFilter() {
        CorsConfiguration config = new CorsConfiguration();
        
        // 允许所有来源，包括null origin (静态文件)
        config.addAllowedOriginPattern("*");
        config.addAllowedOrigin("null"); // 允许静态文件的null origin
        
        // 允许所有请求头
        config.setAllowedHeaders(List.of("*"));
        
        // 允许所有HTTP方法，包括OPTIONS
        config.setAllowedMethods(Arrays.asList(
            "GET", "POST", "PUT", "DELETE", "OPTIONS", "PATCH", "HEAD"
        ));
        
        // 不使用credentials，这样可以支持 * origin
        config.setAllowCredentials(false);
        
        // 预检请求缓存时间（秒）
        config.setMaxAge(3600L);
        
        // 允许暴露的响应头
        config.setExposedHeaders(Arrays.asList(
            "Content-Disposition", 
            "Content-Length", 
            "Content-Type",
            "Access-Control-Allow-Origin",
            "Access-Control-Allow-Methods",
            "Access-Control-Allow-Headers"
        ));

        // 应用到所有路径
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        
        return new CorsFilter(source);
    }
}
