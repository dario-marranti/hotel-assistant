package com.dariomarranti.hotelassistant.application;

import com.dariomarranti.hotelassistant.application.port.out.LlmClient;
import com.dariomarranti.hotelassistant.application.port.out.LlmReply;
import com.dariomarranti.hotelassistant.domain.ChatMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.List;

@Service
public class ChatService {

    static final String SYSTEM_PROMPT = """
            Sos un asistente de una plataforma de búsqueda de hoteles.
            Respondé en español, de forma breve y clara.
            Si no tenés información suficiente para responder, decilo en lugar de inventar datos.
            """;

    private static final Logger log = LoggerFactory.getLogger(ChatService.class);

    private final LlmClient llmClient;

    public ChatService(LlmClient llmClient) {
        this.llmClient = llmClient;
    }

    public LlmReply chat(String userMessage) {
        long start = System.nanoTime();
        LlmReply reply = llmClient.complete(
                SYSTEM_PROMPT,
                List.of(new ChatMessage(ChatMessage.Role.USER, userMessage)));
        long latencyMs = Duration.ofNanos(System.nanoTime() - start).toMillis();
        log.info("llm_call inputTokens={} outputTokens={} latencyMs={}",
                reply.inputTokens(), reply.outputTokens(), latencyMs);
        return reply;
    }
}
