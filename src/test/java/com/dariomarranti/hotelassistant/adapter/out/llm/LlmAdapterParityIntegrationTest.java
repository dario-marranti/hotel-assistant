package com.dariomarranti.hotelassistant.adapter.out.llm;

import com.dariomarranti.hotelassistant.application.port.out.LlmClient;
import com.dariomarranti.hotelassistant.application.port.out.LlmReply;
import com.dariomarranti.hotelassistant.domain.ChatMessage;
import com.dariomarranti.hotelassistant.domain.ToolCall;
import com.dariomarranti.hotelassistant.domain.ToolSpec;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("poc-ollama")
@EnabledIfEnvironmentVariable(named = "OLLAMA_INTEGRATION_ENABLED", matches = "true")
class LlmAdapterParityIntegrationTest {

    @Autowired
    @Qualifier("springAiLlmClient")
    private LlmClient springAiClient;

    @Autowired
    @Qualifier("openAiCompatibleLlmClient")
    private LlmClient openAiCompatibleClient;

    @Test
    void comparesTextReplyAndTokenUsageAgainstLocalOllama() {
        String systemPrompt = "Responde únicamente con la palabra exacta solicitada, sin puntuación adicional.";
        List<ChatMessage> messages = List.of(
                ChatMessage.user("Dime la palabra clave: PATRICIOS")
        );

        LlmReply springAiReply = springAiClient.complete(systemPrompt, messages, List.of());
        LlmReply openAiReply = openAiCompatibleClient.complete(systemPrompt, messages, List.of());

        assertThat(springAiReply.text()).isNotBlank();
        assertThat(openAiReply.text()).isNotBlank();
        assertThat(springAiReply.toolCalls()).isEmpty();
        assertThat(openAiReply.toolCalls()).isEmpty();

        assertThat(springAiReply.inputTokens()).isPositive();
        assertThat(springAiReply.outputTokens()).isPositive();
        assertThat(openAiReply.inputTokens()).isPositive();
        assertThat(openAiReply.outputTokens()).isPositive();

        assertThat(springAiReply.text().toUpperCase()).contains("PATRICIOS");
        assertThat(openAiReply.text().toUpperCase()).contains("PATRICIOS");
    }

    @Test
    void comparesToolCallContractAgainstLocalOllama() {
        String systemPrompt = "Usa la herramienta disponible cuando te pregunten por búsquedas de hoteles.";
        List<ChatMessage> messages = List.of(
                ChatMessage.user("¿Cuántas búsquedas hay registradas para Palermo?")
        );
        ToolSpec toolSpec = new ToolSpec(
                "get_search_count",
                "Devuelve la cantidad de búsquedas de hoteles para una ciudad o barrio",
                Map.of(
                        "type", "object",
                        "properties", Map.of("city", Map.of("type", "string")),
                        "required", List.of("city")
                )
        );

        LlmReply springAiReply = springAiClient.complete(systemPrompt, messages, List.of(toolSpec));
        LlmReply openAiReply = openAiCompatibleClient.complete(systemPrompt, messages, List.of(toolSpec));

        assertThat(springAiReply.toolCalls())
                .extracting(ToolCall::name)
                .contains("get_search_count");
        assertThat(openAiReply.toolCalls())
                .extracting(ToolCall::name)
                .contains("get_search_count");

        springAiReply.toolCalls().forEach(call -> {
            assertThat(call.id()).isNotNull();
            assertThat(call.argumentsJson()).contains("Palermo");
        });
        openAiReply.toolCalls().forEach(call -> {
            assertThat(call.id()).isNotNull();
            assertThat(call.argumentsJson()).contains("Palermo");
        });
    }
}