package com.dariomarranti.hotelassistant.application.port.out;

import com.dariomarranti.hotelassistant.domain.ToolCall;

import java.util.List;

/** Respuesta del modelo: texto final, o un pedido de ejecutar herramientas (o ambos). */
public record LlmReply(String text, List<ToolCall> toolCalls, int inputTokens, int outputTokens) {

    public LlmReply {
        toolCalls = toolCalls == null ? List.of() : List.copyOf(toolCalls);
    }

    public LlmReply(String text, int inputTokens, int outputTokens) {
        this(text, List.of(), inputTokens, outputTokens);
    }
}
