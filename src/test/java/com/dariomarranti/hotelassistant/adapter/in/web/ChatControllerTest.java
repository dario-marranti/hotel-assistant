package com.dariomarranti.hotelassistant.adapter.in.web;

import com.dariomarranti.hotelassistant.application.ChatResult;
import com.dariomarranti.hotelassistant.application.ChatService;
import com.dariomarranti.hotelassistant.application.LlmUnavailableException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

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
    void returnsTheAssistantReplyAndTheToolsUsed() throws Exception {
        when(chatService.chat("hola")).thenReturn(
                new ChatResult("¡Hola!", 10, 4, List.of("register_search")));

        mvc.perform(post("/api/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"hola\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reply").value("¡Hola!"))
                .andExpect(jsonPath("$.inputTokens").value(10))
                .andExpect(jsonPath("$.outputTokens").value(4))
                .andExpect(jsonPath("$.toolsUsed[0]").value("register_search"));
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
