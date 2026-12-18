package com.dariomarranti.hotelassistant.adapter.out.llm;

import com.dariomarranti.hotelassistant.adapter.out.llm.springai.SpringAiToolMapper;
import com.dariomarranti.hotelassistant.domain.ToolSpec;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.ai.tool.definition.ToolDefinition;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class SpringAiToolMapperTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final SpringAiToolMapper mapper = new SpringAiToolMapper(objectMapper);

    @Test
    void mapsValidToolSpecToToolDefinition() throws Exception {
        Map<String, Object> schema = Map.of(
                "type", "object",
                "properties", Map.of(
                        "city", Map.of("type", "string")
                ),
                "required", List.of("city")
        );
        ToolSpec spec = new ToolSpec("search_hotels", "Busca hoteles por ciudad", schema);

        ToolDefinition definition = mapper.toToolDefinition(spec);

        assertThat(definition.name()).isEqualTo("search_hotels");
        assertThat(definition.description()).isEqualTo("Busca hoteles por ciudad");

        JsonNode parsedSchema = objectMapper.readTree(definition.inputSchema());
        assertThat(parsedSchema.path("type").asText()).isEqualTo("object");
        assertThat(parsedSchema.path("properties").has("city")).isTrue();
        assertThat(parsedSchema.path("required")).extracting(JsonNode::asText).containsExactly("city");
    }

    @Test
    void usesFallbackObjectSchemaWhenParametersAreEmpty() throws Exception {
        ToolSpec spec = new ToolSpec("get_search_count", "Obtiene el conteo de búsquedas", Map.of());

        ToolDefinition definition = mapper.toToolDefinition(spec);

        JsonNode parsedSchema = objectMapper.readTree(definition.inputSchema());
        assertThat(parsedSchema).isEqualTo(objectMapper.readTree("{\"type\":\"object\",\"properties\":{}}"));
    }

    @Test
    void usesFallbackObjectSchemaWhenParametersAreNull() throws Exception {
        ToolSpec spec = new ToolSpec("ping", "Verifica disponibilidad", null);

        ToolDefinition definition = mapper.toToolDefinition(spec);

        JsonNode parsedSchema = objectMapper.readTree(definition.inputSchema());
        assertThat(parsedSchema).isEqualTo(objectMapper.readTree("{\"type\":\"object\",\"properties\":{}}"));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "\t\n"})
    void rejectsBlankOrNullToolName(String invalidName) {
        ToolSpec spec = new ToolSpec(invalidName, "Descripción válida", Map.of("type", "object"));

        assertThatThrownBy(() -> mapper.toToolDefinition(spec))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("name");
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "\t\n"})
    void rejectsBlankOrNullToolDescription(String invalidDescription) {
        ToolSpec spec = new ToolSpec("search_hotels", invalidDescription, Map.of("type", "object"));

        assertThatThrownBy(() -> mapper.toToolDefinition(spec))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("description");
    }

    @Test
    void returnsEmptyListWhenToolsListIsNullOrEmpty() {
        assertThat(mapper.toToolDefinitions(null)).isEmpty();
        assertThat(mapper.toToolDefinitions(List.of())).isEmpty();
    }

    @Test
    void rejectsNullToolSpecInList() {
        assertThatThrownBy(() -> mapper.toToolDefinition(null))
                .isInstanceOf(NullPointerException.class);
    }

    @Test
    void wrapsJsonProcessingExceptionAsIllegalStateException() throws Exception {
        ObjectMapper failingMapper = mock(ObjectMapper.class);
        Map<String, Object> parameters = Map.of("type", "object");
        when(failingMapper.writeValueAsString(parameters))
                .thenThrow(new JsonProcessingException("boom") {});

        SpringAiToolMapper mapperWithFailure = new SpringAiToolMapper(failingMapper);
        ToolSpec spec = new ToolSpec("failing_tool", "Falla al serializar", parameters);

        assertThatThrownBy(() -> mapperWithFailure.toToolDefinition(spec))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("failing_tool")
                .hasCauseInstanceOf(JsonProcessingException.class);
    }
}