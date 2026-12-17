package com.dariomarranti.hotelassistant.application.tool;

import java.util.Objects;

public record RegisterSearchResult(
        String status,
        String searchId
) implements ToolExecutionResult {

    public RegisterSearchResult(String searchId) {
        this("registered", searchId);
    }

    public RegisterSearchResult {
        Objects.requireNonNull(status, "status no puede ser null");
        Objects.requireNonNull(searchId, "searchId no puede ser null");

        if (!status.equals("registered")) {
            throw new IllegalArgumentException("status debe ser registered");
        }

        if (searchId.isBlank()) {
            throw new IllegalArgumentException("searchId no puede estar vacío");
        }
    }
}