package com.dariomarranti.hotelassistant.adapter.in.web;

import com.dariomarranti.hotelassistant.application.ChatService;
import com.dariomarranti.hotelassistant.application.LlmUnavailableException;
import com.dariomarranti.hotelassistant.application.port.out.LlmReply;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ChatController.class)
class ChatControllerTest {

    @Autowired
    MockMvc mvc;

    @MockitoBean
    ChatService chatService;

    @Test
    void returnsTheAssistantReply() throws Exception {
        when(chatService.chat("hola")).thenReturn(new LlmReply("¡Hola!", 10, 4));

        mvc.perform(post("/api/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"hola\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reply").value("¡Hola!"))
                .andExpect(jsonPath("$.inputTokens").value(10))
                .andExpect(jsonPath("$.outputTokens").value(4));
    }

    @Test
    void rejectsBlankMessages() throws Exception {
        mvc.perform(post("/api/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"   \"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void rejectsMessagesOverTheLimit() throws Exception {
        String tooLong = "a".repeat(2001);
        mvc.perform(post("/api/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"" + tooLong + "\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void mapsLlmFailuresTo503ProblemDetail() throws Exception {
        when(chatService.chat("hola")).thenThrow(new LlmUnavailableException("caído", null));

        mvc.perform(post("/api/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"hola\"}"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.title").value("Servicio de IA no disponible"));
    }
}
