package com.dariomarranti.hotelassistant.adapter.out.llm;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties(prefix = "llm")
public record LlmProperties(
        String provider,
        String apiKey,
        String model,
        String baseUrl,
        int maxTokens,
        Duration connectTimeout,
        Duration readTimeout) {
}
