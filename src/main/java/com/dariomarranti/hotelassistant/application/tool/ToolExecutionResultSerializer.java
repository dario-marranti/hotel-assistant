package com.dariomarranti.hotelassistant.application.tool;

import com.dariomarranti.hotelassistant.domain.RetrievedChunk;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Serializa el resultado de una herramienta al JSON que ve el modelo. Los resultados de hotel-search llevan su
 * propio campo status (registered / found / pending / error) y se serializan tal cual; el del catálogo
 * se arma explícitamente para exponer status found / empty.
 */
@Component
public class ToolExecutionResultSerializer {

    private final ObjectMapper objectMapper;

    public ToolExecutionResultSerializer(ObjectMapper objectMapper) {
        this.objectMapper = Objects.requireNonNull(objectMapper, "objectMapper no puede ser null");
    }

    public String serialize(ToolExecutionResult result) {
        Objects.requireNonNull(result, "result no puede ser null");
        Object payload = (result instanceof CatalogSearchResult catalog) ? catalogPayload(catalog) : result;
        try {
            return objectMapper.writeValueAsString(payload);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(
                    "No se pudo serializar el resultado de la herramienta", e
            );
        }
    }

    private Map<String, Object> catalogPayload(CatalogSearchResult catalog) {
        List<Map<String, Object>> results = catalog.results().stream().map(this::snippet).toList();
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("status", results.isEmpty() ? "empty" : "found");
        payload.put("query", catalog.query());
        payload.put("hotelId", catalog.hotelId());
        payload.put("results", results);
        return payload;
    }

    private Map<String, Object> snippet(RetrievedChunk chunk) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("id", chunk.documentId());
        item.put("hotelId", chunk.hotelId());
        item.put("category", chunk.category());
        item.put("content", chunk.content());
        item.put("score", chunk.score());
        return item;
    }
}
