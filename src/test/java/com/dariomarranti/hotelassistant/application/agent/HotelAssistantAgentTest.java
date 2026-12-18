package com.dariomarranti.hotelassistant.application.agent;

import com.dariomarranti.hotelassistant.application.port.out.HotelSearchGateway;
import com.dariomarranti.hotelassistant.application.port.out.LlmClient;
import com.dariomarranti.hotelassistant.application.port.out.LlmReply;
import com.dariomarranti.hotelassistant.application.tool.*;
import com.dariomarranti.hotelassistant.domain.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class HotelAssistantAgentTest {

    private static final Clock CLOCK = Clock.fixed(
            Instant.parse("2027-01-15T12:00:00Z"),
            ZoneOffset.UTC
    );

    private static final String SEARCH_ID =
            "a3f1c2d4-5e6f-7890-abcd-ef1234567890";

    private HotelSearchGateway gateway;
    private ToolExecutor toolExecutor;
    private ToolExecutionResultSerializer resultSerializer;
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        gateway = mock(HotelSearchGateway.class);
        objectMapper = new ObjectMapper();

        toolExecutor = new ToolExecutor(gateway, objectMapper);
        resultSerializer = new ToolExecutionResultSerializer(objectMapper);
    }

    private HotelAssistantAgent createAgent(LlmClient llmClient) {
        return new HotelAssistantAgent(
                llmClient,
                toolExecutor,
                resultSerializer,
                CLOCK
        );
    }

    @Test
    void answersDirectlyWhenNoToolIsNeeded() {

        // Given
        AtomicReferenceHolder holder = new AtomicReferenceHolder();

        HotelAssistantAgent agent = createAgent(
                (systemPrompt, messages, specs) -> {
                    holder.systemPrompt = systemPrompt;
                    holder.offeredTools = specs;
                    return new LlmReply("Hola", 12, 3);
                }
        );

        // When
        AgentResult result = agent.execute("¿Tienen pileta?");

        // Then
        assertThat(result.reply()).isEqualTo("Hola");
        assertThat(result.inputTokens()).isEqualTo(12);
        assertThat(result.outputTokens()).isEqualTo(3);
        assertThat(result.toolsUsed()).isEmpty();
        assertThat(result.registeredSearchId()).isNull();

        assertThat(holder.systemPrompt).contains("15/01/2027");

        assertThat(holder.offeredTools)
                .extracting(ToolSpec::name)
                .containsExactly(
                        ToolExecutor.REGISTER_SEARCH,
                        ToolExecutor.GET_SEARCH_COUNT
                );

        verifyNoInteractions(gateway);
    }

    @Test
    void executesToolCallAndFeedsResultBackToModel() {

        // Given
        when(gateway.getCount(SEARCH_ID)).thenReturn(new SearchCountFound(
                new SearchCountResult(
                        SEARCH_ID,
                        "1234aBc",
                        "2027-12-29",
                        "2027-12-31",
                        List.of(30, 29),
                        2
                )
        ));

        List<List<ChatMessage>> seenMessages = new ArrayList<>();

        Iterator<LlmReply> replies = List.of(
                new LlmReply(
                        "",
                        List.of(new ToolCall(
                                "call_1",
                                "get_search_count",
                                "{\"searchId\":\"" + SEARCH_ID + "\"}"
                        )),
                        20,
                        8
                ),
                new LlmReply("Se hizo 2 veces.", 40, 6)
        ).iterator();

        HotelAssistantAgent agent = createAgent(
                (systemPrompt, messages, specs) -> {
                    seenMessages.add(messages);
                    return replies.next();
                }
        );

        // When
        AgentResult result = agent.execute(
                "¿Cuántas veces se hizo esa búsqueda?"
        );

        // Then
        assertThat(result.reply()).isEqualTo("Se hizo 2 veces.");
        assertThat(result.toolsUsed())
                .containsExactly("get_search_count");

        assertThat(result.inputTokens()).isEqualTo(60);
        assertThat(result.outputTokens()).isEqualTo(14);

        assertThat(result.registeredSearchId()).isNull();

        List<ChatMessage> secondCall = seenMessages.get(1);

        assertThat(secondCall).hasSize(3);
        assertThat(secondCall.get(1).toolCalls()).hasSize(1);

        assertThat(secondCall.get(2).role())
                .isEqualTo(ChatMessage.Role.TOOL);

        assertThat(secondCall.get(2).toolCallId())
                .isEqualTo("call_1");

        assertThat(secondCall.get(2).content())
                .contains("\"count\":2");

        verify(gateway).getCount(SEARCH_ID);
    }

    @Test
    void registersSearchAndReturnsRegisteredSearchId() {

        // Given
        when(gateway.registerSearch(any(SearchParams.class)))
                .thenReturn(SEARCH_ID);

        Iterator<LlmReply> replies = List.of(
                new LlmReply(
                        "",
                        List.of(new ToolCall(
                                "call_1",
                                "register_search",
                                """
                                {
                                  "hotelId": "1234aBc",
                                  "checkIn": "29/12/2027",
                                  "checkOut": "31/12/2027",
                                  "ages": [30, 29, 1, 3]
                                }
                                """
                        )),
                        20,
                        8
                )

        ).iterator();

        HotelAssistantAgent agent = createAgent(
                (systemPrompt, messages, specs) -> replies.next()
        );

        // When
        AgentResult result = agent.execute("Registrá una búsqueda.");

        // Then
        assertThat(result.reply()).isNull();

        assertThat(result.registeredSearchId())
                .isEqualTo(SEARCH_ID);

        assertThat(result.toolsUsed())
                .containsExactly("register_search");

        assertThat(result.inputTokens()).isEqualTo(20);
        assertThat(result.outputTokens()).isEqualTo(8);


        verify(gateway).registerSearch(any(SearchParams.class));

        // El conteo ahora es responsabilidad del workflow.
        verify(gateway, never()).getCount(any());
    }

    @Test
    void doesNotRegisterSearchWhenArgumentsAreInvalid() {

        // Given
        Iterator<LlmReply> replies = List.of(
                new LlmReply(
                        "",
                        List.of(new ToolCall(
                                "call_1",
                                "register_search",
                                """
                                {
                                  "hotelId": "1234aBc",
                                  "checkIn": "29/12/2027",
                                  "checkOut": "31/12/2027"
                                }
                                """
                        )),
                        20,
                        8
                ),
                new LlmReply(
                        "Faltan datos para registrar la búsqueda.",
                        30,
                        4
                )
        ).iterator();

        HotelAssistantAgent agent = createAgent(
                (systemPrompt, messages, specs) -> replies.next()
        );

        // When
        AgentResult result = agent.execute("Registrá una búsqueda.");

        // Then
        assertThat(result.reply())
                .isEqualTo("Faltan datos para registrar la búsqueda.");

        assertThat(result.registeredSearchId()).isNull();

        assertThat(result.toolsUsed())
                .containsExactly("register_search");

        verify(gateway, never()).registerSearch(any());
        verify(gateway, never()).getCount(any());
    }

    @Test
    void stopsAfterMaximumNumberOfToolRounds() {

        // Given
        AtomicInteger calls = new AtomicInteger();

        HotelAssistantAgent agent = createAgent(
                (systemPrompt, messages, specs) -> {
                    int currentCall = calls.incrementAndGet();

                    if (currentCall <= HotelAssistantAgent.MAX_TOOL_ROUNDS) {
                        assertThat(specs).isNotEmpty();
                    } else {
                        assertThat(specs).isEmpty();
                    }

                    return new LlmReply(
                            "",
                            List.of(new ToolCall(
                                    "call_" + currentCall,
                                    "unknown_tool",
                                    "{}"
                            )),
                            5,
                            2
                    );
                }
        );

        // When
        AgentResult result = agent.execute("hola");

        // Then
        assertThat(result.reply())
                .isEqualTo(HotelAssistantAgent.FALLBACK_REPLY);

        assertThat(calls.get())
                .isEqualTo(HotelAssistantAgent.MAX_LLM_CALLS);

        assertThat(result.inputTokens()).isEqualTo(25);
        assertThat(result.outputTokens()).isEqualTo(10);
    }

    @Test
    void generatesFinalResponseUsingWorkflowResult() {

        // Given
        SearchCountResult search = new SearchCountResult(
                SEARCH_ID,
                "1234aBc",
                "2027-12-29",
                "2027-12-31",
                List.of(30, 29, 1, 3),
                2
        );

        ToolExecutionResult workflowResult =
                new SearchCountFoundResult(search);

        AtomicReferenceHolder holder = new AtomicReferenceHolder();

        HotelAssistantAgent agent = createAgent(
                (systemPrompt, messages, specs) -> {
                    holder.systemPrompt = systemPrompt;
                    holder.messages = messages;
                    holder.offeredTools = specs;

                    return new LlmReply(
                            "La búsqueda se realizó 2 veces.",
                            30,
                            4
                    );
                }
        );

        // When
        AgentFinalResponseResult result = agent.generateFinalResponse(
                "Registrá una búsqueda.",
                workflowResult
        );

        // Then
        assertThat(result.reply())
                .isEqualTo("La búsqueda se realizó 2 veces.");

        assertThat(result.inputTokens()).isEqualTo(30);
        assertThat(result.outputTokens()).isEqualTo(4);

        assertThat(holder.systemPrompt)
                .contains("No inventes información");

        assertThat(holder.offeredTools).isEmpty();

        assertThat(holder.messages).hasSize(2);

        assertThat(holder.messages.get(0).content())
                .isEqualTo("Registrá una búsqueda.");

        assertThat(holder.messages.get(1).content())
                .contains(SEARCH_ID)
                .contains("\"count\":2");
    }

    private static class AtomicReferenceHolder {
        private String systemPrompt;
        private List<ToolSpec> offeredTools;
        private List<ChatMessage> messages;
    }

    @Test
    void returnsImmediatelyAfterSuccessfulRegistration() {

        // Given
        when(gateway.registerSearch(any(SearchParams.class)))
                .thenReturn(SEARCH_ID);

        AtomicInteger llmCalls = new AtomicInteger();

        HotelAssistantAgent agent = createAgent(
                (systemPrompt, messages, specs) -> {
                    llmCalls.incrementAndGet();

                    return new LlmReply(
                            "",
                            List.of(new ToolCall(
                                    "call_1",
                                    "register_search",
                                    """
                                    {
                                      "hotelId": "1234aBc",
                                      "checkIn": "29/12/2027",
                                      "checkOut": "31/12/2027",
                                      "ages": [30, 29, 1, 3]
                                    }
                                    """
                            )),
                            20,
                            8
                    );
                }
        );

        // When
        AgentResult result = agent.execute("Registrá esta búsqueda");

        // Then
        assertThat(result.registeredSearchId())
                .isEqualTo(SEARCH_ID);

        assertThat(result.reply()).isNull();

        assertThat(result.toolsUsed())
                .containsExactly("register_search");

        assertThat(result.inputTokens()).isEqualTo(20);
        assertThat(result.outputTokens()).isEqualTo(8);

        assertThat(llmCalls.get()).isEqualTo(1);

        verify(gateway).registerSearch(any(SearchParams.class));
        verify(gateway, never()).getCount(any());
    }

    @Test
    void stopsExecutionWhenSearchCountIsPending() {

        // Given
        ToolCall toolCall = new ToolCall(
                "call_1",
                "get_search_count",
                "{\"searchId\":\"" + SEARCH_ID + "\"}"
        );

        when(gateway.getCount(SEARCH_ID))
                .thenReturn(new SearchCountPending(SEARCH_ID));

        AtomicInteger llmCalls = new AtomicInteger();

        HotelAssistantAgent agent = createAgent(
                (systemPrompt, messages, specs) -> {
                    llmCalls.incrementAndGet();

                    return new LlmReply(
                            "",
                            List.of(toolCall),
                            20,
                            10
                    );
                }
        );

        // When
        AgentResult result = agent.execute(
                "¿Cuántas veces se realizó esta búsqueda?"
        );

        // Then
        assertThat(result.reply())
                .contains("todavía no está disponible");

        assertThat(result.toolsUsed())
                .containsExactly("get_search_count");

        assertThat(result.inputTokens()).isEqualTo(20);
        assertThat(result.outputTokens()).isEqualTo(10);

        assertThat(llmCalls.get()).isEqualTo(1);

        verify(gateway).getCount(SEARCH_ID);
    }

    @Test
    void shouldStopExecutionImmediatelyWhenGetSearchCountReturnsPendingResult() throws Exception {
        // Arrange
        LlmClient llmClient = mock(LlmClient.class);
        HotelAssistantAgent agent = new HotelAssistantAgent(
                llmClient,
                toolExecutor,
                resultSerializer,
                CLOCK
        );

        ToolCall getSearchCountCall = new ToolCall(
                "call-get-search-count-1",
                "get_search_count",
                "{\"searchId\":\"" + SEARCH_ID + "\"}"
        );

        LlmReply firstReplyWithToolCall = new LlmReply(
                "",
                List.of(getSearchCountCall),
                120,
                25
        );

        when(llmClient.complete(any(), any(), any()))
                .thenReturn(firstReplyWithToolCall);
        when(gateway.getCount(SEARCH_ID))
                .thenReturn(new SearchCountPending(SEARCH_ID));

        // Act
        AgentResult result = agent.execute(
                "¿Cuántos hoteles hay en la búsqueda " + SEARCH_ID + "?"
        );

        // Assert
        verify(llmClient, times(1)).complete(any(), any(), any());
        verify(gateway, times(1)).getCount(SEARCH_ID);
        verifyNoMoreInteractions(llmClient);

        assertThat(result.reply()).isEqualTo(
                "El conteo de la búsqueda todavía no está disponible. "
                        + "Podés intentarlo nuevamente más tarde."
        );
        assertThat(result.inputTokens()).isEqualTo(120);
        assertThat(result.outputTokens()).isEqualTo(25);
        assertThat(result.toolsUsed()).containsExactly("get_search_count");
        assertThat(result.registeredSearchId()).isNull();
    }
}