package com.dariomarranti.hotelassistant.application.tool;

import com.dariomarranti.hotelassistant.application.port.out.HotelCatalogSearchPort.RetrievedChunk;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.LinkedHashMap;
import java.util.List;

import java.util.Map;
import java.util.Objects;

public class ToolExecutionResultSerializer {

    private final ObjectMapper objectMapper;

    public ToolExecutionResultSerializer(ObjectMapper objectMapper) {
        this.objectMapper = Objects.requireNonNull(objectMapper, "objectMapper must not be null");
    }

    public String serialize(ToolExecutionResult result) {
        Objects.requireNonNull(result, "result must not be null");

        Map<String, Object> payload = switch (result) {
            case CatalogSearchResult catalog -> toCatalogPayload(catalog);
            case RegisterSearchResult registration -> toRegistrationPayload(registration);
            case SearchCountFoundResult found -> toFoundPayload(found);
            case SearchCountPendingResult pending -> toPendingPayload(pending);
            case ToolExecutionFailure failure -> toFailurePayload(failure);
        };

        try {
            return objectMapper.writeValueAsString(payload);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Failed to serialize ToolExecutionResult", ex);
        }
    }

    private Map<String, Object> toCatalogPayload(CatalogSearchResult catalog) {
        var results = catalog.results().stream()
                .map(this::toSnippetPayload)
                .toList();

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("status", results.isEmpty() ? "empty" : "found");
        payload.put("query", catalog.query());
        payload.put("hotelId", catalog.hotelId());
        payload.put("results", results);
        return payload;
    }

    private Map<String, Object> toSnippetPayload(RetrievedChunk chunk) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("id", chunk.id());
        item.put("hotelId", chunk.hotelId());
        item.put("category", chunk.category());
        item.put("content", chunk.content());
        item.put("score", chunk.score());
        return item;
    }

    private Map<String, Object> toRegistrationPayload(RegisterSearchResult registration) {
        // Completá con los campos reales de RegisterSearchResult en tu repo.
        return Map.of("status", "registered", "searchId", registration.searchId());
    }

    private Map<String, Object> toFoundPayload(SearchCountFoundResult found) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("status", "found");
        payload.put("searchId", found.search());
        payload.put("count", found.status()); // o el accessor real de tu record
        return payload;
    }

    private Map<String, Object> toPendingPayload(SearchCountPendingResult pending) {
        // Completá con los campos reales de SearchCountPendingResult en tu repo.
        return Map.of("status", "pending");
    }

    private Map<String, Object> toFailurePayload(ToolExecutionFailure failure) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("status", "error");
        payload.put("tool", failure.toolName());
        payload.put("failureType", failure.failureType().name());
        payload.put("message", failure.message());
        return payload;
    }
}