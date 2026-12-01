package com.dariomarranti.hotelassistant.application.port.out;

public record LlmReply(String text, int inputTokens, int outputTokens) {
}
