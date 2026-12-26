package com.dariomarranti.hotelassistant.eval;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Evaluación de regresión del asistente: ejecuta ChatService, el agente, ToolExecutor, el serializador y el
 * workflow reales con un modelo guionado y servicios externos falsos. Es determinística y corre en
 * {@code mvn test}. Escribe target/eval-report.json.
 *
 * <p>No evalúa si el modelo real elige bien las herramientas: eso necesita un LLM de verdad.
 */
@DisplayName("Evaluación de escenarios contra el agente real")
class AgentScenarioEvaluationTest {

    private static final String DATASET = "/eval/agent-scenarios.json";
    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Test
    @DisplayName("todos los escenarios se comportan como se espera")
    void everyScenarioBehavesAsExpected() throws IOException {
        ScenarioLoader.Dataset dataset = ScenarioLoader.load(DATASET);

        Map<String, int[]> perCategory = new LinkedHashMap<>();
        List<EvalReport.Failure> failures = new ArrayList<>();
        int passed = 0;

        for (Scenario scenario : dataset.scenarios()) {
            List<String> reasons = ScenarioChecker.check(scenario, ScenarioRunner.run(scenario));
            int[] counts = perCategory.computeIfAbsent(scenario.category(), key -> new int[2]);
            counts[0]++;
            if (reasons.isEmpty()) {
                counts[1]++;
                passed++;
            } else {
                failures.add(new EvalReport.Failure(scenario.id(), scenario.category(), reasons));
            }
        }

        Map<String, EvalReport.CategoryResult> byCategory = new LinkedHashMap<>();
        perCategory.forEach((category, counts) ->
                byCategory.put(category, new EvalReport.CategoryResult(counts[0], counts[1])));
        int total = dataset.scenarios().size();
        EvalReport report = new EvalReport(
                dataset.version(), total, passed, total == 0 ? 0.0 : (double) passed / total, byCategory, failures);

        Path output = Path.of("target", "eval-report.json");
        Files.createDirectories(output.getParent());
        MAPPER.writerWithDefaultPrettyPrinter().writeValue(output.toFile(), report);

        assertThat(failures)
                .as("escenarios con diferencias:%n%s", describe(failures))
                .isEmpty();
    }

    @Test
    @DisplayName("el dataset está bien formado: ids únicos, categorías y guiones")
    void datasetIsWellFormed() throws IOException {
        List<Scenario> scenarios = ScenarioLoader.load(DATASET).scenarios();

        assertThat(scenarios).hasSizeGreaterThanOrEqualTo(25);
        assertThat(scenarios.stream().map(Scenario::id).collect(Collectors.toSet())).hasSameSizeAs(scenarios);
        assertThat(scenarios.stream().map(Scenario::category).collect(Collectors.toSet()))
                .containsAll(Set.of("register", "count", "catalog", "robustness", "conversation"));
        assertThat(scenarios).allSatisfy(scenario -> {
            assertThat(scenario.llm()).as("guion de %s", scenario.id()).isNotEmpty();
            assertThat(scenario.userMessage()).as("mensaje de %s", scenario.id()).isNotBlank();
        });
    }

    // ---- el harness tiene que poder fallar: si no, no vale nada ----

    private static Scenario happyPath() throws IOException {
        return ScenarioLoader.load(DATASET).scenarios().stream()
                .filter(s -> s.id().equals("register-happy-path"))
                .findFirst()
                .orElseThrow();
    }

    private static Scenario withExpect(Scenario s, Scenario.Expect expect) {
        return new Scenario(s.id(), s.category(), s.description(), s.userMessage(), s.llm(),
                s.gateway(), s.catalog(), expect);
    }

    private static Scenario.Expect expectOnly(java.util.function.UnaryOperator<ExpectBuilder> customize) {
        return customize.apply(new ExpectBuilder()).build();
    }

    @Test
    @DisplayName("el checker detecta una expectativa incumplida de cada tipo")
    void checkerDetectsEveryKindOfMismatch() throws IOException {
        Scenario base = happyPath();
        ScenarioRunner.Outcome outcome = ScenarioRunner.run(base);
        assertThat(ScenarioChecker.check(base, outcome)).as("el escenario base debe pasar").isEmpty();

        assertThat(ScenarioChecker.check(withExpect(base, expectOnly(b -> b.toolsUsed(List.of("get_search_count")))), outcome))
                .anyMatch(reason -> reason.startsWith("toolsUsed"));
        assertThat(ScenarioChecker.check(withExpect(base, expectOnly(b -> b.llmCalls(9))), outcome))
                .anyMatch(reason -> reason.startsWith("llmCalls"));
        assertThat(ScenarioChecker.check(withExpect(base, expectOnly(b -> b.replyEquals("otra cosa"))), outcome))
                .anyMatch(reason -> reason.startsWith("reply"));
        assertThat(ScenarioChecker.check(withExpect(base, expectOnly(b -> b.modelSaw(List.of("texto-que-no-existe")))), outcome))
                .anyMatch(reason -> reason.contains("no recibió"));
        assertThat(ScenarioChecker.check(withExpect(base, expectOnly(b -> b.modelDidNotSee(List.of("\"count\":5")))), outcome))
                .anyMatch(reason -> reason.contains("no debía"));
        assertThat(ScenarioChecker.check(withExpect(base, expectOnly(b -> b.countCalls(List.of("otro-id")))), outcome))
                .anyMatch(reason -> reason.startsWith("countCalls"));
        assertThat(ScenarioChecker.check(withExpect(base, expectOnly(b -> b.toolsOfferedOnLastCall(3))), outcome))
                .anyMatch(reason -> reason.contains("última llamada"));
    }

    @Test
    @DisplayName("si el agente pide más turnos de los que tiene el guion, el escenario falla con un mensaje claro")
    void scriptOverrunIsReported() throws IOException {
        Scenario base = happyPath();
        Scenario truncated = new Scenario(base.id(), base.category(), base.description(), base.userMessage(),
                base.llm().subList(0, 1), base.gateway(), base.catalog(), base.expect());

        List<String> reasons = ScenarioChecker.check(truncated, ScenarioRunner.run(truncated));

        assertThat(reasons).singleElement().asString().contains("guion");
    }

    private static String describe(List<EvalReport.Failure> failures) {
        return failures.stream()
                .map(f -> String.format("- %s (%s): %s", f.id(), f.category(), String.join(" | ", f.reasons())))
                .collect(Collectors.joining("\n"));
    }

    /** Arma un Expect con solo los campos que cada prueba necesita. */
    private static final class ExpectBuilder {
        private String replyEquals;
        private List<String> toolsUsed;
        private Integer llmCalls;
        private List<String> countCalls;
        private List<String> modelSaw;
        private List<String> modelDidNotSee;
        private Integer toolsOfferedOnLastCall;

        ExpectBuilder replyEquals(String value) { this.replyEquals = value; return this; }
        ExpectBuilder toolsUsed(List<String> value) { this.toolsUsed = value; return this; }
        ExpectBuilder llmCalls(int value) { this.llmCalls = value; return this; }
        ExpectBuilder countCalls(List<String> value) { this.countCalls = value; return this; }
        ExpectBuilder modelSaw(List<String> value) { this.modelSaw = value; return this; }
        ExpectBuilder modelDidNotSee(List<String> value) { this.modelDidNotSee = value; return this; }
        ExpectBuilder toolsOfferedOnLastCall(int value) { this.toolsOfferedOnLastCall = value; return this; }

        Scenario.Expect build() {
            return new Scenario.Expect(replyEquals, null, toolsUsed, llmCalls, null, countCalls, null,
                    modelSaw, modelDidNotSee, null, toolsOfferedOnLastCall, null);
        }
    }
}
