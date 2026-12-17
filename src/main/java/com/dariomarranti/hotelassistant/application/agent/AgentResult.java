package com.dariomarranti.hotelassistant.application.agent;

import java.util.List;

public record AgentResult(
        String reply,
        int inputTokens,
        int outputTokens,
        List<String> toolsUsed,
        String registeredSearchId
) {
    public AgentResult {
        toolsUsed = List.copyOf(toolsUsed);
    }
}