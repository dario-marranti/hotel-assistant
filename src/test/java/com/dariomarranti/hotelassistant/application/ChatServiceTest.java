package com.dariomarranti.hotelassistant.application;

import com.dariomarranti.hotelassistant.application.agent.AgentFinalResponseResult;
import com.dariomarranti.hotelassistant.application.agent.AgentResult;
import com.dariomarranti.hotelassistant.application.agent.HotelAssistantAgent;
import com.dariomarranti.hotelassistant.application.tool.SearchCountFoundResult;
import com.dariomarranti.hotelassistant.application.tool.SearchCountPendingResult;
import com.dariomarranti.hotelassistant.application.tool.ToolExecutionFailure;
import com.dariomarranti.hotelassistant.application.tool.ToolExecutionResult;
import com.dariomarranti.hotelassistant.application.tool.ToolFailureType;
import com.dariomarranti.hotelassistant.application.workflow.SearchRegistrationWorkflow;
import com.dariomarranti.hotelassistant.domain.SearchCountResult;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

class ChatServiceTest {

    private static final String SEARCH_ID =
            "a3f1c2d4-5e6f-7890-abcd-ef1234567890";

    private HotelAssistantAgent agent;
    private SearchRegistrationWorkflow workflow;
    private ChatService service;

    @BeforeEach
    void setUp() {
        agent = mock(HotelAssistantAgent.class);
        workflow = mock(SearchRegistrationWorkflow.class);

        service = new ChatService(agent, workflow);
    }

    @Test
    void returnsAgentResultWhenNoSearchWasRegistered() {

        // Given
        AgentResult agentResult = new AgentResult(
                "Hola",
                12,
                3,
                List.of(),
                null
        );

        when(agent.execute("¿Tienen pileta?"))
                .thenReturn(agentResult);

        // When
        ChatResult result = service.chat("¿Tienen pileta?");

        // Then
        assertThat(result.reply()).isEqualTo("Hola");
        assertThat(result.inputTokens()).isEqualTo(12);
        assertThat(result.outputTokens()).isEqualTo(3);
        assertThat(result.toolsUsed()).isEmpty();

        verify(agent).execute("¿Tienen pileta?");
        verifyNoInteractions(workflow);
        verify(agent, never()).generateFinalResponse(any(), any());
    }

    @Test
    void executesWorkflowAfterSuccessfulRegistration() {

        // Given
        AgentResult agentResult = new AgentResult(
                "Registro realizado",
                20,
                8,
                List.of("register_search"),
                SEARCH_ID
        );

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

        AgentFinalResponseResult finalResponse =
                new AgentFinalResponseResult(
                        "Búsqueda registrada. Se realizó 2 veces.",
                        30,
                        4
                );

        when(agent.execute("Registrá una búsqueda."))
                .thenReturn(agentResult);

        when(workflow.execute(SEARCH_ID))
                .thenReturn(workflowResult);

        when(agent.generateFinalResponse(
                "Registrá una búsqueda.",
                workflowResult
        )).thenReturn(finalResponse);

        // When
        ChatResult result = service.chat("Registrá una búsqueda.");

        // Then
        assertThat(result.reply())
                .isEqualTo("Búsqueda registrada. Se realizó 2 veces.");

        assertThat(result.inputTokens()).isEqualTo(50);
        assertThat(result.outputTokens()).isEqualTo(12);

        assertThat(result.toolsUsed())
                .containsExactly("register_search", "get_search_count");

        verify(agent).execute("Registrá una búsqueda.");
        verify(workflow).execute(SEARCH_ID);
        verify(agent).generateFinalResponse(
                "Registrá una búsqueda.",
                workflowResult
        );
    }
    @Test
    void generatesFinalResponseWhenCountIsPending() {

        // Given
        AgentResult agentResult = new AgentResult(
                "Registro realizado",
                20,
                8,
                List.of("register_search"),
                SEARCH_ID
        );

        ToolExecutionResult workflowResult =
                new SearchCountPendingResult(SEARCH_ID);

        AgentFinalResponseResult finalResponse =
                new AgentFinalResponseResult(
                        "La búsqueda se registró correctamente, pero el conteo todavía está pendiente.",
                        30,
                        4
                );

        when(agent.execute("Registrá una búsqueda."))
                .thenReturn(agentResult);

        when(workflow.execute(SEARCH_ID))
                .thenReturn(workflowResult);

        when(agent.generateFinalResponse(
                "Registrá una búsqueda.",
                workflowResult
        )).thenReturn(finalResponse);

        // When
        ChatResult result = service.chat("Registrá una búsqueda.");

        // Then
        assertThat(result.reply())
                .contains("se registró")
                .contains("pendiente");

        assertThat(result.toolsUsed())
                .containsExactly("register_search", "get_search_count");

        verify(workflow).execute(SEARCH_ID);
        verify(agent).generateFinalResponse(
                "Registrá una búsqueda.",
                workflowResult
        );
    }

    @Test
    void generatesFinalResponseWhenCountExecutionFails() {

        // Given
        AgentResult agentResult = new AgentResult(
                "Registro realizado",
                20,
                8,
                List.of("register_search"),
                SEARCH_ID
        );

        ToolExecutionResult workflowResult =
                new ToolExecutionFailure(
                        "get_search_count",
                        ToolFailureType.UNAVAILABLE,
                        "Servicio temporalmente no disponible"
                );

        AgentFinalResponseResult finalResponse =
                new AgentFinalResponseResult(
                        "La búsqueda se registró, pero no fue posible obtener el conteo.",
                        30,
                        4
                );

        when(agent.execute("Registrá una búsqueda."))
                .thenReturn(agentResult);

        when(workflow.execute(SEARCH_ID))
                .thenReturn(workflowResult);

        when(agent.generateFinalResponse(
                "Registrá una búsqueda.",
                workflowResult
        )).thenReturn(finalResponse);

        // When
        ChatResult result = service.chat("Registrá una búsqueda.");

        // Then
        assertThat(result.reply())
                .contains("se registró")
                .contains("no fue posible obtener el conteo");

        assertThat(result.toolsUsed())
                .containsExactly("register_search", "get_search_count");

        verify(workflow).execute(SEARCH_ID);
        verify(agent).generateFinalResponse(
                "Registrá una búsqueda.",
                workflowResult
        );
    }

    @Test
    void propagatesAgentFailures() {

        // Given
        when(agent.execute("hola"))
                .thenThrow(new RuntimeException("Error del agente"));

        // When / Then
        assertThatThrownBy(() -> service.chat("hola"))
                .isInstanceOf(RuntimeException.class)
                .hasMessage("Error del agente");

        verifyNoInteractions(workflow);
    }
}