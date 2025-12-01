package com.example.InternetDB_system.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class WebConfig implements WebMvcConfigurer {

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        String basePath = System.getProperty("user.dir").replace("\\\\", "/");

        // /upload/md/ 경로의 리소스를 /md-files/** URL로 접근 가능하도록 설정
        registry.addResourceHandler("/md-files/**")
                .addResourceLocations("file:///" + basePath + "/upload/md/");
    }
}