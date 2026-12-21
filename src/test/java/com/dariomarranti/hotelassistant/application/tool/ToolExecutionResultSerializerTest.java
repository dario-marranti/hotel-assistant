package com.dariomarranti.hotelassistant.application.tool;

import com.dariomarranti.hotelassistant.domain.RetrievedChunk;
import com.dariomarranti.hotelassistant.domain.SearchCountResult;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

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
    void shouldSerializeCatalogResultsWithoutScoreNorTechnicalIds() throws Exception {
        ToolExecutionResult result = new CatalogSearchResult(
                "desayuno",
                "HTL01",
                List.of(new RetrievedChunk("hotel-1-desayuno", "HTL01", "amenities", "Desayuno 07:00-10:30", 0.91d)));

        JsonNode json = objectMapper.readTree(serializer.serialize(result));

        assertEquals("found", json.get("status").asText());
        JsonNode first = json.get("results").get(0);
        assertEquals("Desayuno 07:00-10:30", first.get("content").asText());
        assertEquals("HTL01", first.get("hotelId").asText());
        assertNull(first.get("score"));
        assertNull(first.get("id"));
    }

    @Test
    void shouldMarkEmptyCatalogResults() throws Exception {
        ToolExecutionResult result = new CatalogSearchResult("spa", null, List.of());

        JsonNode json = objectMapper.readTree(serializer.serialize(result));

        assertEquals("empty", json.get("status").asText());
        assertEquals(0, json.get("results").size());
    }
}
