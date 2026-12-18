package com.dariomarranti.hotelassistant.adapter.out.llm;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "hotel-assistant.llm")
public record LlmPocProperties(
        String provider,
        OllamaProperties ollama,
        OpenAiCompatibleProperties openAiCompatible
) {
    public record OllamaProperties(String model, Integer maxTokens) {}

    public record OpenAiCompatibleProperties(String baseUrl, String model, String apiKey) {}
}