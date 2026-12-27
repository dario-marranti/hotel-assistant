package com.dariomarranti.hotelassistant.eval;

import java.util.List;
import java.util.Map;

/**
 * Resultado de evaluar un modelo real: cuántas veces acertó, por caso y por categoría. Es una MEDICIÓN con pocas
 * corridas por caso (un modelo local no es determinístico): leer los conteos, no solo los porcentajes.
 */
public record ModelEvalReport(
        String model,
        String datasetVersion,
        int runsPerCase,
        Totals totals,
        Map<String, Totals> byCategory,
        List<CaseSummary> cases) {

    /** Conteos y tasas. arguments* cuenta solo las corridas donde se evalúan argumentos. */
    public record Totals(
            int runs,
            int endToEndPassed,
            double endToEndRate,
            int toolSelectionEvaluated,
            int toolSelectionPassed,
            double toolSelectionRate,
            int argumentsEvaluated,
            int argumentsPassed,
            double argumentsRate) {
    }

    public record CaseSummary(
            String id,
            String category,
            int runs,
            int endToEndPassed,
            int toolSelectionEvaluated,
            int toolSelectionPassed,
            int argumentsEvaluated,
            int argumentsPassed,
            double avgLlmCalls,
            double avgLatencyMs,
            long inputTokens,
            long outputTokens,
            Map<String, Integer> failureReasons) {
    }
}
