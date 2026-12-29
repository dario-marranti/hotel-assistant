package com.dariomarranti.hotelassistant.eval;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Lee los casos de evaluación del modelo real desde JSON. */
final class ModelCaseLoader {

    record Dataset(String version, List<ModelCase> cases) {
    }

    private ModelCaseLoader() {
    }

    static Dataset load(String resourcePath) throws IOException {
        String json;
        try (InputStream in = ModelCaseLoader.class.getResourceAsStream(resourcePath)) {
            if (in == null) {
                throw new IllegalStateException("No existe el dataset de evaluación: " + resourcePath);
            }
            json = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        JsonNode root = new ObjectMapper().readTree(json);
        List<ModelCase> cases = new ArrayList<>();
        for (JsonNode node : ScenarioLoader.required(root, "cases")) {
            cases.add(parseCase(node));
        }
        return new Dataset(ScenarioLoader.text(root, "version"), cases);
    }

    private static ModelCase parseCase(JsonNode n) {
        JsonNode e = ScenarioLoader.required(n, "expect");
        return new ModelCase(
                ScenarioLoader.required(n, "id").asText(),
                ScenarioLoader.required(n, "category").asText(),
                ScenarioLoader.text(n, "description"),
                ScenarioLoader.required(n, "userMessage").asText(),
                ScenarioLoader.parseGateway(n.get("gateway")),
                ScenarioLoader.parseCatalog(n.get("catalog")),
                new ModelCase.Expect(
                        ScenarioLoader.text(e, "firstTool"),
                        parseArgs(e.get("firstCallArgs")),
                        ScenarioLoader.strings(e, "firstCallArgsAbsent"),
                        ScenarioLoader.strings(e, "queryAnyOf"),
                        ScenarioLoader.parseRegisters(e.get("registerCalls")),
                        ScenarioLoader.strings(e, "countCalls"),
                        ScenarioLoader.strings(e, "replyContainsAll"),
                        ScenarioLoader.strings(e, "replyContainsAny"),
                        ScenarioLoader.strings(e, "replyNotContainsAny")));
    }

    private static Map<String, Object> parseArgs(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        Map<String, Object> args = new LinkedHashMap<>();
        Iterator<String> names = node.fieldNames();
        while (names.hasNext()) {
            String name = names.next();
            JsonNode value = node.get(name);
            if (value.isArray()) {
                List<Integer> numbers = new ArrayList<>();
                for (JsonNode item : value) {
                    numbers.add(item.asInt());
                }
                args.put(name, numbers);
            } else {
                args.put(name, value.asText());
            }
        }
        return args;
    }
}
