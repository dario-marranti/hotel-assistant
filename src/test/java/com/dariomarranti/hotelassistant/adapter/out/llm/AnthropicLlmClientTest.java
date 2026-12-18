package com.dariomarranti.hotelassistant.adapter.out.llm;

import com.dariomarranti.hotelassistant.application.LlmUnavailableException;
import com.dariomarranti.hotelassistant.application.port.out.LlmReply;
import com.dariomarranti.hotelassistant.domain.ChatMessage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.http.HttpMethod.POST;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class AnthropicLlmClientTest {

    private static final List<ChatMessage> MESSAGES =
            List.of(new ChatMessage(ChatMessage.Role.USER, "hola"));

    private MockRestServiceServer server;
    private AnthropicLlmClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://localhost");
        server = MockRestServiceServer.bindTo(builder).build();
        client = new AnthropicLlmClient(builder.build(), props("test-key"));
    }

    private static LlmProperties props(String apiKey) {
        return new LlmProperties("anthropic", apiKey, "test-model", "http://localhost", 256,
                Duration.ofSeconds(1), Duration.ofSeconds(1));
    }

    @Test
    void sendsTheExpectedRequestAndParsesTheReply() {
        server.expect(requestTo("http://localhost/v1/messages"))
                .andExpect(method(POST))
                .andExpect(header("x-api-key", "test-key"))
                .andExpect(header("anthropic-version", "2023-06-01"))
                .andExpect(jsonPath("$.model").value("test-model"))
                .andExpect(jsonPath("$.max_tokens").value(256))
                .andExpect(jsonPath("$.system").value("sistema"))
                .andExpect(jsonPath("$.messages[0].role").value("user"))
                .andExpect(jsonPath("$.messages[0].content").value("hola"))
                .andRespond(withSuccess("""
                        {"content":[{"type":"text","text":"Hola, ¿en qué te ayudo?"}],
                         "usage":{"input_tokens":10,"output_tokens":5}}
                        """, MediaType.APPLICATION_JSON));

        LlmReply reply = client.complete("sistema", MESSAGES, List.of());

        assertThat(reply.text()).isEqualTo("Hola, ¿en qué te ayudo?");
        assertThat(reply.inputTokens()).isEqualTo(10);
        assertThat(reply.outputTokens()).isEqualTo(5);
        server.verify();
    }

    @Test
    void translatesProviderErrorsIntoLlmUnavailable() {
        server.expect(requestTo("http://localhost/v1/messages")).andRespond(withServerError());

        assertThatThrownBy(() -> client.complete("sistema", MESSAGES, List.of()))
                .isInstanceOf(LlmUnavailableException.class);
    }

    @Test
    void failsClearlyWhenTheApiKeyIsMissing() {
        AnthropicLlmClient noKey = new AnthropicLlmClient(RestClient.builder().build(), props(""));

        assertThatThrownBy(() -> noKey.complete("sistema", MESSAGES, List.of()))
                .isInstanceOf(LlmUnavailableException.class)
                .hasMessageContaining("ANTHROPIC_API_KEY");
    }

    @Test
    void failsWhenTheProviderReturnsNoText() {
        server.expect(requestTo("http://localhost/v1/messages"))
                .andRespond(withSuccess("{\"content\":[],\"usage\":{\"input_tokens\":1,\"output_tokens\":0}}",
                        MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.complete("sistema", MESSAGES, List.of()))
                .isInstanceOf(LlmUnavailableException.class);
    }
}
