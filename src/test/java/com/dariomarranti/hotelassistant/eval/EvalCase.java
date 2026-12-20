package com.dariomarranti.hotelassistant.eval;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import java.util.List;

@JsonIgnoreProperties(ignoreUnknown = true)
public record EvalCase(
        String id,
        String category,
        String prompt,
        String expectedTool,
        String expectedHotelId,
        List<String> expectedDocIds,
        int k,
        boolean expectPendingStop,
        boolean expectValidationError,
        Integer maxLlmCalls
) {
    public int effectiveK() {
        return k > 0 ? k : 3;
    }
}