package com.dariomarranti.hotelassistant.application.tool;

import com.dariomarranti.hotelassistant.domain.RetrievedChunk;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Convierte el resultado de una herramienta en el JSON que se le devuelve al modelo. */
@Component
public class ToolExecutionResultSerializer {

    private final ObjectMapper objectMapper;

    public ToolExecutionResultSerializer(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public String serialize(ToolExecutionResult result) {
        Objects.requireNonNull(result, "result no puede ser null");

        Object payload = result instanceof CatalogSearchResult catalog ? toCatalogPayload(catalog) : result;

        try {
            return objectMapper.writeValueAsString(payload);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("No se pudo serializar el resultado de la herramienta", e);
        }
    }

    /**
     * Al modelo solo le llega lo que necesita para responder: la consulta, el filtro de hotel aplicado y,
     * por cada fragmento, su contenido y su origen. El score y el identificador técnico del fragmento
     * quedan afuera para que no los repita al usuario.
     */
    private Map<String, Object> toCatalogPayload(CatalogSearchResult catalog) {
        List<Map<String, Object>> results = catalog.results().stream()
                .map(this::toSnippet)
                .toList();

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("status", results.isEmpty() ? "empty" : "found");
        payload.put("query", catalog.query());
        payload.put("hotelId", catalog.hotelId());
        payload.put("results", results);
        return payload;
    }

    private Map<String, Object> toSnippet(RetrievedChunk chunk) {
        Map<String, Object> snippet = new LinkedHashMap<>();
        snippet.put("hotelId", chunk.hotelId());
        snippet.put("category", chunk.category());
        snippet.put("content", chunk.content());
        return snippet;
    }
}
