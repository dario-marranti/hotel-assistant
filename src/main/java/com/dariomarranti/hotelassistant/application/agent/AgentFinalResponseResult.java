package com.dariomarranti.hotelassistant.application.agent;

public record AgentFinalResponseResult(
        String reply,
        int inputTokens,
        int outputTokens
) {
}