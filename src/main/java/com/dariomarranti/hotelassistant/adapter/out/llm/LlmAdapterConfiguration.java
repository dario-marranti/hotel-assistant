package com.dariomarranti.hotelassistant.adapter.out.llm;

import com.dariomarranti.hotelassistant.adapter.out.llm.springai.SpringAiLlmAdapter;
import com.dariomarranti.hotelassistant.adapter.out.llm.springai.SpringAiMessageMapper;
import com.dariomarranti.hotelassistant.adapter.out.llm.springai.SpringAiToolMapper;
import com.dariomarranti.hotelassistant.application.port.out.LlmClient;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.ollama.api.OllamaOptions;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.web.client.RestClient;

@Configuration
@EnableConfigurationProperties(LlmPocProperties.class)
public class LlmAdapterConfiguration {

    @Bean
    public SpringAiMessageMapper springAiMessageMapper() {
        return new SpringAiMessageMapper();
    }

    @Bean
    public SpringAiToolMapper springAiToolMapper(ObjectMapper objectMapper) {
        return new SpringAiToolMapper(objectMapper);
    }

    @Bean
    public OllamaOptions ollamaOptions(LlmPocProperties properties) {
        var builder = OllamaOptions.builder()
                .internalToolExecutionEnabled(false);

        var ollama = properties.ollama();
        if (ollama != null) {
            if (ollama.model() != null && !ollama.model().isBlank()) {
                builder.model(ollama.model());
            }
            if (ollama.maxTokens() > 0) {
                builder.numPredict(ollama.maxTokens());
            }
        }
        return builder.build();
    }

    @Bean("springAiLlmClient")
    public LlmClient springAiLlmClient(
            ChatModel chatModel,
            SpringAiMessageMapper messageMapper,
            SpringAiToolMapper toolMapper,
            OllamaOptions ollamaOptions) {
        return new SpringAiLlmAdapter(chatModel, messageMapper, toolMapper, ollamaOptions);
    }

    @Bean("openAiCompatibleLlmClient")
    public LlmClient openAiCompatibleLlmClient(
            RestClient.Builder restClientBuilder,
            LlmProperties llmProperties) {
        RestClient restClient = restClientBuilder
                .baseUrl(llmProperties.baseUrl())
                .build();
        return new OpenAiCompatibleLlmClient(restClient, llmProperties);
    }

    @Bean
    @Primary
    @ConditionalOnProperty(
            prefix = "hotel-assistant.llm",
            name = "provider",
            havingValue = "spring-ai",
            matchIfMissing = false)
    public LlmClient primarySpringAiLlmClient(
            @Qualifier("springAiLlmClient") LlmClient springAiLlmClient) {
        return springAiLlmClient;
    }

    @Bean
    @Primary
    @ConditionalOnProperty(
            prefix = "hotel-assistant.llm",
            name = "provider",
            havingValue = "openai-compatible",
            matchIfMissing = true)
    public LlmClient primaryOpenAiCompatibleLlmClient(
            @Qualifier("openAiCompatibleLlmClient") LlmClient openAiCompatibleLlmClient) {
        return openAiCompatibleLlmClient;
    }
}