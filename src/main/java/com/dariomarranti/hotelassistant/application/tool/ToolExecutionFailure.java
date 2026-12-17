package com.dariomarranti.hotelassistant.application.tool;

import java.util.Objects;

public record ToolExecutionFailure(
        String status,
        String toolName,
        ToolFailureType failureType,
        String message
) implements ToolExecutionResult {

    public ToolExecutionFailure(
            String toolName,
            ToolFailureType failureType,
            String message
    ) {
        this("error", toolName, failureType, message);
    }

    public ToolExecutionFailure {
        Objects.requireNonNull(status, "status no puede ser null");
        Objects.requireNonNull(toolName, "toolName no puede ser null");
        Objects.requireNonNull(failureType, "failureType no puede ser null");
        Objects.requireNonNull(message, "message no puede ser null");

        if (!status.equals("error")) {
            throw new IllegalArgumentException("status debe ser error");
        }

        if (toolName.isBlank()) {
            throw new IllegalArgumentException("toolName no puede estar vacío");
        }

        if (message.isBlank()) {
            throw new IllegalArgumentException("message no puede estar vacío");
        }
    }
}