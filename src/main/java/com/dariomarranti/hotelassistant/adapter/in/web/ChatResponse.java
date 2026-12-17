package com.dariomarranti.hotelassistant.adapter.in.web;

import java.util.List;

public record ChatResponse(String reply, int inputTokens, int outputTokens, List<String> toolsUsed) {
}
