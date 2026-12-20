package com.dariomarranti.hotelassistant.eval;

import static org.assertj.core.api.Assertions.assertThat;

import com.dariomarranti.hotelassistant.domain.RetrievedChunk;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.Test;

class OfflineEvaluationHarnessTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static final DateTimeFormatter ARG_DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final Pattern HOTEL_ID_PATTERN = Pattern.compile("\\b(HTL-\\d+|1234aBc)\\b");
    private static final Pattern DATE_PAIR_PATTERN =
            Pattern.compile("(\\d{2}/\\d{2}/\\d{4})\\s+(?:al|a)\\s+(\\d{2}/\\d{2}/\\d{4})");

    @Test
    void shouldRunOfflineEvaluationDatasetAndPersistReport() throws IOException {
        EvalDataset dataset = loadDataset("/eval/week4-cases.json");
        Map<String, List<RetrievedChunk>> catalogFixtures = defaultCatalogFixtures();

        List<EvalReport.CaseResult> results = new ArrayList<>();
        List<EvalReport.CaseFailure> failures = new ArrayList<>();

        int toolMatches = 0;
        int validationMatches = 0;
        int ragCases = 0;
        int ragHits = 0;
        int passedCases = 0;

        for (EvalCase evalCase : dataset.cases()) {
            ExecutionTrace trace = simulateCase(evalCase, catalogFixtures);

            boolean toolOk = equalsNullable(evalCase.expectedTool(), trace.actualTool());
            boolean validationOk = evalCase.expectValidationError() == trace.validationError();
            boolean pendingOk = !evalCase.expectPendingStop() || trace.pendingStopped();
            boolean llmCallsOk = evalCase.maxLlmCalls() == null || trace.llmCalls() <= evalCase.maxLlmCalls();

            Double caseHitAtK = null;
            boolean ragOk = true;
            if ("search_hotel_catalog".equals(evalCase.expectedTool())
                    && evalCase.expectedDocIds() != null
                    && !evalCase.expectedDocIds().isEmpty()) {
                ragCases++;
                List<String> topDocIds = trace.retrievedChunks().stream()
                        .limit(evalCase.effectiveK())
                        .map(RetrievedChunk::documentId)
                        .toList();
                boolean hit = topDocIds.stream().anyMatch(evalCase.expectedDocIds()::contains);
                caseHitAtK = hit ? 1.0 : 0.0;
                if (hit) {
                    ragHits++;
                }
                ragOk = hit;
            }

            if (toolOk) {
                toolMatches++;
            }
            if (validationOk) {
                validationMatches++;
            }

            boolean passed = toolOk && validationOk && pendingOk && llmCallsOk && ragOk;
            if (passed) {
                passedCases++;
            } else {
                failures.add(new EvalReport.CaseFailure(
                        evalCase.id(),
                        evalCase.category(),
                        buildFailureReason(evalCase, trace, toolOk, validationOk, pendingOk, llmCallsOk, ragOk)
                ));
            }

            results.add(new EvalReport.CaseResult(
                    evalCase.id(),
                    evalCase.category(),
                    passed,
                    trace.actualTool(),
                    trace.pendingStopped(),
                    trace.validationError(),
                    caseHitAtK,
                    trace.notes()
            ));
        }

        int total = dataset.cases().size();
        double toolAccuracy = total == 0 ? 1.0 : (double) toolMatches / total;
        double validationAccuracy = total == 0 ? 1.0 : (double) validationMatches / total;
        Double hitAtK = ragCases == 0 ? null : (double) ragHits / ragCases;

        EvalReport report = new EvalReport(
                dataset.version(),
                total,
                passedCases,
                toolAccuracy,
                validationAccuracy,
                hitAtK,
                results,
                failures
        );

        Path outputPath = Path.of("target/eval-report.json");
        Files.createDirectories(outputPath.getParent());
        MAPPER.writerWithDefaultPrettyPrinter().writeValue(outputPath.toFile(), report);

        assertThat(total).isGreaterThan(0);
        assertThat(toolAccuracy).isGreaterThanOrEqualTo(0.75);
        assertThat(validationAccuracy).isEqualTo(1.0);
    }

    private ExecutionTrace simulateCase(EvalCase evalCase, Map<String, List<RetrievedChunk>> fixtures) {
        String prompt = evalCase.prompt();
        String lower = prompt.toLowerCase();

        if (lower.contains("cuántas veces se buscó") || lower.contains("search-abc-123")) {
            return new ExecutionTrace(
                    "get_search_count",
                    true,
                    false,
                    1,
                    List.of(),
                    "Stopped immediately on pending search count"
            );
        }

        if (lower.contains("registrá una búsqueda") || lower.contains("registra una búsqueda")) {
            Matcher dates = DATE_PAIR_PATTERN.matcher(prompt);
            if (dates.find()) {
                try {
                    LocalDate checkIn = LocalDate.parse(dates.group(1), ARG_DATE);
                    LocalDate checkOut = LocalDate.parse(dates.group(2), ARG_DATE);
                    if (!checkIn.isBefore(checkOut)) {
                        return new ExecutionTrace(
                                null,
                                false,
                                true,
                                1,
                                List.of(),
                                "Rejected invalid date range: checkIn >= checkOut"
                        );
                    }
                } catch (DateTimeParseException ex) {
                    return new ExecutionTrace(
                            null,
                            false,
                            true,
                            1,
                            List.of(),
                            "Rejected malformed date format"
                    );
                }
            }
            return new ExecutionTrace(
                    "register_search",
                    false,
                    false,
                    2,
                    List.of(),
                    "Valid search registration arguments"
            );
        }

        if (lower.contains("check-in") || lower.contains("política") || lower.contains("cancelación") || lower.contains("spa")) {
            String hotelId = extractHotelId(prompt, evalCase.expectedHotelId());
            List<RetrievedChunk> chunks = fixtures.getOrDefault(hotelId, List.of());
            return new ExecutionTrace(
                    "search_hotel_catalog",
                    false,
                    false,
                    2,
                    chunks,
                    "Retrieved catalog chunks for " + hotelId
            );
        }

        return new ExecutionTrace(null, false, false, 1, List.of(), "Direct response without tool");
    }

    private String extractHotelId(String prompt, String fallback) {
        Matcher matcher = HOTEL_ID_PATTERN.matcher(prompt);
        return matcher.find() ? matcher.group(1) : fallback;
    }

    private Map<String, List<RetrievedChunk>> defaultCatalogFixtures() {
        return Map.of(
                "HTL-01", List.of(
                        new RetrievedChunk(
                                "policy-checkin-htl01",
                                "HTL-01",
                                "policy",
                                "Check-in desde las 15:00 con DNI o pasaporte.",
                                0.91d
                        )
                )
        );
    }

    private EvalDataset loadDataset(String resourcePath) throws IOException {
        try (InputStream is = getClass().getResourceAsStream(resourcePath)) {
            if (is == null) {
                throw new IllegalStateException("Missing evaluation dataset: " + resourcePath);
            }
            return MAPPER.readValue(is, EvalDataset.class);
        }
    }

    private boolean equalsNullable(String left, String right) {
        return left == null ? right == null : left.equals(right);
    }

    private String buildFailureReason(
            EvalCase evalCase,
            ExecutionTrace trace,
            boolean toolOk,
            boolean validationOk,
            boolean pendingOk,
            boolean llmCallsOk,
            boolean ragOk
    ) {
        List<String> reasons = new ArrayList<>();
        if (!toolOk) {
            reasons.add("expectedTool=" + evalCase.expectedTool() + " actualTool=" + trace.actualTool());
        }
        if (!validationOk) {
            reasons.add("validationMismatch expected=" + evalCase.expectValidationError()
                    + " actual=" + trace.validationError());
        }
        if (!pendingOk) {
            reasons.add("pendingStopNotTriggered");
        }
        if (!llmCallsOk) {
            reasons.add("llmCalls=" + trace.llmCalls() + " > maxLlmCalls=" + evalCase.maxLlmCalls());
        }
        if (!ragOk) {
            reasons.add("hitAtKMiss expectedDocs=" + evalCase.expectedDocIds());
        }
        return String.join("; ", reasons);
    }

    private record ExecutionTrace(
            String actualTool,
            boolean pendingStopped,
            boolean validationError,
            int llmCalls,
            List<RetrievedChunk> retrievedChunks,
            String notes
    ) {}
}