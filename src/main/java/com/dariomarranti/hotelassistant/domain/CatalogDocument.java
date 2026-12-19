package com.dariomarranti.hotelassistant.domain;

import java.util.Map;
import java.util.Objects;

public record CatalogDocument(
        String id,
        String hotelId,
        String category,
        String content,
        Map<String, Object> metadata
) {
    public CatalogDocument {
        Objects.requireNonNull(id, "id no puede ser null");
        Objects.requireNonNull(hotelId, "hotelId no puede ser null");
        Objects.requireNonNull(content, "content no puede ser null");
        if (id.isBlank() || content.isBlank()) {
            throw new IllegalArgumentException("id y content no pueden estar vacíos");
        }
        metadata = metadata == null ? Map.of() : Map.copyOf(metadata);
    }
}