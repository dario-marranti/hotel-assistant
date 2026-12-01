package com.dariomarranti.hotelassistant.adapter.out.llm;

import com.dariomarranti.hotelassistant.application.LlmUnavailableException;
import com.dariomarranti.hotelassistant.application.port.out.LlmClient;
import com.dariomarranti.hotelassistant.application.port.out.LlmReply;
import com.dariomarranti.hotelassistant.domain.ChatMessage;
import com.fasterxml.jackson.annotation.JsonProperty;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Adaptador para cualquier servidor que exponga POST {baseUrl}/chat/completions con el
 * formato de OpenAI: Ollama (local, sin API key)
 */
public class OpenAiCompatibleLlmClient implements LlmClient {

    private final RestClient restClient;
    private final LlmProperties props;

    public OpenAiCompatibleLlmClient(RestClient restClient, LlmProperties props) {
        this.restClient = restClient;
        this.props = props;
    }

    @Override
    public LlmReply complete(String systemPrompt, List<ChatMessage> messages) {
        List<Map<String, String>> all = new ArrayList<>();
        all.add(Map.of("role", "system", "content", systemPrompt));
        messages.forEach(m -> all.add(
                Map.of("role", m.role().name().toLowerCase(), "content", m.content())));

        Map<String, Object> body = Map.of(
                "model", props.model(),
                "max_tokens", props.maxTokens(),
                "messages", all);

        ChatCompletion response;
        try {
            RestClient.RequestBodySpec request = restClient.post()
                    .uri("/chat/completions")
                    .contentType(MediaType.APPLICATION_JSON);
            if (props.apiKey() != null && !props.apiKey().isBlank()) {
                request = request.header("Authorization", "Bearer " + props.apiKey());
            }
            response = request.body(body).retrieve().body(ChatCompletion.class);
        } catch (RestClientException e) {
            throw new LlmUnavailableException("Falló la llamada al proveedor de LLM", e);
        }

        if (response == null || response.choices() == null || response.choices().isEmpty()
                || response.choices().get(0).message() == null) {
            throw new LlmUnavailableException("Respuesta vacía del proveedor de LLM", null);
        }
        String text = response.choices().get(0).message().content();
        if (text == null || text.isBlank()) {
            throw new LlmUnavailableException("El proveedor no devolvió texto", null);
        }
        int in = response.usage() == null ? 0 : response.usage().promptTokens();
        int out = response.usage() == null ? 0 : response.usage().completionTokens();
        return new LlmReply(text, in, out);
    }

    record ChatCompletion(List<Choice> choices, Usage usage) { }

    record Choice(Message message) { }

    record Message(String content) { }

    record Usage(@JsonProperty("prompt_tokens") int promptTokens,
                 @JsonProperty("completion_tokens") int completionTokens) { }
}
