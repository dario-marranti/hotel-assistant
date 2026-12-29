### 2026-12-20 — Cierre de Semana 3 y arranque de Semana 4

* **Cierre Semana 3:**
    * Corregida la regresión de compilación tras el refactor de `HotelCatalogSearchPort` (`RetrievedChunk` de dominio y `CatalogDocument` con `Map.of()` como 5.º argumento en `PgVectorCatalogAdapterTest`).
    * Verificada la rama `dev` con 69 tests en verde, 0 fallos y reporte JaCoCo (`0.8.12`) generado.
* **Arranque Semana 4 (`week4`):**
    * Creado el schema de evaluación (`EvalDataset`, `EvalCase`, `EvalReport`), `OfflineEvaluationHarnessTest` y el dataset inicial `src/test/resources/eval/week4-cases.json`.
    * Primera corrida offline persistiendo `target/eval-report.json` (`4/4` casos en el simulador inicial; suite total en 70 tests antes de reubicar las clases de `eval` a `src/test`).
* **Pendientes inmediatos:**
    * Mover `Eval*.java` de `src/main` a `src/test` (si aún no se aplicó) y eliminar el duplicado de `week4-cases.json` bajo `src/test/java`.
    * Sustituir `simulateCase` por `HotelAssistantAgent` + `ToolExecutor` con fakes de `LlmClient`, `HotelSearchGateway` y `HotelCatalogSearchPort`.
    * Ampliar `week4-cases.json` con casos multi-hotel, ambiguos, fuera de catálogo y errores de edades.

### 2026-12-20 — Estabilización de la rama `dev` tras el cierre de la semana 3

* **Contexto:** la suite (69 tests) estaba en verde, pero una revisión encontró que el cierre había quitado funcionalidad y que la app no podía arrancar. Los tests del agente mockean el `ToolExecutor`, así que no lo detectaban.
* **Problemas corregidos:**
    * `ToolExecutor` había perdido `register_search` y `get_search_count`. Se restauraron con su validación y tests, y `search_hotel_catalog` quedó como tercera herramienta.
    * `ToolExecutionResultSerializer` había perdido `@Component` y devolvía `count = "found"` en vez del conteo real.
    * `PgVectorCatalogAdapter` no era un bean y el catálogo no se cargaba nunca; `PgVectorStore` además exige ids UUID. Se agregó `CatalogConfig`, `CatalogSeeder` y el catálogo sintético.
    * `application.yml` con propiedades mal anidadas y cuatro lugares para el modelo; `docker-compose.yml` con dos Postgres en el mismo puerto y sin configuración para la app.
    * Dos clases de configuración de LLM con hasta cinco beans; el cliente por defecto ignoraba los timeouts. Ahora hay un único proveedor activo (`llm.provider`).
    * `SpringAiLlmAdapter` no traducía errores a `LlmUnavailableException`.
    * Se retiraron `AnthropicLlmClient` (sin conectar), `SystemPromptProvider` y su prompt (sin uso).
    * `SearchParams` pasa a ser la única fuente de validación; el conteo posterior al registro vive en `SearchCountWorkflow`.
* **Prueba nueva:** `HotelAssistantApplicationTest` levanta el contexto sin red y verifica las tres herramientas.
* **Validaciones realizadas:** el parche se preparó sin acceso a Maven; solo se compilaron las capas `domain` y `application` contra stubs. **Pendiente: `mvn verify` completo.**
* **Para la semana 4:** el harness actual simula las decisiones. Con el `ToolExecutor` restaurado ya puede cablearse al agente real con fakes de `LlmClient`, `HotelSearchGateway` y `HotelCatalogSearchPort`. Además, el dataset usa ids como `HTL-01`, que `register_search` rechaza (hotelId alfanumérico): hay que alinearlo.

### 2026-12-22 — Calibración de la recuperación del catálogo

* **Contexto:** una consulta de catálogo sin hotel (`¿Hasta qué hora es el check-out?`) devolvió `status=empty` en producción. Con el texto literal del usuario los dos hoteles puntuaban 0,70 a 0,71, así que la consulta armada por el modelo debió ser otra.
* **Hecho:** se agregó `CatalogRetrievalCalibrationIntegrationTest` (se corre a demanda con `OLLAMA_INTEGRATION_ENABLED=true`) y se midieron 31 consultas con `nomic-embed-text` y `bge-m3`, con y sin prefijos de tarea.
* **Hallazgos:** con `nomic-embed-text` las consultas telegráficas caen bajo 0,65; `bge-m3` ubica el documento correcto primero en 24/24 consultas y separa mejor lo que está del catálogo de lo que no. Los prefijos no ayudan. Detalle y tabla en ADR-W4-02.
* **Cambio:** modelo de embeddings `bge-m3`, `dimensions: 1024`, `min-score: 0.55`.
* **Pendiente:** validar de punta a punta con el agente real (¿rechaza el modelo de chat los fragmentos irrelevantes que pasan el umbral?) y repetir la calibración con un catálogo más grande.

### 2026-12-26 — Evaluación conectada al agente real (nivel 1)

* **Problema:** `OfflineEvaluationHarnessTest` decidía con `simulateCase` y no ejecutaba código del sistema; su "4/4" no medía nada.
* **Cambio:** se reemplazó por `AgentScenarioEvaluationTest` + `ScenarioRunner`, `ScriptedLlmClient`, `ScenarioGateway`, `ScenarioCatalog`, `ScenarioChecker` y `ScenarioLoader`. Dataset nuevo: `eval/agent-scenarios.json` (28 escenarios: register, count, catalog, robustness, conversation). Se eliminaron `EvalDataset`, `EvalCase`, `OfflineEvaluationHarnessTest` y `week4-cases.json`. Ver ADR-W4-03.
* **Hallazgos al cablear:** dos casos del dataset anterior no habrían pasado con el código real: usaban `HTL-01` (guion) como hotelId y `search-abc-123` como searchId, ambos rechazados por la validación. Se corrigieron y quedaron como escenarios de rechazo explícitos (`register-hotel-id-with-hyphen`, `count-invalid-search-id`).
* **Validaciones:** sin Maven. Se compiló el agente real contra stubs de Jackson/Spring y se ejecutaron los 28 escenarios (28/28), más una prueba de mutación manual con 10 defectos (10/10 detectados). **Pendiente: `mvn verify` completo.**
* **Pendiente:** nivel 2 (modelo real) y `hit@k` de punta a punta.

### 2026-12-26 — Evaluación del modelo real (nivel 2)

* **Qué se agregó:** `LiveModelEvaluationIntegrationTest` (a demanda, con Ollama) y su dataset `eval/model-cases.json` (20 casos: register 8, count 4, catalog 5, conversation 3), más `ModelCase`, `ModelCaseLoader`, `ModelRunner`, `RecordingLlmClient`, `ModelCaseEvaluator`, `ModelEvalAggregator`/`ModelEvalReport` y `OracleLlmClient`. Reporte en `target/eval-model-report.{json,md}`.
* **Criterios:** primera herramienta, argumentos de la primera llamada y resultado de punta a punta, por separado. Los casos cubren fechas sin año (con "hoy" fijo en 20/12/2026), cruce de año, orden de edades, datos que faltan (no inventar), abstención sin datos, catálogo caído y una instrucción maliciosa dentro de un fragmento.
* **Validación sin Ollama:** `ModelCaseEvaluatorTest` y una ejecución local contra el agente real (stubs de Jackson/Spring): el oráculo correcto pasa 20/20 y los 5 modelos defectuosos son detectados. Se corrigió un defecto del reporte (criterios que no aplican aparecían como `0/n`; ahora `—`).
* **Pendiente:** primera corrida con el modelo real (`llama3.1:8b`) y publicar sus resultados tal como salgan; comparar con otro modelo; considerar fijar la temperatura en el cliente para reducir la variabilidad.

### 2026-12-26 — Reglas de arquitectura como tests; Spring fuera de `application`

* **Motivo:** el objetivo es una arquitectura que se pueda mostrar como limpia. Medición previa: `domain` sin frameworks y dependencias hacia adentro (bien); `application` con 5 clases acopladas a Spring, 5 imports de Jackson y sin tests que protegieran las reglas.
* **Cambios:** `ArchitectureTest` (ArchUnit 1.4.2, 6 reglas); `config/ApplicationConfig` arma `ToolExecutionResultSerializer`, `ToolExecutor`, `SearchCountWorkflow`, `HotelAssistantAgent` y `ChatService`; se quitaron `@Service`, `@Component` y `@Value` de `application`; `ClockConfig` se movió a `config`. ADR-W5-01.
* **No cambia el comportamiento:** los constructores son los mismos. Los escenarios de evaluación (28) y los tests unitarios no deberían verse afectados; `HotelAssistantApplicationTest` verifica que el contexto arme igual.
* **Validaciones:** sin Maven. Se verificó con un análisis de imports equivalente a las reglas (0 violaciones tras el cambio, 5 antes), compilación de la capa de aplicación con stubs y los 28 escenarios contra el agente real. **Pendiente: `mvn verify` completo** (ArchUnit y el contexto de Spring no se pudieron ejecutar).
* **Próximos pasos:** partir `ToolExecutor` en herramientas individuales con un registro; adelgazar el harness de evaluación.

