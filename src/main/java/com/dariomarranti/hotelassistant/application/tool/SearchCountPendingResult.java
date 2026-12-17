package com.dariomarranti.hotelassistant.application.tool;

import java.util.Objects;

public record SearchCountPendingResult(
        String status,
        String searchId
) implements ToolExecutionResult {

    public SearchCountPendingResult(String searchId) {
        this("pending", searchId);
    }

    public SearchCountPendingResult {
        Objects.requireNonNull(status, "status no puede ser null");
        Objects.requireNonNull(searchId, "searchId no puede ser null");

        if (!status.equals("pending")) {
            throw new IllegalArgumentException("status debe ser pending");
        }

        if (searchId.isBlank()) {
            throw new IllegalArgumentException("searchId no puede estar vacío");
        }
    }
}