package com.dariomarranti.hotelassistant.adapter.out.llm;

import com.dariomarranti.hotelassistant.adapter.out.llm.springai.SpringAiMessageMapper;
import com.dariomarranti.hotelassistant.domain.ChatMessage;
import com.dariomarranti.hotelassistant.domain.ToolCall;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.messages.UserMessage;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SpringAiMessageMapperTest {

    private final SpringAiMessageMapper mapper = new SpringAiMessageMapper();

    @Test
    void mapsSystemUserAssistantToolCallsAndToolResponse() {
        ToolCall toolCall = new ToolCall("call-1", "get_search_count", "{\"city\":\"CABA\"}");
        List<ChatMessage> messages = List.of(
                ChatMessage.user("¿Cuántas búsquedas hay?"),
                ChatMessage.assistantToolCalls("", List.of(toolCall)),
                ChatMessage.toolResult("call-1", "{\"count\":3}")
        );

        List<Message> result = mapper.toSpringMessages("Eres un asistente de hoteles", messages);

        assertThat(result).hasSize(4);
        assertThat(result.get(0)).isInstanceOf(SystemMessage.class);
        assertThat(result.get(1)).isInstanceOf(UserMessage.class);

        ToolResponseMessage toolResponseMessage = (ToolResponseMessage) result.get(3);
        List<ToolResponseMessage.ToolResponse> responses = toolResponseMessage.getResponses();
        assertThat(responses).hasSize(1);
        assertThat(responses.get(0).id()).isEqualTo("call-1");
        assertThat(responses.get(0).name()).isEqualTo("get_search_count");
        assertThat(responses.get(0).responseData()).isEqualTo("{\"count\":3}");
    }

    @Test
    void rejectsToolMessageWithoutPriorAssistantToolCall() {
        List<ChatMessage> messages = List.of(ChatMessage.toolResult("missing-id", "{}"));

        assertThatThrownBy(() -> mapper.toSpringMessages("system", messages))
                .isInstanceOf(IllegalArgumentException.class);
    }
}