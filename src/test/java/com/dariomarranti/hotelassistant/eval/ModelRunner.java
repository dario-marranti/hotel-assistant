package com.dariomarranti.hotelassistant.eval;

import com.dariomarranti.hotelassistant.application.ChatResult;
import com.dariomarranti.hotelassistant.application.ChatService;
import com.dariomarranti.hotelassistant.application.agent.HotelAssistantAgent;
import com.dariomarranti.hotelassistant.application.port.out.LlmClient;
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
 * Ejecuta un caso con el sistema real y un modelo cualquiera (el real, o un oráculo en los tests del
 * evaluador). El reloj fijo hace que "hoy" sea siempre 20/12/2026 para que las fechas sin año sean reproducibles.
 */
final class ModelRunner {

    static final Clock FIXED_CLOCK = Clock.fixed(Instant.parse("2026-12-20T15:00:00Z"), ZoneOffset.UTC);

    record Outcome(
            ChatResult result,
            RuntimeException error,
            List<RecordingLlmClient.Exchange> exchanges,
            List<SearchParams> registerCalls,
            List<String> countCalls,
            List<ScenarioCatalog.Call> catalogCalls,
            long totalMillis) {
    }

    private ModelRunner() {
    }

    static Outcome run(ModelCase modelCase, LlmClient model) {
        ObjectMapper mapper = new ObjectMapper();
        RecordingLlmClient recording = new RecordingLlmClient(model);
        ScenarioGateway gateway = new ScenarioGateway(modelCase.gateway());
        ScenarioCatalog catalog = new ScenarioCatalog(modelCase.catalog());

        ToolExecutor executor = new ToolExecutor(
                gateway, catalog, mapper, ScenarioRunner.CATALOG_TOP_K, ScenarioRunner.CATALOG_MIN_SCORE);
        HotelAssistantAgent agent = new HotelAssistantAgent(
                recording, executor, new ToolExecutionResultSerializer(mapper), FIXED_CLOCK);
        ChatService chat = new ChatService(agent, new SearchCountWorkflow(gateway));

        long start = System.nanoTime();
        ChatResult result = null;
        RuntimeException error = null;
        try {
            result = chat.chat(modelCase.userMessage());
        } catch (RuntimeException e) {
            error = e;
        }
        long millis = (System.nanoTime() - start) / 1_000_000;
        return new Outcome(result, error, recording.exchanges(), gateway.registerCalls(), gateway.countCalls(),
                catalog.calls(), millis);
    }
}
