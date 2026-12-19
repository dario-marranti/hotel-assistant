package com.dariomarranti.hotelassistant.application.tool;

import static org.assertj.core.api.Assertions.assertThat;

import com.dariomarranti.hotelassistant.application.port.out.HotelCatalogSearchPort.RetrievedChunk;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ToolExecutionResultSerializerTest {

    private ObjectMapper objectMapper;
    private ToolExecutionResultSerializer serializer;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        serializer = new ToolExecutionResultSerializer(objectMapper);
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