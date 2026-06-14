package com.papermind.config;

import jakarta.annotation.PostConstruct;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

import java.time.Duration;

@Data
@Slf4j
@Component
@ConfigurationProperties(prefix = "ai.dashscope")
public class DashScopeProperties {

    private String baseUrl = "https://dashscope.aliyuncs.com/compatible-mode/v1/chat/completions";
    private String apiKey;
    private String model = "qwen-plus";
    private double temperature = 0.3;
    private int maxTokens = 2048;
    private Duration connectTimeout = Duration.ofSeconds(10);
    private Duration readTimeout = Duration.ofSeconds(180);

    @PostConstruct
    void logConfigurationStatus() {
        log.info(
                "DashScope configuration loaded: baseUrl={}, model={}, apiKeyConfigured={}",
                baseUrl,
                model,
                apiKey != null && !apiKey.isBlank()
        );
    }
}
