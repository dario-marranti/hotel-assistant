package com.dariomarranti.hotelassistant.application;

import com.dariomarranti.hotelassistant.application.agent.AgentFinalResponseResult;
import com.dariomarranti.hotelassistant.application.agent.AgentResult;
import com.dariomarranti.hotelassistant.application.agent.HotelAssistantAgent;
import com.dariomarranti.hotelassistant.application.tool.ToolExecutionResult;
import com.dariomarranti.hotelassistant.application.workflow.SearchRegistrationWorkflow;

import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

@Service
public class ChatService {

    private final HotelAssistantAgent agent;
    private final SearchRegistrationWorkflow searchRegistrationWorkflow;

    public ChatService(
            HotelAssistantAgent agent,
            SearchRegistrationWorkflow searchRegistrationWorkflow
    ) {
        this.agent = agent;
        this.searchRegistrationWorkflow = searchRegistrationWorkflow;
    }

    public ChatResult chat(String userMessage) {

        // Primera etapa: ejecutar el agente.
        AgentResult agentResult = agent.execute(userMessage);

        // Si no hubo registro, devolver directamente el resultado.
        if (agentResult.registeredSearchId() == null) {
            return toChatResult(agentResult);
        }

        // Segunda etapa: ejecutar el workflow.
        ToolExecutionResult workflowResult =
                searchRegistrationWorkflow.execute(
                        agentResult.registeredSearchId()
                );

        // Tercera etapa: generar respuesta final.
        AgentFinalResponseResult finalResponse =
                agent.generateFinalResponse(userMessage, workflowResult);

        // Acumular herramientas utilizadas.
        List<String> toolsUsed = new ArrayList<>(agentResult.toolsUsed());
        toolsUsed.add("get_search_count");

        // Construir resultado final.
        return new ChatResult(
                finalResponse.reply(),
                agentResult.inputTokens() + finalResponse.inputTokens(),
                agentResult.outputTokens() + finalResponse.outputTokens(),
                toolsUsed
        );
    }

    private ChatResult toChatResult(AgentResult result) {
        return new ChatResult(
                result.reply(),
                result.inputTokens(),
                result.outputTokens(),
                result.toolsUsed()
        );
    }
}