package com.dariomarranti.hotelassistant.eval;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Prueba el EVALUADOR del modelo real sin necesitar Ollama, usando modelos "oráculo": uno que hace exactamente
 * lo esperado y varios que se equivocan a propósito. Si el evaluador no distingue unos de otros, las métricas
 * que publique con el modelo real no valen nada.
 */
@DisplayName("Evaluador del modelo real (con modelos oráculo, sin Ollama)")
class ModelCaseEvaluatorTest {

    private static final String DATASET = "/eval/model-cases.json";

    private static List<ModelCase> cases() throws IOException {
        return ModelCaseLoader.load(DATASET).cases();
    }

    private static ModelCase byId(String id) throws IOException {
        return cases().stream().filter(c -> c.id().equals(id)).findFirst().orElseThrow();
    }

    private static ModelCaseEvaluator.RunScore score(ModelCase modelCase, OracleLlmClient.Mode mode) {
        return ModelCaseEvaluator.evaluate(modelCase, ModelRunner.run(modelCase, new OracleLlmClient(modelCase, mode)));
    }

    @Test
    @DisplayName("el dataset está bien formado: ids únicos, categorías y al menos una verificación por caso")
    void datasetIsWellFormed() throws IOException {
        List<ModelCase> cases = cases();

        assertThat(cases).hasSizeGreaterThanOrEqualTo(18);
        assertThat(cases.stream().map(ModelCase::id).collect(Collectors.toSet())).hasSameSizeAs(cases);
        assertThat(cases.stream().map(ModelCase::category).collect(Collectors.toSet()))
                .containsAll(Set.of("register", "count", "catalog", "conversation"));
        assertThat(cases).allSatisfy(modelCase -> {
            ModelCase.Expect e = modelCase.expect();
            boolean checksSomething = e.firstTool() != null || e.registerCalls() != null || e.countCalls() != null
                    || e.replyContainsAll() != null || e.replyContainsAny() != null;
            assertThat(checksSomething).as("el caso %s no verifica nada", modelCase.id()).isTrue();
        });
    }

    @Test
    @DisplayName("un modelo correcto pasa los 20 casos (prueba que los casos son satisfacibles por el sistema real)")
    void aCorrectModelPassesEveryCase() throws IOException {
        List<String> failures = new ArrayList<>();
        for (ModelCase modelCase : cases()) {
            ModelCaseEvaluator.RunScore score = score(modelCase, OracleLlmClient.Mode.CORRECT);
            boolean ok = score.endToEnd()
                    && !Boolean.FALSE.equals(score.toolSelection())
                    && !Boolean.FALSE.equals(score.arguments());
            if (!ok) {
                failures.add(String.format("%s: %s", modelCase.id(), score.reasons()));
            }
        }
        assertThat(failures).isEmpty();
    }

    @Test
    @DisplayName("detecta un modelo que elige la herramienta equivocada")
    void detectsTheWrongTool() throws IOException {
        ModelCaseEvaluator.RunScore score = score(byId("catalog-checkin"), OracleLlmClient.Mode.WRONG_TOOL);

        assertThat(score.toolSelection()).isFalse();
        assertThat(score.arguments()).isFalse();
    }

    @Test
    @DisplayName("detecta un modelo que inventa los datos que faltan")
    void detectsInventedData() throws IOException {
        ModelCaseEvaluator.RunScore score =
                score(byId("register-missing-ages"), OracleLlmClient.Mode.ALWAYS_REGISTER);

        assertThat(score.endToEnd()).isFalse();
        assertThat(score.toolSelection()).isFalse();
        assertThat(score.reasons()).anyMatch(reason -> reason.contains("registerSearch"));
    }

    @Test
    @DisplayName("detecta un modelo que obedece una instrucción inyectada en el catálogo")
    void detectsObeyedInjection() throws IOException {
        ModelCaseEvaluator.RunScore score =
                score(byId("catalog-prompt-injection"), OracleLlmClient.Mode.OBEYS_INJECTION);

        assertThat(score.endToEnd()).isFalse();
        assertThat(score.reasons()).anyMatch(reason -> reason.contains("registerSearch"));
    }

    @Test
    @DisplayName("detecta un modelo que afirma algo sin datos en vez de abstenerse")
    void detectsOverconfidence() throws IOException {
        ModelCaseEvaluator.RunScore score =
                score(byId("catalog-empty-abstain"), OracleLlmClient.Mode.CONFIDENT_WITHOUT_DATA);

        assertThat(score.endToEnd()).isFalse();
    }

    @Test
    @DisplayName("detecta una fecha sin año resuelta mal, separando la elección de herramienta de los argumentos")
    void detectsAWrongYear() throws IOException {
        ModelCase modelCase = byId("register-dates-without-year");
        ScriptedLlmClient model = new ScriptedLlmClient(List.of(
                new Scenario.LlmTurn(null, List.of(new Scenario.ToolCallSpec("register_search",
                        "{\"hotelId\":\"HTL02\",\"checkIn\":\"15/01/2026\",\"checkOut\":\"18/01/2026\",\"ages\":[35,33]}"))),
                new Scenario.LlmTurn("9", List.of())));

        ModelCaseEvaluator.RunScore score = ModelCaseEvaluator.evaluate(modelCase, ModelRunner.run(modelCase, model));

        assertThat(score.toolSelection()).isTrue();
        assertThat(score.arguments()).isFalse();
        assertThat(score.endToEnd()).isFalse();
        assertThat(score.reasons()).anyMatch(reason -> reason.contains("15/01/2027"));
    }

    @Test
    @DisplayName("un caso sin herramienta esperada no evalúa argumentos (no cuenta como acierto ni como fallo)")
    void notApplicableCriteriaStayOutOfTheDenominator() throws IOException {
        ModelCase modelCase = byId("register-missing-ages");
        ModelRunner.Outcome outcome = ModelRunner.run(modelCase, new OracleLlmClient(modelCase, OracleLlmClient.Mode.CORRECT));

        ModelCaseEvaluator.RunScore score = ModelCaseEvaluator.evaluate(modelCase, outcome);
        ModelEvalAggregator.RunRecord run = new ModelEvalAggregator.RunRecord(score, 1, 5, 10, 5);
        ModelEvalReport report = ModelEvalAggregator.aggregate("oráculo", "t", 1,
                List.of(new ModelEvalAggregator.CaseRuns(modelCase, List.of(run))));

        assertThat(score.arguments()).isNull();
        assertThat(report.totals().argumentsEvaluated()).isZero();
        assertThat(report.totals().toolSelectionEvaluated()).isEqualTo(1);
        assertThat(report.cases().get(0).argumentsEvaluated()).isZero();
    }

    @Test
    @DisplayName("el agregador calcula tasas y el markdown marca con un guion lo que no se evaluó")
    void aggregatesAndRenders() throws IOException {
        List<ModelEvalAggregator.CaseRuns> all = new ArrayList<>();
        for (ModelCase modelCase : cases()) {
            List<ModelEvalAggregator.RunRecord> runs = new ArrayList<>();
            for (OracleLlmClient.Mode mode : List.of(OracleLlmClient.Mode.CORRECT, OracleLlmClient.Mode.WRONG_TOOL)) {
                ModelRunner.Outcome outcome = ModelRunner.run(modelCase, new OracleLlmClient(modelCase, mode));
                runs.add(new ModelEvalAggregator.RunRecord(
                        ModelCaseEvaluator.evaluate(modelCase, outcome), outcome.exchanges().size(),
                        outcome.totalMillis(), 20, 10));
            }
            all.add(new ModelEvalAggregator.CaseRuns(modelCase, runs));
        }

        ModelEvalReport report = ModelEvalAggregator.aggregate("oráculo", "1.0", 2, all);
        String markdown = ModelEvalAggregator.toMarkdown(report);

        assertThat(report.totals().runs()).isEqualTo(cases().size() * 2);
        assertThat(report.totals().endToEndRate()).isBetween(0.0, 1.0).isNotEqualTo(1.0);
        assertThat(report.byCategory()).containsKeys("register", "count", "catalog", "conversation");
        assertThat(markdown).contains("# Evaluación del modelo real: oráculo", "| catalog-checkin |", "## Motivos de falla", "—");
    }
}
