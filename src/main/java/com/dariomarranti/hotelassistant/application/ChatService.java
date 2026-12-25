package com.dariomarranti.hotelassistant.application;

import com.dariomarranti.hotelassistant.application.agent.AgentFinalResponseResult;
import com.dariomarranti.hotelassistant.application.agent.AgentResult;
import com.dariomarranti.hotelassistant.application.agent.HotelAssistantAgent;
import com.dariomarranti.hotelassistant.application.tool.ToolExecutionResult;
import com.dariomarranti.hotelassistant.application.tool.ToolExecutor;
import com.dariomarranti.hotelassistant.application.workflow.SearchCountWorkflow;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * Orquesta una conversación: el agente decide y ejecuta herramientas; si registró una búsqueda,
 * el conteo se consulta por un workflow determinístico y el modelo solo redacta la respuesta final.
 */
@Service
public class ChatService {

    private final HotelAssistantAgent agent;
    private final SearchCountWorkflow searchCountWorkflow;

    public ChatService(HotelAssistantAgent agent, SearchCountWorkflow searchCountWorkflow) {
        this.agent = agent;
        this.searchCountWorkflow = searchCountWorkflow;
    }

    public ChatResult chat(String userMessage) {
        AgentResult agentResult = agent.execute(userMessage);

        if (agentResult.registeredSearchId() == null) {
            return new ChatResult(
                    agentResult.reply(),
                    agentResult.inputTokens(),
                    agentResult.outputTokens(),
                    agentResult.toolsUsed());
        }

        ToolExecutionResult countResult = searchCountWorkflow.execute(agentResult.registeredSearchId());
        AgentFinalResponseResult finalResponse = agent.generateFinalResponse(userMessage, countResult);

        List<String> toolsUsed = new ArrayList<>(agentResult.toolsUsed());
        toolsUsed.add(ToolExecutor.GET_SEARCH_COUNT);

        return new ChatResult(
                finalResponse.reply(),
                agentResult.inputTokens() + finalResponse.inputTokens(),
                agentResult.outputTokens() + finalResponse.outputTokens(),
                toolsUsed);
    }
}
