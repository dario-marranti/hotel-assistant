package com.dariomarranti.hotelassistant.application.tool;

import com.dariomarranti.hotelassistant.domain.RetrievedChunk;
import com.dariomarranti.hotelassistant.domain.SearchCountResult;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.*;

class ToolExecutionResultSerializerTest {

    private ToolExecutionResultSerializer serializer;
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        serializer = new ToolExecutionResultSerializer(objectMapper);
    }

    @Test
    void shouldSerializeRegisterSearchResult() throws Exception {
        ToolExecutionResult result =
                new RegisterSearchResult("abc-123");

        JsonNode json = objectMapper.readTree(serializer.serialize(result));

        assertEquals("registered", json.get("status").asText());
        assertEquals("abc-123", json.get("searchId").asText());
    }

    @Test
    void shouldSerializeSearchCountFoundResult() throws Exception {
        SearchCountResult search = new SearchCountResult(
                "abc-123",
                "HOTEL01",
                "29/12/2027",
                "31/12/2027",
                List.of(30, 29, 1, 3),
                5
        );

        ToolExecutionResult result = new SearchCountFoundResult(search);

        JsonNode json = objectMapper.readTree(serializer.serialize(result));

        assertEquals("found", json.get("status").asText());

        JsonNode searchJson = json.get("search");

        assertEquals("abc-123", searchJson.get("searchId").asText());
        assertEquals("HOTEL01", searchJson.get("hotelId").asText());
        assertEquals(5, searchJson.get("count").asLong());
        assertTrue(searchJson.get("count").isNumber(), "el conteo debe ser numérico, no el texto del estado");
        assertEquals(4, searchJson.get("ages").size());
    }

    @Test
    void shouldSerializeSearchCountPendingResult() throws Exception {
        ToolExecutionResult result =
                new SearchCountPendingResult("abc-123");

        JsonNode json = objectMapper.readTree(serializer.serialize(result));

        assertEquals("pending", json.get("status").asText());
        assertEquals("abc-123", json.get("searchId").asText());
    }

    @Test
    void shouldSerializeToolExecutionFailure() throws Exception {
        ToolExecutionResult result = new ToolExecutionFailure(
                "get_search_count",
                ToolFailureType.UNAVAILABLE,
                "El servicio de búsqueda no está disponible."
        );

        JsonNode json = objectMapper.readTree(serializer.serialize(result));

        assertEquals("error", json.get("status").asText());
        assertEquals("get_search_count", json.get("toolName").asText());
        assertEquals("UNAVAILABLE", json.get("failureType").asText());
        assertEquals(
                "El servicio de búsqueda no está disponible.",
                json.get("message").asText()
        );
    }

    @Test
    void serialize_catalogSearchResultWithResults_shouldIncludeStatusFoundAndMappedChunks() throws Exception {
        RetrievedChunk chunk = new RetrievedChunk(
                "doc-9",
                "HTL-01",
                "amenities",
                "Desayuno 07:00-10:30",
                0.91d
        );
        CatalogSearchResult result = new CatalogSearchResult("desayuno", "HTL-01", List.of(chunk));

        String json = serializer.serialize(result);
        JsonNode root = objectMapper.readTree(json);

        assertThat(root.path("status").asText()).isEqualTo("found");
        assertThat(root.path("query").asText()).isEqualTo("desayuno");
        assertThat(root.path("hotelId").asText()).isEqualTo("HTL-01");

        JsonNode results = root.path("results");
        assertThat(results.isArray()).isTrue();
        assertThat(results).hasSize(1);

        JsonNode first = results.get(0);
        assertThat(first.path("id").asText()).isEqualTo("doc-9");
        assertThat(first.path("hotelId").asText()).isEqualTo("HTL-01");
        assertThat(first.path("category").asText()).isEqualTo("amenities");
        assertThat(first.path("content").asText()).isEqualTo("Desayuno 07:00-10:30");
        assertThat(first.path("score").asDouble()).isEqualTo(0.91d);
    }

    @Test
    void serialize_catalogSearchResultEmpty_shouldIncludeStatusEmptyAndNullHotelId() throws Exception {
        CatalogSearchResult result = new CatalogSearchResult("spa", null, List.of());

        String json = serializer.serialize(result);
        JsonNode root = objectMapper.readTree(json);

        assertThat(root.path("status").asText()).isEqualTo("empty");
        assertThat(root.path("query").asText()).isEqualTo("spa");
        assertThat(root.has("hotelId")).isTrue();
        assertThat(root.path("hotelId").isNull()).isTrue();

        JsonNode results = root.path("results");
        assertThat(results.isArray()).isTrue();
        assertThat(results).isEmpty();
    }
}
