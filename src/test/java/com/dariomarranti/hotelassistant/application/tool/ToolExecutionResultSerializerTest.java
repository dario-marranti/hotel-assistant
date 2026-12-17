package com.dariomarranti.hotelassistant.application.tool;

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
}