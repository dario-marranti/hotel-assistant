package com.dariomarranti.hotelassistant.application.agent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.when;

import com.dariomarranti.hotelassistant.application.port.out.LlmClient;
import com.dariomarranti.hotelassistant.application.port.out.LlmReply;
import com.dariomarranti.hotelassistant.application.tool.CatalogSearchResult;
import com.dariomarranti.hotelassistant.application.tool.RegisterSearchResult;
import com.dariomarranti.hotelassistant.application.tool.SearchCountFoundResult;
import com.dariomarranti.hotelassistant.application.tool.SearchCountPendingResult;
import com.dariomarranti.hotelassistant.application.tool.ToolExecutionFailure;
import com.dariomarranti.hotelassistant.application.tool.ToolExecutionResultSerializer;
import com.dariomarranti.hotelassistant.application.tool.ToolExecutor;
import com.dariomarranti.hotelassistant.application.tool.ToolFailureType;
import com.dariomarranti.hotelassistant.domain.ChatMessage;
import com.dariomarranti.hotelassistant.domain.SearchCountResult;
import com.dariomarranti.hotelassistant.domain.ToolCall;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class HotelAssistantAgentTest {

    private static final String SEARCH_ID = "a3f1c2d4-5e6f-7890-abcd-ef1234567890";
    private static final Clock FIXED_CLOCK = Clock.fixed(
            Instant.parse("2027-01-15T12:00:00Z"),
            ZoneOffset.UTC
    );

    @Mock
    private LlmClient llmClient;

    @Mock
    private ToolExecutor toolExecutor;

    private ToolExecutionResultSerializer resultSerializer;
    private HotelAssistantAgent agent;

    @BeforeEach
    void setUp() {
        resultSerializer = new ToolExecutionResultSerializer(new ObjectMapper());
        agent = new HotelAssistantAgent(llmClient, toolExecutor, resultSerializer, FIXED_CLOCK);
    }

    @Test
    void formatsCurrentDateInSystemPrompt() {
        assertThat(agent.systemPrompt()).contains("Hoy es 15/01/2027.");
    }

    @Test
    void answersDirectlyWhenNoToolIsNeeded() {
        when(llmClient.complete(anyString(), anyList(), anyList()))
                .thenReturn(new LlmReply("Check-in desde las 15:00.", List.of(), 10, 5));

        AgentResult result = agent.execute("¿A qué hora es el check-in?");

        assertThat(result.reply()).isEqualTo("Check-in desde las 15:00.");
        assertThat(result.toolsUsed()).isEmpty();
        assertThat(result.registeredSearchId()).isNull();
        verify(toolExecutor, never()).execute(any());
    }

    @Test
    void executesCatalogToolAndFeedsSerializedResultBackToModel() {
        ToolCall call = new ToolCall("call-1", "search_hotel_catalog", "{\"query\":\"desayuno\",\"hotelId\":\"HTL-01\"}");
        when(toolExecutor.specs()).thenReturn(List.of());
        when(toolExecutor.execute(call)).thenReturn(new CatalogSearchResult("desayuno", "HTL-01", List.of()));
        when(llmClient.complete(anyString(), anyList(), anyList()))
                .thenReturn(new LlmReply(null, List.of(call), 12, 8))
                .thenReturn(new LlmReply("No hay datos confirmados de desayuno.", List.of(), 20, 10));

        AgentResult result = agent.execute("¿Horario de desayuno?");

        assertThat(result.reply()).isEqualTo("No hay datos confirmados de desayuno.");
        assertThat(result.toolsUsed()).containsExactly("search_hotel_catalog");
        assertThat(result.inputTokens()).isEqualTo(32);
        assertThat(result.outputTokens()).isEqualTo(18);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<ChatMessage>> messagesCaptor = ArgumentCaptor.forClass((Class) List.class);
        verify(llmClient, times(2)).complete(anyString(), messagesCaptor.capture(), anyList());
        ChatMessage toolMsg = messagesCaptor.getAllValues().get(1).stream()
                .filter(m -> "call-1".equals(m.toolCallId()))
                .findFirst()
                .orElseThrow();
        assertThat(toolMsg.content()).contains("\"query\":\"desayuno\"", "\"hotelId\":\"HTL-01\"");
    }

    @Test
    void returnsImmediatelyAfterSuccessfulRegistration() {
        ToolCall call = new ToolCall("call-reg", "register_search", "{}");
        when(toolExecutor.specs()).thenReturn(List.of());
        when(toolExecutor.execute(call)).thenReturn(new RegisterSearchResult(SEARCH_ID));
        when(llmClient.complete(anyString(), anyList(), anyList()))
                .thenReturn(new LlmReply(null, List.of(call), 15, 10));

        AgentResult result = agent.execute("Registrá mi búsqueda");

        assertThat(result.reply()).isNull();
        assertThat(result.registeredSearchId()).isEqualTo(SEARCH_ID);
        assertThat(result.toolsUsed()).containsExactly("register_search");
        verify(llmClient, times(1)).complete(anyString(), anyList(), anyList());
    }

    @Test
    void stopsExecutionImmediatelyWhenGetSearchCountReturnsPendingResult() {
        ToolCall call = new ToolCall("call-cnt", "get_search_count", "{}");
        when(toolExecutor.specs()).thenReturn(List.of());
        when(toolExecutor.execute(call)).thenReturn(new SearchCountPendingResult(SEARCH_ID));
        when(llmClient.complete(anyString(), anyList(), anyList()))
                .thenReturn(new LlmReply(null, List.of(call), 10, 6));

        AgentResult result = agent.execute("¿Cuántas veces se buscó?");

        assertThat(result.reply()).contains("todavía no está disponible");
        assertThat(result.toolsUsed()).containsExactly("get_search_count");
        verify(llmClient, times(1)).complete(anyString(), anyList(), anyList());
    }

    @Test
    void skipsExtraToolCallsInSameRound() {
        ToolCall first = new ToolCall("call-1", "search_hotel_catalog", "{\"query\":\"wifi\"}");
        ToolCall second = new ToolCall("call-2", "search_hotel_catalog", "{\"query\":\"parking\"}");
        when(toolExecutor.specs()).thenReturn(List.of());
        when(toolExecutor.execute(first)).thenReturn(new CatalogSearchResult("wifi", null, List.of()));
        when(llmClient.complete(anyString(), anyList(), anyList()))
                .thenReturn(new LlmReply(null, List.of(first, second), 10, 10))
                .thenReturn(new LlmReply("Listo.", List.of(), 20, 8));

        AgentResult result = agent.execute("WiFi y estacionamiento");

        assertThat(result.reply()).isEqualTo("Listo.");
        assertThat(result.toolsUsed()).containsExactly("search_hotel_catalog");

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<ChatMessage>> messagesCaptor = ArgumentCaptor.forClass((Class) List.class);
        verify(llmClient, times(2)).complete(anyString(), messagesCaptor.capture(), anyList());
        ChatMessage skippedMsg = messagesCaptor.getAllValues().get(1).stream()
                .filter(m -> "call-2".equals(m.toolCallId()))
                .findFirst()
                .orElseThrow();
        assertThat(skippedMsg.content()).contains("Se ejecuta una herramienta por vez");
    }

    @Test
    void stopsAfterMaximumToolRoundsAndDisablesToolsOnFinalCall() {
        ToolCall unknown = new ToolCall("call-loop", "unknown_tool", "{}");
        when(toolExecutor.specs()).thenReturn(List.of(new com.dariomarranti.hotelassistant.domain.ToolSpec(
                "search_hotel_catalog", "catálogo", java.util.Map.of()
        )));
        when(toolExecutor.execute(unknown))
                .thenReturn(new ToolExecutionFailure("unknown_tool", ToolFailureType.UNKNOWN_TOOL, "not found"));
        when(llmClient.complete(anyString(), anyList(), anyList()))
                .thenReturn(new LlmReply(null, List.of(unknown), 5, 2));

        AgentResult result = agent.execute("Loop");

        assertThat(result.reply()).isEqualTo(HotelAssistantAgent.FALLBACK_REPLY);
        verify(llmClient, times(HotelAssistantAgent.MAX_TOOL_ROUNDS))
                .complete(anyString(), anyList(), argThat(specs -> !specs.isEmpty()));
        verify(llmClient, times(1))
                .complete(anyString(), anyList(), eq(List.of()));
    }

    @Test
    void generatesFinalResponseUsingWorkflowResultWithoutTools() {
        SearchCountResult count = new SearchCountResult(
                SEARCH_ID, "HTL-01", "20/01/2027", "22/01/2027", List.of(35), 3L
        );
        when(llmClient.complete(anyString(), anyList(), eq(List.of())))
                .thenReturn(new LlmReply("Búsqueda " + SEARCH_ID + ": 3", List.of(), 18, 9));

        AgentFinalResponseResult result = agent.generateFinalResponse(
                "¿Cuántas veces se buscó?",
                new SearchCountFoundResult(count)
        );

        assertThat(result.reply()).contains(SEARCH_ID, "3");
        verify(llmClient, times(1)).complete(anyString(), anyList(), eq(List.of()));
    }
}