package com.dariomarranti.hotelassistant.eval;

import com.dariomarranti.hotelassistant.domain.RetrievedChunk;
import java.util.List;

/**
 * Un escenario de evaluación: lo que dice la persona, cómo se comporta el modelo (guion), cómo responden
 * los servicios externos (falsos) y qué se espera del sistema. Todo lo que no está en el guion ni en los
 * falsos lo ejecuta el código real: ChatService, HotelAssistantAgent, ToolExecutor, serializador y workflow.
 */
public record Scenario(
        String id,
        String category,
        String description,
        String userMessage,
        List<LlmTurn> llm,
        GatewayConfig gateway,
        CatalogConfig catalog,
        Expect expect) {

    /** Un turno del modelo: texto final o pedido de herramientas. */
    public record LlmTurn(String text, List<ToolCallSpec> toolCalls) {
    }

    public record ToolCallSpec(String name, String argumentsJson) {
    }

    public record GatewayConfig(RegisterBehavior register, CountBehavior count) {
    }

    /** throwsType: null | "unavailable" | "rejected". */
    public record RegisterBehavior(String searchId, String throwsType) {
    }

    /** mode: "found" | "pending" | "throws". */
    public record CountBehavior(String mode, long count, String throwsType) {
    }

    public record CatalogConfig(List<RetrievedChunk> chunks, boolean down) {
    }

    /** Todos los campos son opcionales: lo que es null no se verifica. */
    public record Expect(
            String replyEquals,
            List<String> replyContains,
            List<String> toolsUsed,
            Integer llmCalls,
            List<ExpectedRegister> registerCalls,
            List<String> countCalls,
            List<ExpectedCatalogCall> catalogCalls,
            List<String> modelSaw,
            List<String> modelDidNotSee,
            Integer toolsOfferedOnFirstCall,
            Integer toolsOfferedOnLastCall,
            RoleExpectation onlyInRole) {
    }

    public record ExpectedRegister(String hotelId, String checkIn, String checkOut, List<Integer> ages) {
    }

    public record ExpectedCatalogCall(String query, String hotelId, int topK, double minScore) {
    }

    /** El texto solo puede aparecer en mensajes de ese rol (p. ej. contenido no confiable solo como TOOL). */
    public record RoleExpectation(String text, String role) {
    }
}
