package com.dariomarranti.hotelassistant.application.tool;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.stereotype.Component;

@Component
public class ToolExecutionResultSerializer {

    private final ObjectMapper objectMapper;

    public ToolExecutionResultSerializer(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    public String serialize(ToolExecutionResult result) {
        try {
            return objectMapper.writeValueAsString(result);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException(
                    "No se pudo serializar el resultado de la herramienta", e
            );
        }
    }
}