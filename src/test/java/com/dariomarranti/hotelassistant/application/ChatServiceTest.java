package com.dariomarranti.hotelassistant.application;

import com.dariomarranti.hotelassistant.application.port.out.LlmReply;
import com.dariomarranti.hotelassistant.domain.ChatMessage;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ChatServiceTest {

    @Test
    void sendsSystemPromptAndUserMessageToTheLlmPort() {
        AtomicReference<String> system = new AtomicReference<>();
        AtomicReference<List<ChatMessage>> sent = new AtomicReference<>();
        ChatService service = new ChatService((systemPrompt, messages) -> {
            system.set(systemPrompt);
            sent.set(messages);
            return new LlmReply("Hola", 12, 3);
        });

        LlmReply reply = service.chat("¿Tienen pileta?");

        assertThat(reply.text()).isEqualTo("Hola");
        assertThat(system.get()).isEqualTo(ChatService.SYSTEM_PROMPT);
        assertThat(sent.get()).containsExactly(new ChatMessage(ChatMessage.Role.USER, "¿Tienen pileta?"));
    }

    @Test
    void propagatesLlmFailures() {
        ChatService service = new ChatService((systemPrompt, messages) -> {
            throw new LlmUnavailableException("caído", null);
        });

        assertThatThrownBy(() -> service.chat("hola")).isInstanceOf(LlmUnavailableException.class);
    }
}
