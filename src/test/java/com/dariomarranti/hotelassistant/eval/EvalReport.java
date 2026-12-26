package com.dariomarranti.hotelassistant.eval;

import java.util.List;
import java.util.Map;

/**
 * Resultado de ejecutar los escenarios contra el código real. NO mide la calidad del modelo (el modelo es un
 * guion): mide que el sistema se comporte bien ante lo que el modelo y los servicios puedan hacer.
 */
public record EvalReport(
        String datasetVersion,
        int totalScenarios,
        int passedScenarios,
        double passRate,
        Map<String, CategoryResult> byCategory,
        List<Failure> failures) {

    public record CategoryResult(int total, int passed) {
    }

    public record Failure(String id, String category, List<String> reasons) {
    }
}
