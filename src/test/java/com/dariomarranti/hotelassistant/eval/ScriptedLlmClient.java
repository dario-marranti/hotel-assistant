package com.dariomarranti.hotelassistant.eval;

import com.dariomarranti.hotelassistant.application.port.out.LlmClient;
import com.dariomarranti.hotelassistant.application.port.out.LlmReply;
import com.dariomarranti.hotelassistant.domain.ChatMessage;
import com.dariomarranti.hotelassistant.domain.ToolCall;
import com.dariomarranti.hotelassistant.domain.ToolSpec;
import java.util.ArrayList;
import java.util.List;

/** LLM falso: responde con el guion, en orden, y registra exactamente lo que recibió en cada llamada. */
final class ScriptedLlmClient implements LlmClient {

    /** Lo que el agente le mandó al modelo en una llamada. */
    record Call(String systemPrompt, List<ChatMessage> messages, List<ToolSpec> tools) {
    }

    private final List<Scenario.LlmTurn> script;
    private final List<Call> calls = new ArrayList<>();

    ScriptedLlmClient(List<Scenario.LlmTurn> script) {
        this.script = script;
    }

    @Override
    public LlmReply complete(String systemPrompt, List<ChatMessage> messages, List<ToolSpec> tools) {
        calls.add(new Call(systemPrompt, List.copyOf(messages), List.copyOf(tools)));
        int index = calls.size() - 1;
        if (index >= script.size()) {
            throw new IllegalStateException(String.format(
                    "El agente hizo %d llamadas al modelo pero el guion solo tiene %d turnos",
                    calls.size(), script.size()));
        }
        Scenario.LlmTurn turn = script.get(index);
        List<ToolCall> toolCalls = new ArrayList<>();
        for (int i = 0; i < turn.toolCalls().size(); i++) {
            Scenario.ToolCallSpec spec = turn.toolCalls().get(i);
            toolCalls.add(new ToolCall(String.format("call-%d-%d", index + 1, i + 1), spec.name(), spec.argumentsJson()));
        }
        return new LlmReply(turn.text(), toolCalls, 10, 5);
    }

    List<Call> calls() {
        return calls;
    }
}
