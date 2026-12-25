package com.dariomarranti.hotelassistant.adapter.out.llm;

import com.dariomarranti.hotelassistant.adapter.out.llm.springai.SpringAiLlmAdapter;
import com.dariomarranti.hotelassistant.adapter.out.llm.springai.SpringAiMessageMapper;
import com.dariomarranti.hotelassistant.adapter.out.llm.springai.SpringAiToolMapper;
import com.dariomarranti.hotelassistant.application.LlmUnavailableException;
import com.dariomarranti.hotelassistant.application.port.out.LlmReply;
import com.dariomarranti.hotelassistant.domain.ChatMessage;
import com.dariomarranti.hotelassistant.domain.ToolCall;
import com.dariomarranti.hotelassistant.domain.ToolSpec;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.metadata.ChatResponseMetadata;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.tool.ToolCallback;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SpringAiLlmAdapterTest {

    @Mock
    private ChatModel chatModel;

    private SpringAiMessageMapper messageMapper;
    private SpringAiToolMapper toolMapper;
    private ToolCallingChatOptions defaultOptions;
    private SpringAiLlmAdapter adapter;

    @BeforeEach
    void setUp() {
        messageMapper = new SpringAiMessageMapper();
        toolMapper = new SpringAiToolMapper(new ObjectMapper());
        defaultOptions = spy(ToolCallingChatOptions.builder().build());
        adapter = new SpringAiLlmAdapter(chatModel, messageMapper, toolMapper, defaultOptions);
    }

    @Test
    void completesTextReplyAndMapsTokenUsage() {
        AssistantMessage output = new AssistantMessage("Hoteles disponibles en CABA.");
        Generation generation = new Generation(output);
        Usage usage = mock(Usage.class);
        when(usage.getPromptTokens()).thenReturn(120);
        when(usage.getCompletionTokens()).thenReturn(45);

        ChatResponseMetadata metadata = mock(ChatResponseMetadata.class);
        when(metadata.getUsage()).thenReturn(usage);

        ChatResponse response = mock(ChatResponse.class);
        when(response.getResult()).thenReturn(generation);
        when(response.getMetadata()).thenReturn(metadata);
        when(chatModel.call(any(Prompt.class))).thenReturn(response);

        LlmReply reply = adapter.complete(
                "Eres un asistente de hoteles",
                List.of(ChatMessage.user("Busco hotel")),
                List.of()
        );

        assertThat(reply.text()).isEqualTo("Hoteles disponibles en CABA.");
        assertThat(reply.toolCalls()).isEmpty();
        assertThat(reply.inputTokens()).isEqualTo(120);
        assertThat(reply.outputTokens()).isEqualTo(45);

        ArgumentCaptor<Prompt> promptCaptor = ArgumentCaptor.forClass(Prompt.class);
        verify(chatModel).call(promptCaptor.capture());

        List<Message> instructions = promptCaptor.getValue().getInstructions();
        assertThat(instructions).hasSize(2);
        assertThat(instructions.get(0)).isInstanceOf(SystemMessage.class);
        assertThat(instructions.get(1)).isInstanceOf(UserMessage.class);

        ToolCallingChatOptions sentOptions = (ToolCallingChatOptions) promptCaptor.getValue().getOptions();
        assertThat(sentOptions.getInternalToolExecutionEnabled()).isFalse();
        assertThat(sentOptions).isNotSameAs(defaultOptions);
    }

    @Test
    void mapsToolCallsRegistersSchemaCallbacksAndBlocksAutoExecution() {
        AssistantMessage.ToolCall springToolCall = new AssistantMessage.ToolCall(
                "call-42",
                "function",
                "get_search_count",
                "{\"city\":\"Palermo\"}"
        );
        AssistantMessage output = new AssistantMessage(
                "",
                Map.of(),
                List.of(springToolCall)
        );
        Generation generation = new Generation(output);

        ChatResponseMetadata metadata = mock(ChatResponseMetadata.class);
        when(metadata.getUsage()).thenReturn(null);

        ChatResponse response = mock(ChatResponse.class);
        when(response.getResult()).thenReturn(generation);
        when(response.getMetadata()).thenReturn(metadata);
        when(chatModel.call(any(Prompt.class))).thenReturn(response);

        ToolSpec toolSpec = new ToolSpec(
                "get_search_count",
                "Devuelve cantidad de búsquedas",
                Map.of("type", "object", "properties", Map.of("city", Map.of("type", "string")))
        );

        LlmReply reply = adapter.complete(
                "Sistema",
                List.of(ChatMessage.user("¿Cuántas búsquedas hay?")),
                List.of(toolSpec)
        );

        assertThat(reply.toolCalls())
                .containsExactly(new ToolCall("call-42", "get_search_count", "{\"city\":\"Palermo\"}"));
        assertThat(reply.inputTokens()).isZero();
        assertThat(reply.outputTokens()).isZero();

        ArgumentCaptor<Prompt> promptCaptor = ArgumentCaptor.forClass(Prompt.class);
        verify(chatModel).call(promptCaptor.capture());

        ToolCallingChatOptions sentOptions = (ToolCallingChatOptions) promptCaptor.getValue().getOptions();
        assertThat(sentOptions.getInternalToolExecutionEnabled()).isFalse();
        assertThat(sentOptions.getToolCallbacks()).hasSize(1);

        ToolCallback callback = sentOptions.getToolCallbacks().get(0);
        assertThat(callback.getToolDefinition().name()).isEqualTo("get_search_count");
        assertThatThrownBy(() -> callback.call("{\"city\":\"Palermo\"}"))
                .isInstanceOf(UnsupportedOperationException.class);
    }

    @Test
    void failsWithLlmUnavailableWhenResponseIsNull() {
        when(chatModel.call(any(Prompt.class))).thenReturn(null);

        assertThatThrownBy(() -> adapter.complete("Sistema", List.of(ChatMessage.user("Hola")), null))
                .isInstanceOf(LlmUnavailableException.class);
    }

    @Test
    void translatesProviderFailuresToLlmUnavailable() {
        RuntimeException providerFailure = new RuntimeException("connection refused");
        when(chatModel.call(any(Prompt.class))).thenThrow(providerFailure);

        assertThatThrownBy(() -> adapter.complete("Sistema", List.of(ChatMessage.user("Hola")), null))
                .isInstanceOf(LlmUnavailableException.class)
                .hasCause(providerFailure);
    }
}
