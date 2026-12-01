package com.dariomarranti.hotelassistant.adapter.out.llm;

import com.dariomarranti.hotelassistant.application.LlmUnavailableException;
import com.dariomarranti.hotelassistant.application.port.out.LlmReply;
import com.dariomarranti.hotelassistant.domain.ChatMessage;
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
import static org.springframework.test.web.client.match.MockRestRequestMatchers.headerDoesNotExist;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

class OpenAiCompatibleLlmClientTest {

    private static final List<ChatMessage> MESSAGES =
            List.of(new ChatMessage(ChatMessage.Role.USER, "hola"));

    private static final String OK_RESPONSE = """
            {"choices":[{"message":{"role":"assistant","content":"Hola, ¿en qué te ayudo?"}}],
             "usage":{"prompt_tokens":10,"completion_tokens":5}}
            """;

    private static LlmProperties props(String apiKey) {
        return new LlmProperties("openai-compatible", apiKey, "test-model", "http://localhost", 256,
                Duration.ofSeconds(1), Duration.ofSeconds(1));
    }

    private record Fixture(MockRestServiceServer server, OpenAiCompatibleLlmClient client) { }

    private static Fixture fixture(String apiKey) {
        RestClient.Builder builder = RestClient.builder().baseUrl("http://localhost");
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        return new Fixture(server, new OpenAiCompatibleLlmClient(builder.build(), props(apiKey)));
    }

    @Test
    void sendsSystemAndUserMessagesAndParsesTheReply() {
        Fixture f = fixture("");
        f.server().expect(requestTo("http://localhost/chat/completions"))
                .andExpect(method(POST))
                .andExpect(headerDoesNotExist("Authorization"))
                .andExpect(jsonPath("$.model").value("test-model"))
                .andExpect(jsonPath("$.messages[0].role").value("system"))
                .andExpect(jsonPath("$.messages[0].content").value("sistema"))
                .andExpect(jsonPath("$.messages[1].role").value("user"))
                .andExpect(jsonPath("$.messages[1].content").value("hola"))
                .andRespond(withSuccess(OK_RESPONSE, MediaType.APPLICATION_JSON));

        LlmReply reply = f.client().complete("sistema", MESSAGES);

        assertThat(reply.text()).isEqualTo("Hola, ¿en qué te ayudo?");
        assertThat(reply.inputTokens()).isEqualTo(10);
        assertThat(reply.outputTokens()).isEqualTo(5);
        f.server().verify();
    }

    @Test
    void sendsBearerTokenWhenAnApiKeyIsConfigured() {
        Fixture f = fixture("secreta");
        f.server().expect(requestTo("http://localhost/chat/completions"))
                .andExpect(header("Authorization", "Bearer secreta"))
                .andRespond(withSuccess(OK_RESPONSE, MediaType.APPLICATION_JSON));

        assertThat(f.client().complete("sistema", MESSAGES).text()).isNotBlank();
        f.server().verify();
    }

    @Test
    void translatesProviderErrorsIntoLlmUnavailable() {
        Fixture f = fixture("");
        f.server().expect(requestTo("http://localhost/chat/completions")).andRespond(withServerError());

        assertThatThrownBy(() -> f.client().complete("sistema", MESSAGES))
                .isInstanceOf(LlmUnavailableException.class);
    }

    @Test
    void failsWhenThereAreNoChoices() {
        Fixture f = fixture("");
        f.server().expect(requestTo("http://localhost/chat/completions"))
                .andRespond(withSuccess("{\"choices\":[]}", MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> f.client().complete("sistema", MESSAGES))
                .isInstanceOf(LlmUnavailableException.class);
    }
}
