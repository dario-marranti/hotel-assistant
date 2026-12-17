package com.dariomarranti.hotelassistant.application.tool;

import com.dariomarranti.hotelassistant.domain.SearchCountResult;

import java.util.Objects;

public record SearchCountFoundResult(
        String status,
        SearchCountResult search
) implements ToolExecutionResult {

    public SearchCountFoundResult(SearchCountResult search) {
        this("found", search);
    }

    public SearchCountFoundResult {
        Objects.requireNonNull(status, "status no puede ser null");
        Objects.requireNonNull(search, "search no puede ser null");

        if (!status.equals("found")) {
            throw new IllegalArgumentException("status debe ser found");
        }
    }
}