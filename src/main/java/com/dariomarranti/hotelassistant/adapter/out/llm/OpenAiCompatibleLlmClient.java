package com.dariomarranti.hotelassistant.adapter.out.llm;

import com.dariomarranti.hotelassistant.application.LlmUnavailableException;
import com.dariomarranti.hotelassistant.application.port.out.LlmClient;
import com.dariomarranti.hotelassistant.application.port.out.LlmReply;
import com.dariomarranti.hotelassistant.domain.ChatMessage;
import com.dariomarranti.hotelassistant.domain.ToolCall;
import com.dariomarranti.hotelassistant.domain.ToolSpec;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Adaptador para cualquier servidor que exponga POST {baseUrl}/chat/completions con el
 * formato de OpenAI: Ollama (local, sin API key), OpenAI, Groq, etc. Soporta tool calling.
 */
public class OpenAiCompatibleLlmClient implements LlmClient {

    private final RestClient restClient;
    private final LlmProperties props;

    public OpenAiCompatibleLlmClient(RestClient restClient, LlmProperties props) {
        this.restClient = restClient;
        this.props = props;
    }

    @Override
    public LlmReply complete(String systemPrompt, List<ChatMessage> messages, List<ToolSpec> tools) {
        List<Map<String, Object>> wireMessages = new ArrayList<>();
        wireMessages.add(map("role", "system", "content", systemPrompt));
        messages.forEach(m -> wireMessages.add(toWire(m)));

        Map<String, Object> body = map(
                "model", props.model(),
                "max_tokens", props.maxTokens(),
                "messages", wireMessages);
        if (!tools.isEmpty()) {
            body.put("tools", tools.stream()
                    .map(t -> map("type", "function",
                            "function", map("name", t.name(),
                                    "description", t.description(),
                                    "parameters", t.parameters())))
                    .toList());
        }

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
        Message message = response.choices().get(0).message();

        List<ToolCall> toolCalls = new ArrayList<>();
        if (message.toolCalls() != null) {
            int index = 0;
            for (WireToolCall call : message.toolCalls()) {
                if (call.function() == null || call.function().name() == null || call.function().name().isBlank()) {
                    throw new LlmUnavailableException("El modelo devolvió una llamada a herramienta sin nombre", null);
                }
                String id = (call.id() == null || call.id().isBlank()) ? "call_" + index : call.id();
                JsonNode args = call.function().arguments();
                String argumentsJson = args == null || args.isNull() ? "{}"
                        : args.isTextual() ? args.asText() : args.toString();
                toolCalls.add(new ToolCall(id, call.function().name(), argumentsJson));
                index++;
            }
        }

        String text = message.content() == null ? "" : message.content();
        if (toolCalls.isEmpty() && text.isBlank()) {
            throw new LlmUnavailableException("El proveedor no devolvió texto", null);
        }
        int in = response.usage() == null ? 0 : response.usage().promptTokens();
        int out = response.usage() == null ? 0 : response.usage().completionTokens();
        return new LlmReply(text, toolCalls, in, out);
    }

    private static Map<String, Object> toWire(ChatMessage m) {
        return switch (m.role()) {
            case USER -> map("role", "user", "content", m.content());
            case TOOL -> map("role", "tool", "tool_call_id", m.toolCallId(), "content", m.content());
            case ASSISTANT -> {
                Map<String, Object> message = map("role", "assistant",
                        "content", m.content() == null ? "" : m.content());
                if (!m.toolCalls().isEmpty()) {
                    message.put("tool_calls", m.toolCalls().stream()
                            .map(tc -> map("id", tc.id(), "type", "function",
                                    "function", map("name", tc.name(), "arguments", tc.argumentsJson())))
                            .toList());
                }
                yield message;
            }
        };
    }

    private static Map<String, Object> map(Object... keyValues) {
        Map<String, Object> result = new LinkedHashMap<>();
        for (int i = 0; i < keyValues.length; i += 2) {
            result.put((String) keyValues[i], keyValues[i + 1]);
        }
        return result;
    }

    record ChatCompletion(List<Choice> choices, Usage usage) { }

    record Choice(Message message) { }

    record Message(String content, @JsonProperty("tool_calls") List<WireToolCall> toolCalls) { }

    record WireToolCall(String id, WireFunction function) { }

    record WireFunction(String name, JsonNode arguments) { }

    record Usage(@JsonProperty("prompt_tokens") int promptTokens,
                 @JsonProperty("completion_tokens") int completionTokens) { }
}
