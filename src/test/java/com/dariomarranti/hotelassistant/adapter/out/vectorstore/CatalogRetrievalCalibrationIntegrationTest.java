package com.dariomarranti.hotelassistant.adapter.out.vectorstore;

import com.dariomarranti.hotelassistant.domain.CatalogDocument;
import com.dariomarranti.hotelassistant.domain.RetrievedChunk;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.SimpleVectorStore;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Herramienta de calibración (no es un test funcional): mide qué puntaje de similitud obtiene cada
 * documento del catálogo para un conjunto de consultas, con el modelo de embeddings real de Ollama,
 * y barre umbrales para elegir {@code assistant.rag.min-score} con datos.
 *
 * <p>Compara dos variantes: texto tal cual y con los prefijos de tarea que recomienda
 * {@code nomic-embed-text} ({@code search_query:} / {@code search_document:}).
 *
 * <p>No necesita Postgres: usa un almacén vectorial en memoria. Requiere Ollama con
 * {@code nomic-embed-text}. Ejecución:
 * <pre>
 * OLLAMA_INTEGRATION_ENABLED=true mvn -Dit.test=CatalogRetrievalCalibrationIntegrationTest verify
 * </pre>
 * Para probar otro modelo de embeddings (descargado antes con {@code ollama pull}), agregar por ejemplo
 * {@code OLLAMA_EMBEDDING_MODEL=bge-m3}. El reporte indica con qué modelo se generó.
 * El reporte se imprime y se guarda en {@code target/retrieval-calibration.txt}.
 */
@SpringBootTest
@ActiveProfiles("poc-ollama")
@EnabledIfEnvironmentVariable(named = "OLLAMA_INTEGRATION_ENABLED", matches = "true")
class CatalogRetrievalCalibrationIntegrationTest {

    private static final int TOP_K = 4;
    private static final double[] THRESHOLDS = {0.40, 0.45, 0.50, 0.55, 0.60, 0.65, 0.70, 0.75, 0.80};

    /**
     * Consulta de prueba. {@code expected} vacío = no debería encontrarse nada en el catálogo.
     * Grupos: "base" (las del primer reporte), "telegráfica" (cómo suele escribirla un modelo al armar la
     * consulta: pocas palabras) y "nuevas" (no vistas al elegir el umbral: sirven para validarlo).
     */
    private record Case(String group, String query, String hotelId, Set<String> expected, String note) {
        boolean negative() {
            return expected.isEmpty();
        }
    }

    private static final String BASE = "base";
    private static final String TELEGRAPHIC = "telegráfica";
    private static final String HELD_OUT = "nuevas";

    private static final Set<String> BOTH_CHECK_OUT = Set.of("htl01-check-in-out", "htl02-check-in-out");
    private static final Set<String> BOTH_PETS = Set.of("htl01-mascotas", "htl02-mascotas");

    private static final List<Case> CASES = List.of(
            new Case(BASE, "horario de check-in", "HTL01", Set.of("htl01-check-in-out"), ""),
            new Case(BASE, "¿Hasta qué hora es el check-out?", null, BOTH_CHECK_OUT, "caso que falló: sin hotel"),
            new Case(BASE, "a qué hora tengo que dejar la habitación", null, BOTH_CHECK_OUT, "paráfrasis, sin hotel"),
            new Case(BASE, "late check-out", "HTL02", Set.of("htl02-check-in-out"), ""),
            new Case(BASE, "¿se puede cancelar gratis?", "HTL02", Set.of("htl02-cancelacion"), ""),
            new Case(BASE, "¿puedo ir con mi perro?", null, BOTH_PETS, "sin hotel"),
            new Case(BASE, "¿A qué hora es el desayuno?", "HTL01", Set.of("htl01-desayuno"), ""),
            new Case(BASE, "¿tienen estacionamiento?", "HTL01", Set.of("htl01-estacionamiento"), ""),
            new Case(BASE, "¿hay wifi gratis?", null, Set.of("htl01-wifi"), "sin hotel"),
            new Case(BASE, "horario del spa", "HTL02", Set.of("htl02-spa"), ""),
            new Case(BASE, "pileta climatizada", "HTL02", Set.of("htl02-pileta"), ""),
            new Case(BASE, "traslado desde el aeropuerto", null, Set.of("htl02-traslados"), "sin hotel"),
            new Case(BASE, "¿tiene gimnasio?", "HTL01", Set.of(), "fuera del catálogo"),
            new Case(BASE, "¿hay servicio de lavandería?", null, Set.of(), "fuera del catálogo"),
            new Case(BASE, "¿cuánto cuesta la habitación por noche?", null, Set.of(), "precios: no está en el catálogo"),
            new Case(BASE, "¿cómo está el clima en Buenos Aires?", null, Set.of(), "sin relación"),

            new Case(TELEGRAPHIC, "check-out", null, BOTH_CHECK_OUT, ""),
            new Case(TELEGRAPHIC, "hora check-out", null, BOTH_CHECK_OUT, ""),
            new Case(TELEGRAPHIC, "checkout horario", null, BOTH_CHECK_OUT, ""),
            new Case(TELEGRAPHIC, "estacionamiento", "HTL01", Set.of("htl01-estacionamiento"), ""),
            new Case(TELEGRAPHIC, "mascotas", null, BOTH_PETS, ""),
            new Case(TELEGRAPHIC, "desayuno horario", "HTL01", Set.of("htl01-desayuno"), ""),

            new Case(HELD_OUT, "¿a qué hora puedo ingresar al hotel?", "HTL02", Set.of("htl02-check-in-out"), ""),
            new Case(HELD_OUT, "¿hasta cuándo puedo cancelar sin cargo?", "HTL01", Set.of("htl01-cancelacion"), ""),
            new Case(HELD_OUT, "¿se puede desayunar tarde?", "HTL01", Set.of("htl01-desayuno"), ""),
            new Case(HELD_OUT, "¿admiten gatos?", null, BOTH_PETS, "sin hotel"),
            new Case(HELD_OUT, "¿hay pileta?", "HTL02", Set.of("htl02-pileta"), ""),
            new Case(HELD_OUT, "¿qué tan rápido es el wifi?", "HTL01", Set.of("htl01-wifi"), ""),
            new Case(HELD_OUT, "¿hay restaurante a la carta?", null, Set.of(), "fuera del catálogo"),
            new Case(HELD_OUT, "¿se puede pagar con tarjeta?", null, Set.of(), "fuera del catálogo"),
            new Case(HELD_OUT, "¿tienen cuna para bebés?", "HTL01", Set.of(), "fuera del catálogo")
    );

    @Autowired
    private EmbeddingModel embeddingModel;

    @Autowired
    private ObjectMapper objectMapper;

    @Value("${spring.ai.ollama.embedding.options.model:?}")
    private String embeddingModelName;

    @Test
    void calibratesTheSimilarityThreshold() throws Exception {
        List<CatalogDocument> documents = loadCatalog();

        StringBuilder report = new StringBuilder();
        report.append("Calibración de recuperación del catálogo (top-k=").append(TOP_K).append(")\n");
        report.append("Modelo de embeddings: ").append(embeddingModelName).append('\n');
        report.append("Documentos: ").append(documents.size()).append(", consultas: ").append(CASES.size())
                .append(" (").append(CASES.stream().filter(Case::negative).count()).append(" negativas)\n");

        double plainRecall = run(report, "SIN prefijos", documents, "", "");
        run(report, "CON prefijos (search_document: / search_query:)", documents,
                "search_document: ", "search_query: ");

        String text = report.toString();
        System.out.println(text);
        Path out = Path.of("target/retrieval-calibration.txt");
        Files.createDirectories(out.getParent());
        Files.writeString(out, text);

        // Piso de cordura: sin umbral, el documento esperado debería aparecer entre los primeros resultados.
        assertTrue(plainRecall >= 0.75,
                "Sin umbral, solo " + plainRecall + " de las consultas positivas recuperan su documento en el top-"
                        + TOP_K + ": revisar el modelo de embeddings o el catálogo");
    }

    /** Corre todas las consultas con una variante de texto; devuelve el recall@k sin umbral. */
    private double run(StringBuilder report, String title, List<CatalogDocument> documents,
                       String docPrefix, String queryPrefix) {
        SimpleVectorStore store = SimpleVectorStore.builder(embeddingModel).build();
        PgVectorCatalogAdapter catalog = new PgVectorCatalogAdapter(store, TOP_K, 0.65d);

        catalog.upsertAll(documents.stream()
                .map(d -> new CatalogDocument(d.id(), d.hotelId(), d.category(), docPrefix + d.content(), d.metadata()))
                .toList());

        report.append("\n==================== ").append(title).append(" ====================\n");

        // Ranking completo por consulta (sin umbral efectivo).
        List<List<RetrievedChunk>> rankings = CASES.stream()
                .map(c -> catalog.search(queryPrefix + c.query(), c.hotelId(), documents.size(), 0.0001d))
                .toList();

        for (int i = 0; i < CASES.size(); i++) {
            Case c = CASES.get(i);
            List<RetrievedChunk> ranking = rankings.get(i);
            report.append(String.format("%n[%s/%s] \"%s\"%s%s%n",
                    c.negative() ? "NEG" : "POS", c.group(), c.query(),
                    c.hotelId() == null ? "" : " (hotel " + c.hotelId() + ")",
                    c.note().isEmpty() ? "" : " — " + c.note()));
            if (ranking.isEmpty()) {
                report.append("    (sin resultados)\n");
            }
            for (int r = 0; r < Math.min(ranking.size(), 4); r++) {
                RetrievedChunk chunk = ranking.get(r);
                report.append(String.format("    %d. %-24s %.3f%s%n", r + 1, chunk.documentId(), chunk.score(),
                        c.expected().contains(chunk.documentId()) ? "  <- esperado" : ""));
            }
        }

        // Barrido de umbrales, por grupo de consultas.
        List<String> groups = CASES.stream().map(Case::group).distinct().toList();

        for (String group : groups) {
            List<Integer> indexes = new ArrayList<>();
            for (int i = 0; i < CASES.size(); i++) {
                if (CASES.get(i).group().equals(group)) {
                    indexes.add(i);
                }
            }
            long positives = indexes.stream().filter(i -> !CASES.get(i).negative()).count();
            long negatives = indexes.size() - positives;

            report.append(String.format("%nBarrido de umbrales — grupo \"%s\" (%d con respuesta, %d fuera del catálogo)%n",
                    group, positives, negatives));
            report.append(String.format("%-8s %-22s %-24s %-22s%n",
                    "umbral", "POS con ≥1 esperado", "POS con TODOS esperados", "NEG que devuelven algo"));

            for (double t : THRESHOLDS) {
                int anyHit = 0;
                int allHit = 0;
                int falsePositives = 0;
                for (int i : indexes) {
                    Case c = CASES.get(i);
                    List<String> aboveThreshold = rankings.get(i).stream()
                            .limit(TOP_K)
                            .filter(chunk -> chunk.score() >= t)
                            .map(RetrievedChunk::documentId)
                            .toList();
                    if (c.negative()) {
                        if (!aboveThreshold.isEmpty()) {
                            falsePositives++;
                        }
                    } else {
                        if (aboveThreshold.stream().anyMatch(c.expected()::contains)) {
                            anyHit++;
                        }
                        if (aboveThreshold.containsAll(c.expected())) {
                            allHit++;
                        }
                    }
                }
                report.append(String.format("%-8.2f %-22s %-24s %-22s%n", t,
                        anyHit + "/" + positives, allHit + "/" + positives,
                        negatives == 0 ? "-" : falsePositives + "/" + negatives));
            }
        }

        // Recall sin umbral del grupo base, para el piso de cordura.
        long basePositives = 0;
        long baseHits = 0;
        for (int i = 0; i < CASES.size(); i++) {
            Case c = CASES.get(i);
            if (!c.group().equals(BASE) || c.negative()) {
                continue;
            }
            basePositives++;
            if (rankings.get(i).stream().limit(TOP_K).anyMatch(chunk -> c.expected().contains(chunk.documentId()))) {
                baseHits++;
            }
        }
        return basePositives == 0 ? 1.0 : (double) baseHits / basePositives;
    }

    private List<CatalogDocument> loadCatalog() throws Exception {
        try (InputStream in = getClass().getResourceAsStream("/catalog/hotels.json")) {
            return objectMapper.readValue(in, new TypeReference<List<CatalogDocument>>() { });
        }
    }
}
