package com.dariomarranti.hotelassistant.adapter.out.llm.springai;

import com.dariomarranti.hotelassistant.adapter.out.llm.LlmProperties;
import com.dariomarranti.hotelassistant.application.port.out.LlmClient;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.ollama.api.OllamaOptions;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Proveedor de LLM alternativo basado en Spring AI (Ollama). Se activa con {@code llm.provider=spring-ai}.
 * Usa {@code llm.model} y {@code llm.max-tokens}; los timeouts se configuran en {@code spring.ai.ollama}.
 */
@Configuration
@ConditionalOnProperty(prefix = "llm", name = "provider", havingValue = "spring-ai")
public class SpringAiLlmConfig {

    @Bean
    LlmClient llmClient(ChatModel chatModel, ObjectMapper objectMapper, LlmProperties props) {
        var options = OllamaOptions.builder()
                .model(props.model())
                // El agente ejecuta las herramientas; Spring AI no debe hacerlo por su cuenta.
                .internalToolExecutionEnabled(false);
        if (props.maxTokens() > 0) {
            options.numPredict(props.maxTokens());
        }

        return new SpringAiLlmAdapter(
                chatModel,
                new SpringAiMessageMapper(),
                new SpringAiToolMapper(objectMapper),
                options.build());
    }
}
