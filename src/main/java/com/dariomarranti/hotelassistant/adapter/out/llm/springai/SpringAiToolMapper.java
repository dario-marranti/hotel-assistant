package com.dariomarranti.hotelassistant.adapter.out.llm.springai;

import com.dariomarranti.hotelassistant.domain.ToolSpec;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.ai.tool.definition.DefaultToolDefinition;
import org.springframework.ai.tool.definition.ToolDefinition;

import java.util.List;
import java.util.Map;
import java.util.Objects;

public class SpringAiToolMapper {

    private final ObjectMapper objectMapper;

    public SpringAiToolMapper(ObjectMapper objectMapper) {
        this.objectMapper = Objects.requireNonNull(objectMapper, "objectMapper no puede ser null");
    }

    public List<ToolDefinition> toToolDefinitions(List<ToolSpec> tools) {
        if (tools == null || tools.isEmpty()) {
            return List.of();
        }
        return tools.stream()
                .map(this::toToolDefinition)
                .toList();
    }

    public ToolDefinition toToolDefinition(ToolSpec spec) {
        Objects.requireNonNull(spec, "spec no puede ser null");

        String name = requireNonBlank(spec.name(), "tool name no puede ser vacío");
        String description = requireNonBlank(spec.description(), "tool description no puede ser vacía");
        String inputSchema = serializeSchema(spec.parameters(), name);

        return DefaultToolDefinition.builder()
                .name(name)
                .description(description)
                .inputSchema(inputSchema)
                .build();
    }

    private String serializeSchema(Map<?, ?> parameters, String toolName) {
        if (parameters == null || parameters.isEmpty()) {
            return "{\"type\":\"object\",\"properties\":{}}";
        }
        try {
            return objectMapper.writeValueAsString(parameters);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException(
                    "No se pudo serializar inputSchema para la herramienta: " + toolName,
                    ex
            );
        }
    }

    private String requireNonBlank(String value, String message) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(message);
        }
        return value;
    }
}