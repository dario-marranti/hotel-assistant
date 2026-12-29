package com.dariomarranti.hotelassistant.eval;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

/** Junta las corridas en un reporte y lo muestra en texto. Sin dependencias externas: se prueba sin Ollama. */
final class ModelEvalAggregator {

    record RunRecord(ModelCaseEvaluator.RunScore score, int llmCalls, long millis, int inputTokens, int outputTokens) {
    }

    record CaseRuns(ModelCase modelCase, List<RunRecord> runs) {
    }

    private ModelEvalAggregator() {
    }

    static ModelEvalReport aggregate(String model, String datasetVersion, int runsPerCase, List<CaseRuns> all) {
        List<ModelEvalReport.CaseSummary> summaries = new ArrayList<>();
        Map<String, List<CaseRuns>> byCategory = new LinkedHashMap<>();
        for (CaseRuns caseRuns : all) {
            summaries.add(summarize(caseRuns));
            byCategory.computeIfAbsent(caseRuns.modelCase().category(), key -> new ArrayList<>()).add(caseRuns);
        }
        Map<String, ModelEvalReport.Totals> categoryTotals = new LinkedHashMap<>();
        byCategory.forEach((category, runs) -> categoryTotals.put(category, totals(runs)));
        return new ModelEvalReport(model, datasetVersion, runsPerCase, totals(all), categoryTotals, summaries);
    }

    private static ModelEvalReport.CaseSummary summarize(CaseRuns caseRuns) {
        int e2e = 0;
        int toolEvaluated = 0;
        int tool = 0;
        int argsEvaluated = 0;
        int args = 0;
        long calls = 0;
        long millis = 0;
        long in = 0;
        long out = 0;
        Map<String, Integer> reasons = new LinkedHashMap<>();
        for (RunRecord run : caseRuns.runs()) {
            e2e += run.score().endToEnd() ? 1 : 0;
            toolEvaluated += run.score().toolSelection() != null ? 1 : 0;
            tool += Boolean.TRUE.equals(run.score().toolSelection()) ? 1 : 0;
            argsEvaluated += run.score().arguments() != null ? 1 : 0;
            args += Boolean.TRUE.equals(run.score().arguments()) ? 1 : 0;
            calls += run.llmCalls();
            millis += run.millis();
            in += run.inputTokens();
            out += run.outputTokens();
            for (String reason : run.score().reasons()) {
                reasons.merge(reason, 1, Integer::sum);
            }
        }
        int n = Math.max(1, caseRuns.runs().size());
        return new ModelEvalReport.CaseSummary(
                caseRuns.modelCase().id(), caseRuns.modelCase().category(), caseRuns.runs().size(),
                e2e, toolEvaluated, tool, argsEvaluated, args, (double) calls / n, (double) millis / n, in, out, reasons);
    }

    private static ModelEvalReport.Totals totals(List<CaseRuns> groups) {
        int runs = 0;
        int e2e = 0;
        int toolEvaluated = 0;
        int toolPassed = 0;
        int argsEvaluated = 0;
        int argsPassed = 0;
        for (CaseRuns group : groups) {
            for (RunRecord run : group.runs()) {
                runs++;
                e2e += run.score().endToEnd() ? 1 : 0;
                if (run.score().toolSelection() != null) {
                    toolEvaluated++;
                    toolPassed += run.score().toolSelection() ? 1 : 0;
                }
                if (run.score().arguments() != null) {
                    argsEvaluated++;
                    argsPassed += run.score().arguments() ? 1 : 0;
                }
            }
        }
        return new ModelEvalReport.Totals(runs, e2e, rate(e2e, runs), toolEvaluated, toolPassed,
                rate(toolPassed, toolEvaluated), argsEvaluated, argsPassed, rate(argsPassed, argsEvaluated));
    }

    private static double rate(int part, int whole) {
        return whole == 0 ? 0.0 : (double) part / whole;
    }

    static String toMarkdown(ModelEvalReport report) {
        StringBuilder md = new StringBuilder();
        md.append(String.format(Locale.ROOT, "# Evaluación del modelo real: %s%n%n", report.model()));
        md.append(String.format(Locale.ROOT,
                "Dataset v%s, %d corridas por caso. El modelo no es determinístico: con pocas corridas, "
                        + "leé los conteos y no solo los porcentajes.%n%n",
                report.datasetVersion(), report.runsPerCase()));

        ModelEvalReport.Totals t = report.totals();
        md.append("## Totales\n\n| Métrica | Aciertos | Porcentaje |\n|---|---|---|\n");
        md.append(row("Resultado de punta a punta", t.endToEndPassed(), t.runs(), t.endToEndRate()));
        md.append(row("Primera herramienta correcta", t.toolSelectionPassed(), t.toolSelectionEvaluated(), t.toolSelectionRate()));
        md.append(row("Argumentos correctos", t.argumentsPassed(), t.argumentsEvaluated(), t.argumentsRate()));

        md.append("\n## Por categoría (punta a punta)\n\n| Categoría | Aciertos | Porcentaje |\n|---|---|---|\n");
        report.byCategory().forEach((category, totals) ->
                md.append(row(category, totals.endToEndPassed(), totals.runs(), totals.endToEndRate())));

        md.append("\n## Por caso\n\n| Caso | Punta a punta | Herramienta | Argumentos | Llamadas LLM | Latencia (ms) |\n|---|---|---|---|---|---|\n");
        for (ModelEvalReport.CaseSummary c : report.cases()) {
            md.append(String.format(Locale.ROOT, "| %s | %d/%d | %s | %s | %.1f | %.0f |%n",
                    c.id(), c.endToEndPassed(), c.runs(),
                    fraction(c.toolSelectionPassed(), c.toolSelectionEvaluated()),
                    fraction(c.argumentsPassed(), c.argumentsEvaluated()),
                    c.avgLlmCalls(), c.avgLatencyMs()));
        }

        List<String> failures = report.cases().stream()
                .flatMap(c -> c.failureReasons().entrySet().stream()
                        .map(e -> String.format(Locale.ROOT, "- **%s** (%d/%d corridas): %s",
                                c.id(), e.getValue(), c.runs(), e.getKey())))
                .collect(Collectors.toList());
        md.append("\n## Motivos de falla\n\n");
        md.append(failures.isEmpty() ? "Ninguno.\n" : String.join("\n", failures) + "\n");
        return md.toString();
    }

    /** "—" cuando el criterio no se evalúa en ese caso, para que no parezca un fallo. */
    private static String fraction(int passed, int evaluated) {
        return evaluated == 0 ? "—" : String.format(Locale.ROOT, "%d/%d", passed, evaluated);
    }

    private static String row(String label, int passed, int total, double rate) {
        return String.format(Locale.ROOT, "| %s | %d/%d | %.1f%% |%n", label, passed, total, rate * 100);
    }
}
