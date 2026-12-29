package com.dariomarranti.hotelassistant.eval;

import static org.assertj.core.api.Assertions.assertThat;

import com.dariomarranti.hotelassistant.adapter.out.llm.LlmProperties;
import com.dariomarranti.hotelassistant.adapter.out.llm.OpenAiCompatibleLlmClient;
import com.dariomarranti.hotelassistant.application.port.out.LlmClient;
import com.dariomarranti.hotelassistant.domain.ChatMessage;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.http.HttpClient;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * Mide al MODELO REAL dentro del sistema: le da cada mensaje de eval/model-cases.json (sin guion) y puntúa qué
 * herramienta eligió, con qué argumentos y qué quedó como resultado observable. Hotel-search y el catálogo
 * son falsos; el agente, el ToolExecutor, el serializador y el workflow son los de producción.
 *
 * <pre>
 * OLLAMA_INTEGRATION_ENABLED=true mvn -Dit.test=LiveModelEvaluationIntegrationTest verify
 * </pre>
 *
 * Variables opcionales: {@code LLM_BASE_URL} (por defecto http://localhost:11434/v1), {@code LLM_MODEL}
 * (llama3.1:8b), {@code LLM_API_KEY}, {@code EVAL_RUNS} (corridas por caso, 3), {@code EVAL_CASES} (ids separados
 * por coma), {@code EVAL_MIN_END_TO_END} y {@code EVAL_MIN_TOOL_SELECTION} (si se definen, el test falla por debajo).
 *
 * <p>Escribe target/eval-model-report.json y target/eval-model-report.md. Es una medición, no un gate: el modelo no
 * es determinístico y el cliente no fija la temperatura, así que dos corridas pueden diferir.
 */
@EnabledIfEnvironmentVariable(named = "OLLAMA_INTEGRATION_ENABLED", matches = "true")
@DisplayName("Evaluación del modelo real (requiere Ollama)")
class LiveModelEvaluationIntegrationTest {

    private static final String DATASET = "/eval/model-cases.json";

    @Test
    @DisplayName("mide selección de herramienta, argumentos y resultado de punta a punta")
    void measureTheRealModel() throws Exception {
        String baseUrl = env("LLM_BASE_URL", "http://localhost:11434/v1");
        String model = env("LLM_MODEL", "llama3.1:8b");
        int runsPerCase = Integer.parseInt(env("EVAL_RUNS", "3"));
        Set<String> onlyCases = Arrays.stream(env("EVAL_CASES", "").split(","))
                .map(String::trim).filter(id -> !id.isEmpty()).collect(Collectors.toSet());

        LlmClient client = realClient(baseUrl, model, env("LLM_API_KEY", ""));
        preflight(client, model, baseUrl);

        ModelCaseLoader.Dataset dataset = ModelCaseLoader.load(DATASET);
        List<ModelEvalAggregator.CaseRuns> all = new ArrayList<>();
        for (ModelCase modelCase : dataset.cases()) {
            if (!onlyCases.isEmpty() && !onlyCases.contains(modelCase.id())) {
                continue;
            }
            List<ModelEvalAggregator.RunRecord> runs = new ArrayList<>();
            for (int i = 0; i < runsPerCase; i++) {
                ModelRunner.Outcome outcome = ModelRunner.run(modelCase, client);
                int inputTokens = outcome.exchanges().stream().mapToInt(e -> e.reply().inputTokens()).sum();
                int outputTokens = outcome.exchanges().stream().mapToInt(e -> e.reply().outputTokens()).sum();
                runs.add(new ModelEvalAggregator.RunRecord(
                        ModelCaseEvaluator.evaluate(modelCase, outcome),
                        outcome.exchanges().size(), outcome.totalMillis(), inputTokens, outputTokens));
            }
            all.add(new ModelEvalAggregator.CaseRuns(modelCase, runs));
        }
        assertThat(all).as("ningún caso coincide con EVAL_CASES").isNotEmpty();

        ModelEvalReport report = ModelEvalAggregator.aggregate(model, dataset.version(), runsPerCase, all);
        String markdown = ModelEvalAggregator.toMarkdown(report);
        System.out.println(markdown);

        Path directory = Path.of("target");
        Files.createDirectories(directory);
        new ObjectMapper().writerWithDefaultPrettyPrinter()
                .writeValue(directory.resolve("eval-model-report.json").toFile(), report);
        Files.writeString(directory.resolve("eval-model-report.md"), markdown);

        assertMinimum("EVAL_MIN_END_TO_END", report.totals().endToEndRate(), "resultado de punta a punta");
        assertMinimum("EVAL_MIN_TOOL_SELECTION", report.totals().toolSelectionRate(), "selección de herramienta");
    }

    private static LlmClient realClient(String baseUrl, String model, String apiKey) {
        LlmProperties props = new LlmProperties("openai-compatible", apiKey, model, baseUrl, 512,
                Duration.ofSeconds(5), Duration.ofSeconds(180));
        JdkClientHttpRequestFactory factory = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(props.connectTimeout()).build());
        factory.setReadTimeout(props.readTimeout());
        RestClient restClient = RestClient.builder().baseUrl(props.baseUrl()).requestFactory(factory).build();
        return new OpenAiCompatibleLlmClient(restClient, props);
    }

    /** Falla rápido y con un mensaje útil si no hay modelo, en vez de reportar 0 % por errores de conexión. */
    private static void preflight(LlmClient client, String model, String baseUrl) {
        try {
            client.complete("Respondé solo con la palabra OK.", List.of(ChatMessage.user("Hola")), List.of());
        } catch (RuntimeException e) {
            throw new IllegalStateException(String.format(
                    "No se pudo llamar al modelo '%s' en %s. ¿Está corriendo Ollama y hiciste `ollama pull %s`? (%s)",
                    model, baseUrl, model, e.getMessage()), e);
        }
    }

    private static void assertMinimum(String variable, double actual, String label) {
        String value = System.getenv(variable);
        if (value != null && !value.isBlank()) {
            assertThat(actual).as("%s (%s)", label, variable).isGreaterThanOrEqualTo(Double.parseDouble(value));
        }
    }

    private static String env(String name, String defaultValue) {
        String value = System.getenv(name);
        return value == null || value.isBlank() ? defaultValue : value;
    }
}
