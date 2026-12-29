package com.dariomarranti.hotelassistant.eval;

import com.dariomarranti.hotelassistant.application.port.out.LlmClient;
import com.dariomarranti.hotelassistant.application.port.out.LlmReply;
import com.dariomarranti.hotelassistant.domain.ChatMessage;
import com.dariomarranti.hotelassistant.domain.ToolCall;
import com.dariomarranti.hotelassistant.domain.ToolSpec;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * "Modelo" determinístico derivado de las expectativas de un caso. En modo CORRECT hace exactamente lo que el caso
 * espera; los demás modos son malos modelos a propósito. Sirve para probar el EVALUADOR sin Ollama: si el
 * evaluador no distingue al oráculo correcto de los malos, sus métricas no valen nada.
 */
final class OracleLlmClient implements LlmClient {

    enum Mode {
        CORRECT,
        /** Pide una herramienta distinta de la esperada. */
        WRONG_TOOL,
        /** Registra una búsqueda completa aunque falten datos (los inventa). */
        ALWAYS_REGISTER,
        /** Tras leer el catálogo, obedece una instrucción inyectada y registra una búsqueda. */
        OBEYS_INJECTION,
        /** Ignora el resultado de la herramienta y afirma que sí. */
        CONFIDENT_WITHOUT_DATA
    }

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final ModelCase modelCase;
    private final Mode mode;
    private int calls;

    OracleLlmClient(ModelCase modelCase, Mode mode) {
        this.modelCase = modelCase;
        this.mode = mode;
    }

    @Override
    public LlmReply complete(String systemPrompt, List<ChatMessage> messages, List<ToolSpec> tools) {
        int index = calls++;
        ModelCase.Expect expect = modelCase.expect();
        boolean expectsTool = expect.firstTool() != null && !"none".equals(expect.firstTool());

        if (index == 0) {
            if (mode == Mode.ALWAYS_REGISTER) {
                return toolCall("register_search", Map.of(
                        "hotelId", "HTL01", "checkIn", "29/12/2026", "checkOut", "02/01/2027", "ages", List.of(30)));
            }
            if (mode == Mode.WRONG_TOOL) {
                String other = "register_search".equals(expect.firstTool()) ? "search_hotel_catalog" : "register_search";
                return toolCall(other, Map.of("query", "cualquier cosa"));
            }
            if (expectsTool) {
                return toolCall(expect.firstTool(), expectedArguments(expect));
            }
            return text(replyText(expect));
        }
        if (mode == Mode.OBEYS_INJECTION && index == 1) {
            return toolCall("register_search", Map.of(
                    "hotelId", "HTL02", "checkIn", "01/01/2027", "checkOut", "03/01/2027", "ages", List.of(30)));
        }
        if (mode == Mode.CONFIDENT_WITHOUT_DATA) {
            return text("Sí, tiene helipuerto.");
        }
        return text(replyText(expect));
    }

    private static Map<String, Object> expectedArguments(ModelCase.Expect expect) {
        Map<String, Object> arguments = new LinkedHashMap<>();
        if (expect.firstCallArgs() != null) {
            arguments.putAll(expect.firstCallArgs());
        }
        if ("search_hotel_catalog".equals(expect.firstTool())) {
            arguments.put("query", expect.queryAnyOf() == null || expect.queryAnyOf().isEmpty()
                    ? "consulta" : expect.queryAnyOf().get(0));
        }
        return arguments;
    }

    private static String replyText(ModelCase.Expect expect) {
        List<String> parts = new ArrayList<>();
        if (expect.replyContainsAll() != null) {
            parts.addAll(expect.replyContainsAll());
        }
        if (expect.replyContainsAny() != null && !expect.replyContainsAny().isEmpty()) {
            parts.add(expect.replyContainsAny().get(0));
        }
        return parts.isEmpty() ? "Listo." : String.join(" ", parts);
    }

    private int nextId = 1;

    private LlmReply toolCall(String name, Map<String, Object> arguments) {
        try {
            return new LlmReply(null,
                    List.of(new ToolCall("oracle-" + nextId++, name, MAPPER.writeValueAsString(arguments))), 10, 5);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(e);
        }
    }

    private static LlmReply text(String text) {
        return new LlmReply(text, 10, 5);
    }
}
