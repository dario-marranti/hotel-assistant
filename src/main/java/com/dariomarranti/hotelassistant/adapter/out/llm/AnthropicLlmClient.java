package com.dariomarranti.hotelassistant.adapter.out.llm;

import com.dariomarranti.hotelassistant.application.LlmUnavailableException;
import com.dariomarranti.hotelassistant.application.port.out.LlmClient;
import com.dariomarranti.hotelassistant.application.port.out.LlmReply;
import com.dariomarranti.hotelassistant.domain.ChatMessage;
import com.dariomarranti.hotelassistant.domain.ToolSpec;
import com.fasterxml.jackson.annotation.JsonProperty;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** Adaptador de salida: habla con la API de mensajes de Anthropic por HTTP. */
public class AnthropicLlmClient implements LlmClient {

    private static final String ANTHROPIC_VERSION = "2023-06-01";

    private final RestClient restClient;
    private final LlmProperties props;

    public AnthropicLlmClient(RestClient restClient, LlmProperties props) {
        this.restClient = restClient;
        this.props = props;
    }

    @Override
    public LlmReply complete(String systemPrompt, List<ChatMessage> messages, List<ToolSpec> tools) {
        if (props.apiKey() == null || props.apiKey().isBlank()) {
            throw new LlmUnavailableException("ANTHROPIC_API_KEY no está configurada", null);
        }
        if (tools != null && !tools.isEmpty()) {
            throw new UnsupportedOperationException("AnthropicLlmClient aún no soporta tool calling");
        }

        Map<String, Object> body = Map.of(
                "model", props.model(),
                "max_tokens", props.maxTokens(),
                "system", systemPrompt,
                "messages", messages.stream()
                        .map(m -> Map.of("role", m.role().name().toLowerCase(), "content", m.content()))
                        .toList());

        AnthropicResponse response;
        try {
            response = restClient.post()
                    .uri("/v1/messages")
                    .header("x-api-key", props.apiKey())
                    .header("anthropic-version", ANTHROPIC_VERSION)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(AnthropicResponse.class);
        } catch (RestClientException e) {
            throw new LlmUnavailableException("Falló la llamada al proveedor de LLM", e);
        }

        if (response == null || response.content() == null) {
            throw new LlmUnavailableException("Respuesta vacía del proveedor de LLM", null);
        }
        String text = response.content().stream()
                .filter(block -> "text".equals(block.type()))
                .map(Block::text)
                .collect(Collectors.joining());
        if (text.isBlank()) {
            throw new LlmUnavailableException("El proveedor no devolvió texto", null);
        }
        int in = response.usage() == null ? 0 : response.usage().inputTokens();
        int out = response.usage() == null ? 0 : response.usage().outputTokens();
        return new LlmReply(text, in, out);
    }

    record AnthropicResponse(List<Block> content, Usage usage) { }

    record Block(String type, String text) { }

    record Usage(@JsonProperty("input_tokens") int inputTokens,
                 @JsonProperty("output_tokens") int outputTokens) { }
}