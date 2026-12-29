package com.dariomarranti.hotelassistant.eval;

import com.dariomarranti.hotelassistant.domain.RetrievedChunk;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** Lee los escenarios desde JSON. Usa el árbol (JsonNode) a propósito: los errores de formato se ven claros. */
final class ScenarioLoader {

    static final String DEFAULT_SEARCH_ID = "a3f1c2d4-5e6f-7890-abcd-ef1234567890";

    record Dataset(String version, List<Scenario> scenarios) {
    }

    private ScenarioLoader() {
    }

    static Dataset load(String resourcePath) throws IOException {
        String json;
        try (InputStream in = ScenarioLoader.class.getResourceAsStream(resourcePath)) {
            if (in == null) {
                throw new IllegalStateException("No existe el dataset de evaluación: " + resourcePath);
            }
            json = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        JsonNode root = new ObjectMapper().readTree(json);
        List<Scenario> scenarios = new ArrayList<>();
        for (JsonNode node : required(root, "scenarios")) {
            scenarios.add(parseScenario(node));
        }
        return new Dataset(text(root, "version"), scenarios);
    }

    private static Scenario parseScenario(JsonNode n) {
        List<Scenario.LlmTurn> turns = new ArrayList<>();
        for (JsonNode t : required(n, "llm")) {
            List<Scenario.ToolCallSpec> calls = new ArrayList<>();
            JsonNode callsNode = t.get("toolCalls");
            if (callsNode != null) {
                for (JsonNode c : callsNode) {
                    String raw = text(c, "argumentsRaw");
                    String arguments = raw != null ? raw : required(c, "arguments").toString();
                    calls.add(new Scenario.ToolCallSpec(required(c, "name").asText(), arguments));
                }
            }
            turns.add(new Scenario.LlmTurn(text(t, "text"), calls));
        }
        return new Scenario(
                required(n, "id").asText(),
                required(n, "category").asText(),
                text(n, "description"),
                required(n, "userMessage").asText(),
                turns,
                parseGateway(n.get("gateway")),
                parseCatalog(n.get("catalog")),
                parseExpect(required(n, "expect")));
    }

    static Scenario.GatewayConfig parseGateway(JsonNode g) {
        Scenario.RegisterBehavior register = new Scenario.RegisterBehavior(DEFAULT_SEARCH_ID, null);
        Scenario.CountBehavior count = new Scenario.CountBehavior("found", 1, null);
        if (g != null) {
            JsonNode r = g.get("register");
            if (r != null) {
                String id = text(r, "searchId");
                register = new Scenario.RegisterBehavior(id != null ? id : DEFAULT_SEARCH_ID, text(r, "throws"));
            }
            JsonNode c = g.get("count");
            if (c != null) {
                String mode = text(c, "mode");
                count = new Scenario.CountBehavior(
                        mode != null ? mode : "found",
                        c.get("count") == null ? 1 : c.get("count").asLong(),
                        text(c, "throws"));
            }
        }
        return new Scenario.GatewayConfig(register, count);
    }

    static Scenario.CatalogConfig parseCatalog(JsonNode c) {
        List<RetrievedChunk> chunks = new ArrayList<>();
        boolean down = false;
        if (c != null) {
            down = c.get("down") != null && c.get("down").asBoolean();
            JsonNode chunkNodes = c.get("chunks");
            if (chunkNodes != null) {
                for (JsonNode k : chunkNodes) {
                    chunks.add(new RetrievedChunk(
                            required(k, "documentId").asText(),
                            required(k, "hotelId").asText(),
                            required(k, "category").asText(),
                            required(k, "content").asText(),
                            required(k, "score").asDouble()));
                }
            }
        }
        return new Scenario.CatalogConfig(chunks, down);
    }

    private static Scenario.Expect parseExpect(JsonNode e) {
        List<Scenario.ExpectedRegister> registers = parseRegisters(e.get("registerCalls"));
        List<Scenario.ExpectedCatalogCall> catalogCalls = null;
        if (e.get("catalogCalls") != null) {
            catalogCalls = new ArrayList<>();
            for (JsonNode c : e.get("catalogCalls")) {
                catalogCalls.add(new Scenario.ExpectedCatalogCall(
                        required(c, "query").asText(), text(c, "hotelId"),
                        required(c, "topK").asInt(), required(c, "minScore").asDouble()));
            }
        }
        Scenario.RoleExpectation role = null;
        if (e.get("onlyInRole") != null) {
            JsonNode r = e.get("onlyInRole");
            role = new Scenario.RoleExpectation(required(r, "text").asText(), required(r, "role").asText());
        }
        return new Scenario.Expect(
                text(e, "replyEquals"),
                strings(e, "replyContains"),
                strings(e, "toolsUsed"),
                integer(e, "llmCalls"),
                registers,
                strings(e, "countCalls"),
                catalogCalls,
                strings(e, "modelSaw"),
                strings(e, "modelDidNotSee"),
                integer(e, "toolsOfferedOnFirstCall"),
                integer(e, "toolsOfferedOnLastCall"),
                role);
    }

    static List<Scenario.ExpectedRegister> parseRegisters(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        List<Scenario.ExpectedRegister> registers = new ArrayList<>();
        for (JsonNode r : node) {
            List<Integer> ages = new ArrayList<>();
            for (JsonNode a : required(r, "ages")) {
                ages.add(a.asInt());
            }
            registers.add(new Scenario.ExpectedRegister(
                    required(r, "hotelId").asText(), required(r, "checkIn").asText(),
                    required(r, "checkOut").asText(), ages));
        }
        return registers;
    }

    static JsonNode required(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || value.isNull()) {
            throw new IllegalStateException(String.format("Falta el campo '%s' en %s", field, node));
        }
        return value;
    }

    static String text(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return (value == null || value.isNull()) ? null : value.asText();
    }

    static Integer integer(JsonNode node, String field) {
        JsonNode value = node.get(field);
        return (value == null || value.isNull()) ? null : value.asInt();
    }

    static List<String> strings(JsonNode node, String field) {
        JsonNode value = node.get(field);
        if (value == null || value.isNull()) {
            return null;
        }
        List<String> out = new ArrayList<>();
        for (JsonNode item : value) {
            out.add(item.asText());
        }
        return out;
    }
}
