package com.dariomarranti.hotelassistant.eval;

import java.util.List;

public record EvalReport(
        String datasetVersion,
        int totalCases,
        int passedCases,
        double toolAccuracy,
        double validationAccuracy,
        Double hitAtK,
        List<CaseResult> results,
        List<CaseFailure> failures
) {
    public record CaseResult(
            String id,
            String category,
            boolean passed,
            String actualTool,
            boolean pendingStopped,
            boolean validationError,
            Double hitAtK,
            String notes
    ) {}

    public record CaseFailure(
            String id,
            String category,
            String reason
    ) {}
}