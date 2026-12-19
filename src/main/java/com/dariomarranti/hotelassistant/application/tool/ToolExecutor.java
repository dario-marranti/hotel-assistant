package com.dariomarranti.hotelassistant.application.tool;

import com.dariomarranti.hotelassistant.application.port.out.HotelCatalogSearchPort;
import com.dariomarranti.hotelassistant.application.port.out.HotelCatalogSearchPort.RetrievedChunk;
import com.dariomarranti.hotelassistant.domain.ToolCall;
import com.dariomarranti.hotelassistant.domain.ToolSpec;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class ToolExecutor {

    public static final String TOOL_SEARCH_HOTEL_CATALOG = "search_hotel_catalog";

    private final HotelCatalogSearchPort catalogSearchPort;
    private final ObjectMapper objectMapper;
    private final Map<String, ToolDefinition> registry;
    private final int defaultTopK;
    private final double defaultMinScore;

        public ToolExecutor(
                HotelCatalogSearchPort catalogSearchPort,
                ObjectMapper objectMapper,
                @Value("${assistant.rag.top-k:4}") int defaultTopK,
                @Value("${assistant.rag.min-score:0.65}") double defaultMinScore
        ) {
            this.catalogSearchPort = Objects.requireNonNull(catalogSearchPort, "catalogSearchPort must not be null");
            this.objectMapper = Objects.requireNonNull(objectMapper, "objectMapper must not be null");
            this.defaultTopK = defaultTopK > 0 ? defaultTopK : 4;
            this.defaultMinScore = defaultMinScore > 0 ? defaultMinScore : 0.65d;
            this.registry = registerTools();
        }

    private Map<String, ToolDefinition> registerTools() {
        return Map.of(
                TOOL_SEARCH_HOTEL_CATALOG,
                new ToolDefinition(
                        TOOL_SEARCH_HOTEL_CATALOG,
                        "Busca políticas, servicios, horarios y FAQs del catálogo de hoteles filtrando por hotelId.",
                        catalogParametersSchema(),
                        this::executeSearchHotelCatalog
                )
        );
    }

    private Map<String, Object> catalogParametersSchema() {
        return Map.of(
                "type", "object",
                "properties", Map.of(
                        "query", Map.of("type", "string", "description", "Consulta de política, servicio o FAQ"),
                        "hotelId", Map.of("type", "string", "description", "Identificador opcional del hotel"),
                        "topK", Map.of("type", "integer", "description", "Cantidad máxima de fragmentos"),
                        "minScore", Map.of("type", "number", "description", "Umbral mínimo de similitud")
                ),
                "required", List.of("query")
        );
    }

    public List<ToolSpec> specs() {
        return registry.values().stream()
                .map(def -> new ToolSpec(def.name(), def.description(), def.parameters()))
                .toList();
    }

    public ToolExecutionResult execute(ToolCall call) {
        Objects.requireNonNull(call, "call must not be null");
        ToolDefinition definition = registry.get(call.name());
        if (definition == null) {
            return new ToolExecutionFailure(
                    call.name(),
                    ToolFailureType.UNKNOWN_TOOL,
                    "Unknown tool: " + call.name()
            );
        }
        try {
            Map<String, Object> args = parseArguments(call);
            return definition.handler().execute(args);
        } catch (IllegalArgumentException ex) {
            return new ToolExecutionFailure(call.name(), ToolFailureType.INVALID_ARGUMENTS, ex.getMessage());
        } catch (Exception ex) {
            return new ToolExecutionFailure(call.name(), ToolFailureType.UNKNOWN_TOOL, ex.getMessage());
        }
    }

    private Map<String, Object> parseArguments(ToolCall call) {
        String raw = call.argumentsJson();
        if (raw == null || raw.isBlank()) {
            return Map.of();
        }
        try {
            var mapType = objectMapper.getTypeFactory()
                    .constructMapType(Map.class, String.class, Object.class);
            Map<String, Object> parsed = objectMapper.readValue(raw, mapType);
            return parsed != null ? parsed : Map.of();
        } catch (Exception ex) {
            throw new IllegalArgumentException("Invalid tool arguments JSON", ex);
        }
    }

    private ToolExecutionResult executeSearchHotelCatalog(Map<String, Object> args) {
        String query = args.get("query") instanceof String q ? q.trim() : "";
        if (query.isEmpty()) {
            return new CatalogSearchResult("", null, List.of());
        }

        String hotelId = args.get("hotelId") instanceof String h && !h.isBlank() ? h.trim() : null;
        int topK = parsePositiveInt(args.get("topK"), defaultTopK);
        double minScore = parsePositiveDouble(args.get("minScore"), defaultMinScore);

        List<RetrievedChunk> chunks = catalogSearchPort.search(query, hotelId, topK, minScore);
        return new CatalogSearchResult(query, hotelId, chunks);
    }

    private int parsePositiveInt(Object raw, int fallback) {
        if (raw instanceof Number n && n.intValue() > 0) {
            return n.intValue();
        }
        return fallback;
    }

    private double parsePositiveDouble(Object raw, double fallback) {
        if (raw instanceof Number n && n.doubleValue() > 0d) {
            return n.doubleValue();
        }
        return fallback;
    }

    @FunctionalInterface
    public interface ToolHandler {
        ToolExecutionResult execute(Map<String, Object> arguments);
    }

    public record ToolDefinition(
            String name,
            String description,
            Map<String, Object> parameters,
            ToolHandler handler
    ) {}
}