package com.dariomarranti.hotelassistant.adapter.out.llm;

import com.dariomarranti.hotelassistant.application.LlmUnavailableException;
import com.dariomarranti.hotelassistant.application.port.out.LlmReply;
import com.dariomarranti.hotelassistant.domain.ChatMessage;
import com.dariomarranti.hotelassistant.domain.ToolCall;
import com.dariomarranti.hotelassistant.domain.ToolSpec;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.http.HttpMethod.POST;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.headerDoesNotExist;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class OpenAiCompatibleLlmClientTest {

    private static final String URL = "http://localhost/chat/completions";
    private static final List<ChatMessage> USER_HOLA = List.of(ChatMessage.user("hola"));
    private static final ToolSpec COUNT_TOOL = new ToolSpec("get_search_count", "Cuenta búsquedas",
            Map.of("type", "object", "properties", Map.of("searchId", Map.of("type", "string"))));

    private static final String TEXT_RESPONSE = """
            {"choices":[{"message":{"role":"assistant","content":"Hola, ¿en qué te ayudo?"}}],
             "usage":{"prompt_tokens":10,"completion_tokens":5}}
            """;

    private static final String TOOL_CALL_RESPONSE =
            "{\"choices\":[{\"message\":{\"role\":\"assistant\",\"content\":\"\",\"tool_calls\":["
                    + "{\"id\":\"call_1\",\"type\":\"function\",\"function\":{\"name\":\"get_search_count\","
                    + "\"arguments\":\"{\\\"searchId\\\":\\\"x\\\"}\"}}]}}],"
                    + "\"usage\":{\"prompt_tokens\":20,\"completion_tokens\":8}}";

    private record Fixture(MockRestServiceServer server, OpenAiCompatibleLlmClient client) { }

    private static Fixture fixture(String apiKey) {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://localhost");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        LlmProperties props = new LlmProperties("openai-compatible", apiKey, "test-model", "http://localhost",
                256, Duration.ofSeconds(1), Duration.ofSeconds(1));
        return new Fixture(server, new OpenAiCompatibleLlmClient(builder.build(), props));
    }

    @Test
    void sendsSystemAndUserMessagesWithoutToolsAndParsesTheReply() {
        Fixture f = fixture("");
        f.server().expect(requestTo(URL))
                .andExpect(method(POST))
                .andExpect(headerDoesNotExist("Authorization"))
                .andExpect(jsonPath("$.model").value("test-model"))
                .andExpect(jsonPath("$.messages[0].role").value("system"))
                .andExpect(jsonPath("$.messages[0].content").value("sistema"))
                .andExpect(jsonPath("$.messages[1].role").value("user"))
                .andExpect(jsonPath("$.messages[1].content").value("hola"))
                .andExpect(jsonPath("$.tools").doesNotExist())
                .andRespond(withSuccess(TEXT_RESPONSE, MediaType.APPLICATION_JSON));

        LlmReply reply = f.client().complete("sistema", USER_HOLA, List.of());

        assertThat(reply.text()).isEqualTo("Hola, ¿en qué te ayudo?");
        assertThat(reply.toolCalls()).isEmpty();
        assertThat(reply.inputTokens()).isEqualTo(10);
        assertThat(reply.outputTokens()).isEqualTo(5);
        f.server().verify();
    }

    @Test
    void sendsBearerTokenWhenAnApiKeyIsConfigured() {
        Fixture f = fixture("secreta");
        f.server().expect(requestTo(URL))
                .andExpect(header("Authorization", "Bearer secreta"))
                .andRespond(withSuccess(TEXT_RESPONSE, MediaType.APPLICATION_JSON));

        assertThat(f.client().complete("sistema", USER_HOLA, List.of()).text()).isNotBlank();
        f.server().verify();
    }

    @Test
    void sendsToolSpecsAndParsesToolCalls() {
        Fixture f = fixture("");
        f.server().expect(requestTo(URL))
                .andExpect(jsonPath("$.tools[0].type").value("function"))
                .andExpect(jsonPath("$.tools[0].function.name").value("get_search_count"))
                .andExpect(jsonPath("$.tools[0].function.parameters.type").value("object"))
                .andRespond(withSuccess(TOOL_CALL_RESPONSE, MediaType.APPLICATION_JSON));

        LlmReply reply = f.client().complete("sistema", USER_HOLA, List.of(COUNT_TOOL));

        assertThat(reply.text()).isEmpty();
        assertThat(reply.toolCalls()).hasSize(1);
        assertThat(reply.toolCalls().get(0).id()).isEqualTo("call_1");
        assertThat(reply.toolCalls().get(0).name()).isEqualTo("get_search_count");
        assertThat(reply.toolCalls().get(0).argumentsJson()).isEqualTo("{\"searchId\":\"x\"}");
        assertThat(reply.inputTokens()).isEqualTo(20);
        f.server().verify();
    }

    @Test
    void serializesAssistantToolCallsAndToolResultsInTheConversation() {
        Fixture f = fixture("");
        List<ChatMessage> conversation = List.of(
                ChatMessage.user("¿cuántas veces?"),
                ChatMessage.assistantToolCalls("", List.of(
                        new ToolCall("call_1", "get_search_count", "{\"searchId\":\"x\"}"))),
                ChatMessage.toolResult("call_1", "{\"count\":2}"));
        f.server().expect(requestTo(URL))
                .andExpect(jsonPath("$.messages[2].role").value("assistant"))
                .andExpect(jsonPath("$.messages[2].tool_calls[0].id").value("call_1"))
                .andExpect(jsonPath("$.messages[2].tool_calls[0].type").value("function"))
                .andExpect(jsonPath("$.messages[2].tool_calls[0].function.name").value("get_search_count"))
                .andExpect(jsonPath("$.messages[2].tool_calls[0].function.arguments").value("{\"searchId\":\"x\"}"))
                .andExpect(jsonPath("$.messages[3].role").value("tool"))
                .andExpect(jsonPath("$.messages[3].tool_call_id").value("call_1"))
                .andExpect(jsonPath("$.messages[3].content").value("{\"count\":2}"))
                .andRespond(withSuccess(TEXT_RESPONSE, MediaType.APPLICATION_JSON));

        f.client().complete("sistema", conversation, List.of(COUNT_TOOL));

        f.server().verify();
    }

    @Test
    void acceptsToolArgumentsSentAsAJsonObject() {
        Fixture f = fixture("");
        String response = "{\"choices\":[{\"message\":{\"content\":null,\"tool_calls\":["
                + "{\"id\":\"call_9\",\"function\":{\"name\":\"get_search_count\","
                + "\"arguments\":{\"searchId\":\"x\"}}}]}}]}";
        f.server().expect(requestTo(URL)).andRespond(withSuccess(response, MediaType.APPLICATION_JSON));

        LlmReply reply = f.client().complete("sistema", USER_HOLA, List.of(COUNT_TOOL));

        assertThat(reply.toolCalls().get(0).argumentsJson()).isEqualTo("{\"searchId\":\"x\"}");
        assertThat(reply.inputTokens()).isZero();
    }

    @Test
    void generatesAnIdWhenTheModelOmitsIt() {
        Fixture f = fixture("");
        String response = "{\"choices\":[{\"message\":{\"tool_calls\":["
                + "{\"function\":{\"name\":\"get_search_count\",\"arguments\":\"{}\"}}]}}]}";
        f.server().expect(requestTo(URL)).andRespond(withSuccess(response, MediaType.APPLICATION_JSON));

        LlmReply reply = f.client().complete("sistema", USER_HOLA, List.of(COUNT_TOOL));

        assertThat(reply.toolCalls().get(0).id()).isEqualTo("call_0");
    }

    @Test
    void translatesProviderErrorsIntoLlmUnavailable() {
        Fixture f = fixture("");
        f.server().expect(requestTo(URL)).andRespond(withServerError());

        assertThatThrownBy(() -> f.client().complete("sistema", USER_HOLA, List.of()))
                .isInstanceOf(LlmUnavailableException.class);
    }

    @Test
    void failsWhenThereAreNoChoices() {
        Fixture f = fixture("");
        f.server().expect(requestTo(URL))
                .andRespond(withSuccess("{\"choices\":[]}", MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> f.client().complete("sistema", USER_HOLA, List.of()))
                .isInstanceOf(LlmUnavailableException.class);
    }

    @Test
    void failsWhenThereIsNeitherTextNorToolCalls() {
        Fixture f = fixture("");
        f.server().expect(requestTo(URL))
                .andRespond(withSuccess("{\"choices\":[{\"message\":{\"content\":\"\"}}]}", MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> f.client().complete("sistema", USER_HOLA, List.of()))
                .isInstanceOf(LlmUnavailableException.class);
    }
}
