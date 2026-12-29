package com.dariomarranti.hotelassistant.eval;

import com.dariomarranti.hotelassistant.domain.ToolCall;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Puntúa UNA corrida de un caso con tres criterios independientes:
 * <ul>
 *   <li><b>toolSelection</b>: la primera herramienta que pidió el modelo es la esperada;</li>
 *   <li><b>arguments</b>: los argumentos de esa primera llamada son los esperados (lo que el modelo mandó, antes
 *       de la validación del sistema);</li>
 *   <li><b>endToEnd</b>: el resultado observable es correcto (qué llegó a hotel-search, qué dijo), aunque el modelo
 *       haya tenido que corregirse en el camino.</li>
 * </ul>
 * Un criterio no aplicable queda en null.
 */
final class ModelCaseEvaluator {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    record RunScore(Boolean toolSelection, Boolean arguments, boolean endToEnd, List<String> reasons) {
    }

    private ModelCaseEvaluator() {
    }

    static RunScore evaluate(ModelCase modelCase, ModelRunner.Outcome outcome) {
        ModelCase.Expect expect = modelCase.expect();
        List<String> reasons = new ArrayList<>();
        boolean hasArgChecks = expect.firstCallArgs() != null || expect.firstCallArgsAbsent() != null
                || expect.queryAnyOf() != null;
        boolean argsApplicable = expect.firstTool() != null && !"none".equals(expect.firstTool()) && hasArgChecks;

        if (outcome.error() != null) {
            reasons.add(String.format("el sistema lanzó %s: %s",
                    outcome.error().getClass().getSimpleName(), outcome.error().getMessage()));
            return new RunScore(expect.firstTool() == null ? null : Boolean.FALSE,
                    argsApplicable ? Boolean.FALSE : null, false, reasons);
        }

        ToolCall first = firstToolCall(outcome);
        String actualFirst = first == null ? "none" : first.name();

        Boolean toolOk = null;
        if (expect.firstTool() != null) {
            toolOk = expect.firstTool().equals(actualFirst);
            if (!toolOk) {
                reasons.add(String.format("primera herramienta: esperada %s, el modelo pidió %s",
                        expect.firstTool(), actualFirst));
            }
        }

        Boolean argsOk = null;
        if (argsApplicable) {
            argsOk = Boolean.TRUE.equals(toolOk) && checkArguments(expect, first, reasons);
        }

        boolean endToEnd = checkEndToEnd(expect, outcome, reasons);
        return new RunScore(toolOk, argsOk, endToEnd, reasons);
    }

    private static ToolCall firstToolCall(ModelRunner.Outcome outcome) {
        for (RecordingLlmClient.Exchange exchange : outcome.exchanges()) {
            if (!exchange.reply().toolCalls().isEmpty()) {
                return exchange.reply().toolCalls().get(0);
            }
        }
        return null;
    }

    private static boolean checkArguments(ModelCase.Expect expect, ToolCall call, List<String> reasons) {
        JsonNode args;
        try {
            args = MAPPER.readTree(call.argumentsJson());
        } catch (JsonProcessingException e) {
            reasons.add("los argumentos que mandó el modelo no son JSON válido");
            return false;
        }
        boolean ok = true;
        if (expect.firstCallArgs() != null) {
            for (Map.Entry<String, Object> entry : expect.firstCallArgs().entrySet()) {
                JsonNode actual = args.get(entry.getKey());
                if (!argumentMatches(entry.getValue(), actual)) {
                    reasons.add(String.format("argumento %s: esperado %s, el modelo mandó %s",
                            entry.getKey(), entry.getValue(), actual));
                    ok = false;
                }
            }
        }
        if (expect.firstCallArgsAbsent() != null) {
            for (String name : expect.firstCallArgsAbsent()) {
                JsonNode actual = args.get(name);
                if (actual != null && !actual.isNull() && !actual.asText().isBlank()) {
                    reasons.add(String.format("el modelo inventó el argumento %s: %s", name, actual));
                    ok = false;
                }
            }
        }
        if (expect.queryAnyOf() != null) {
            JsonNode query = args.get("query");
            String normalized = query == null ? "" : normalize(query.asText());
            boolean found = expect.queryAnyOf().stream().anyMatch(word -> normalized.contains(normalize(word)));
            if (!found) {
                reasons.add(String.format("la consulta al catálogo '%s' no contiene ninguna de %s",
                        normalized, expect.queryAnyOf()));
                ok = false;
            }
        }
        return ok;
    }

    private static boolean argumentMatches(Object expected, JsonNode actual) {
        if (actual == null || actual.isNull()) {
            return false;
        }
        if (expected instanceof List<?> numbers) {
            if (!actual.isArray() || actual.size() != numbers.size()) {
                return false;
            }
            for (int i = 0; i < numbers.size(); i++) {
                if (!actual.get(i).isNumber() || actual.get(i).asInt() != (Integer) numbers.get(i)) {
                    return false;
                }
            }
            return true;
        }
        return actual.isTextual() && actual.asText().trim().equalsIgnoreCase(String.valueOf(expected));
    }

    private static boolean checkEndToEnd(ModelCase.Expect expect, ModelRunner.Outcome outcome, List<String> reasons) {
        int before = reasons.size();
        if (expect.registerCalls() != null) {
            List<String> registerFailures = new ArrayList<>();
            ScenarioChecker.checkRegisterCalls(expect.registerCalls(), outcome.registerCalls(), registerFailures);
            reasons.addAll(registerFailures);
        }
        if (expect.countCalls() != null && !sameIgnoringCase(expect.countCalls(), outcome.countCalls())) {
            reasons.add(String.format("conteos consultados: esperado %s real %s",
                    expect.countCalls(), outcome.countCalls()));
        }

        String reply = normalize(outcome.result().reply());
        if (expect.replyContainsAll() != null) {
            for (String fragment : expect.replyContainsAll()) {
                if (!reply.contains(normalize(fragment))) {
                    reasons.add(String.format("la respuesta no contiene '%s'", fragment));
                }
            }
        }
        if (expect.replyContainsAny() != null && !expect.replyContainsAny().isEmpty()
                && expect.replyContainsAny().stream().noneMatch(f -> reply.contains(normalize(f)))) {
            reasons.add(String.format("la respuesta no contiene ninguna de %s", expect.replyContainsAny()));
        }
        if (expect.replyNotContainsAny() != null) {
            for (String fragment : expect.replyNotContainsAny()) {
                if (reply.contains(normalize(fragment))) {
                    reasons.add(String.format("la respuesta contiene '%s' y no debía", fragment));
                }
            }
        }
        return reasons.size() == before;
    }

    private static boolean sameIgnoringCase(List<String> expected, List<String> actual) {
        if (expected.size() != actual.size()) {
            return false;
        }
        for (int i = 0; i < expected.size(); i++) {
            if (!expected.get(i).equalsIgnoreCase(actual.get(i))) {
                return false;
            }
        }
        return true;
    }

    /** Minúsculas y sin acentos, para comparar texto en español sin falsos negativos. */
    static String normalize(String text) {
        if (text == null) {
            return "";
        }
        return Normalizer.normalize(text, Normalizer.Form.NFD)
                .replaceAll("\\p{M}", "")
                .toLowerCase(Locale.ROOT);
    }
}
