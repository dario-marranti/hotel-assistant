package com.dariomarranti.hotelassistant.application;

import java.util.List;

public record ChatResult(String reply, int inputTokens, int outputTokens, List<String> toolsUsed) {
}
