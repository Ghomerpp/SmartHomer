package com.smarthome.ai.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

@Configuration
public class MenuWebConfig implements WebMvcConfigurer {

    private final Path imageRoot;

    public MenuWebConfig(MenuProperties properties) {
        this.imageRoot = Paths.get(properties.getImageDir()).toAbsolutePath().normalize();
        try {
            Files.createDirectories(imageRoot);
        } catch (IOException ignored) {
            // 目录会在首次上传时再次创建
        }
    }

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        String location = imageRoot.toUri().toString();
        if (!location.endsWith("/")) {
            location = location + "/";
        }
        registry.addResourceHandler("/media/menu/**")
                .addResourceLocations(location);
    }
}
