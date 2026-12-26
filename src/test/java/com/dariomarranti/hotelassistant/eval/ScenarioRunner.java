package com.dariomarranti.hotelassistant.eval;

import com.dariomarranti.hotelassistant.application.ChatResult;
import com.dariomarranti.hotelassistant.application.ChatService;
import com.dariomarranti.hotelassistant.application.agent.HotelAssistantAgent;
import com.dariomarranti.hotelassistant.application.tool.ToolExecutionResultSerializer;
import com.dariomarranti.hotelassistant.application.tool.ToolExecutor;
import com.dariomarranti.hotelassistant.application.workflow.SearchCountWorkflow;
import com.dariomarranti.hotelassistant.domain.SearchParams;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;

/**
 * Ejecuta un escenario con el código real del asistente. Solo son falsos el modelo (guion), hotel-search y el
 * catálogo; el agente, el ToolExecutor, el serializador, el workflow y ChatService son los de producción,
 * con la misma configuración de topK y umbral que application.yml.
 */
final class ScenarioRunner {

    static final int CATALOG_TOP_K = 4;
    static final double CATALOG_MIN_SCORE = 0.55;
    private static final Clock FIXED_CLOCK = Clock.fixed(Instant.parse("2026-12-20T15:00:00Z"), ZoneOffset.UTC);

    /** Resultado observable de una ejecución. {@code error} es no-null si el sistema lanzó una excepción. */
    record Outcome(
            ChatResult result,
            RuntimeException error,
            List<ScriptedLlmClient.Call> llmCalls,
            List<SearchParams> registerCalls,
            List<String> countCalls,
            List<ScenarioCatalog.Call> catalogCalls) {
    }

    private ScenarioRunner() {
    }

    static Outcome run(Scenario scenario) {
        ObjectMapper mapper = new ObjectMapper();
        ScriptedLlmClient llm = new ScriptedLlmClient(scenario.llm());
        ScenarioGateway gateway = new ScenarioGateway(scenario.gateway());
        ScenarioCatalog catalog = new ScenarioCatalog(scenario.catalog());

        ToolExecutor executor = new ToolExecutor(gateway, catalog, mapper, CATALOG_TOP_K, CATALOG_MIN_SCORE);
        HotelAssistantAgent agent = new HotelAssistantAgent(
                llm, executor, new ToolExecutionResultSerializer(mapper), FIXED_CLOCK);
        ChatService chat = new ChatService(agent, new SearchCountWorkflow(gateway));

        ChatResult result = null;
        RuntimeException error = null;
        try {
            result = chat.chat(scenario.userMessage());
        } catch (RuntimeException e) {
            error = e;
        }
        return new Outcome(result, error, llm.calls(), gateway.registerCalls(), gateway.countCalls(), catalog.calls());
    }
}
