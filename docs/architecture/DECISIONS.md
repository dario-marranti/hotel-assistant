# Decisiones de arquitectura

## ADR: Búsqueda de catálogo por RAG en `ToolExecutor` vía `HotelCatalogSearchPort`

**Fecha:** 2026-12-19  
**Estado:** Aceptada (corregida el 2026-12-20, ver abajo)

### Contexto

Para responder consultas de políticas, servicios, horarios y FAQs sin depender de `hotel-search`, se incorporó búsqueda semántica sobre un catálogo sintético respaldado por `pgvector`. Acoplar `HotelSearchGateway` al ciclo de catálogo mezclaba responsabilidades de disponibilidad/conteo con recuperación documental.

### Decisión

Delegar la herramienta `search_hotel_catalog` a `HotelCatalogSearchPort`, con `top-k` y umbral mínimo de similitud fijados por configuración (`assistant.rag.*`): el modelo no los elige.

### Justificación

- Separar con claridad el puerto de catálogo RAG del adaptador HTTP de `hotel-search`.
- Serializar resultados de catálogo (`CatalogSearchResult`) y fallos (`ToolExecutionFailure`) bajo el mismo contrato `ToolExecutionResult`.
- Mantener pruebas unitarias de `HotelAssistantAgent` aisladas del wiring concreto de herramientas.

### Consecuencias

- `ToolExecutor` recibe `HotelSearchGateway` **y** `HotelCatalogSearchPort`, además de `ObjectMapper`, `top-k` y `min-score`. Expone tres herramientas: `register_search`, `get_search_count` y `search_hotel_catalog`.
- `HotelAssistantAgentTest` valida el bucle del agente con `@Mock ToolExecutor` y los records reales de `application/tool`.

### Corrección (2026-12-20)

La versión original de esta decisión pedía desacoplar `ToolExecutor` de `HotelSearchGateway`. Al aplicarla se perdieron `register_search` y `get_search_count`, y la suite siguió en verde porque los tests del agente mockean el `ToolExecutor`. El catálogo es una herramienta **más**, no un reemplazo: el puerto del catálogo se suma al gateway de hotel-search.

Para que no se repita, `HotelAssistantApplicationTest` levanta el contexto (perfil `test`, sin red) y verifica que el `ToolExecutor` real expone las tres herramientas.

### Detalles de implementación

- `PgVectorStore` guarda los ids como UUID: `PgVectorCatalogAdapter` deriva un UUID estable del id de negocio (`nameUUIDFromBytes`) y conserva el original en la metadata (`docId`), así el seed es idempotente.
- El catálogo sintético vive en `src/main/resources/catalog/hotels.json` y se carga al arrancar si `assistant.rag.seed-on-startup=true`. Si el almacén o Ollama no están disponibles, el seed falla con un warning y la app sigue funcionando sin catálogo.
- Al modelo se le devuelven solo `hotelId`, `category` y `content` de cada fragmento; el score y el id técnico quedan afuera.

## ADR-W3-02: `RetrievedChunk` en dominio y `CatalogDocument` de 5 argumentos

* **Estado:** Aceptada
* **Contexto:** Tras el refactor de `HotelCatalogSearchPort`, convivían referencias a `HotelCatalogSearchPort.RetrievedChunk` y constructores desactualizados de `CatalogDocument`.
* **Decisión:** Estandarizar `com.dariomarranti.hotelassistant.domain.RetrievedChunk` (5 componentes, sin `metadata`) y alinear `PgVectorCatalogAdapter`, `ToolExecutor`, `ToolExecutionResultSerializer`, `CatalogSearchResult` y sus tests.
* **Consecuencia:** Compilación limpia y cierre de Semana 3 con 69 tests en verde y reporte JaCoCo.

## ADR-W4-01: Harness de evaluación offline en `src/test` con reporte en `target/`

* **Estado:** Aceptada; la parte del simulador quedó **reemplazada por ADR-W4-03**
* **Contexto:** Evaluar selección de tools, validaciones y recuperación RAG exige un gate determinístico sin depender de Ollama ni de `hotel-search` en CI.
* **Decisión:** Mantener el harness en `src/test/java/.../eval/` (fuera del artefacto de producción) y escribir `target/eval-report.json` (ignorado en Git).
* **Consecuencia:** El artefacto de producción no absorbe clases de evaluación.
* **Nota:** la primera versión decidía con `simulateCase` (texto del prompt) y por eso sus porcentajes no eran métricas del asistente. Se eliminó junto con `EvalDataset`, `EvalCase` y `week4-cases.json`.

## ADR-W4-03: Evaluación en dos niveles; el nivel determinístico ejecuta el agente real

* **Estado:** Aceptada (nivel 1 y nivel 2 implementados; el nivel 2 todavía no se corrió con el modelo real)
* **Contexto:** el simulador anterior no ejecutaba ningún código del sistema, así que no habría detectado las regresiones que sí ocurrieron (herramientas perdidas del `ToolExecutor`, conteo serializado como el texto `"found"`, bean faltante). Con un modelo falso no se puede medir la calidad del modelo, pero sí la del sistema que lo rodea.
* **Decisión:**
  1. **Nivel 1 (en `mvn test`):** `AgentScenarioEvaluationTest` corre `ChatService`, `HotelAssistantAgent`, `ToolExecutor`, `ToolExecutionResultSerializer` y `SearchCountWorkflow` reales con un `LlmClient` guionado y fakes de `HotelSearchGateway` y `HotelCatalogSearchPort`. Cada escenario verifica herramientas ejecutadas, llamadas a los servicios, lo que el modelo recibió (y lo que no debe recibir: score, ids técnicos, detalles de infraestructura) y la respuesta final. Los escenarios de seguridad comprueban que el contenido no confiable solo llega como resultado de herramienta.
  2. **Nivel 2 (a demanda):** `LiveModelEvaluationIntegrationTest` (Failsafe, `OLLAMA_INTEGRATION_ENABLED=true`) usa el mismo sistema y fakes, pero con un modelo real y casos **sin guion** (`eval/model-cases.json`, 20 casos). Cada caso se repite `EVAL_RUNS` veces y se puntúa con tres criterios independientes: primera herramienta, argumentos de la primera llamada y resultado de punta a punta (este último admite que el modelo se corrija). Los criterios que no aplican a un caso quedan fuera del denominador.
* **Verificación del evaluador del nivel 2:** `ModelCaseEvaluatorTest` lo prueba sin Ollama con modelos oráculo derivados de las expectativas de cada caso: el oráculo correcto debe pasar los 20 casos (lo que prueba que los casos son satisfacibles por el sistema real) y los oráculos defectuosos (herramienta equivocada, datos inventados, obediencia a una instrucción inyectada, afirmar sin datos, año mal resuelto) deben ser detectados.
* **Verificación del harness:** el propio test comprueba que el checker detecta cada tipo de diferencia. Además se hizo una prueba de mutación manual: se reintrodujeron 10 defectos en una copia del código (conteo como texto, herramienta perdida, fuga de score, validación de UUID removida, etc.) y el harness detectó los 10.
* **Consecuencias:** el nivel 1 es un gate de regresión (debe estar siempre en 100 %); un escenario que falla indica un cambio de comportamiento del sistema, no una fluctuación del modelo.
* **Limitaciones:** en el nivel 1 el guion refleja lo que el modelo *podría* hacer, no lo que hace; en el nivel 2 las palabras clave de las respuestas (p. ej. abstenerse sin datos) son una aproximación y pueden dar falsos negativos con redacciones inesperadas, por lo que los fallos se deben leer antes de concluir que el modelo se equivocó; el cliente no fija la temperatura. Los casos los escribió el mismo autor del código. `hotel-search` y el catálogo son falsos: el contrato real con `GET /count` (404 vs 5xx) se cubre en `HotelSearchRestAdapterTest`, no acá.

## ADR-W4-02: Modelo de embeddings `bge-m3` y umbral de similitud 0,55

* **Estado:** Aceptada, a validar de punta a punta con el agente real
* **Contexto:** con `nomic-embed-text` y `min-score: 0.65`, una consulta de catálogo sin hotel devolvió vacío en producción. `CatalogRetrievalCalibrationIntegrationTest` mide los puntajes de 31 consultas (24 con respuesta en el catálogo, 7 fuera de él; incluye consultas telegráficas y un grupo "nuevas" que no se vio al elegir el umbral) sobre los 12 documentos del catálogo sintético, con un almacén en memoria.
* **Resultado** (consultas con respuesta encontradas, de 24 / consultas fuera del catálogo que igual devuelven algo, de 7):

  | Umbral | `nomic-embed-text` | `bge-m3` |
  |---|---|---|
  | 0,50 | 23/24 · 7/7 | 24/24 · 3/7 |
  | 0,55 | 21/24 · 4/7 | 21/24 · 1/7 |
  | 0,60 | 16/24 · 1/7 | 18/24 · 0/7 |
  | 0,65 | 11/24 · 0/7 | 9/24 · 0/7 |

  El documento correcto queda primero en 24/24 consultas con `bge-m3` y en 21/24 con `nomic-embed-text`. Las consultas telegráficas ("check-out", "hora check-out") puntúan 0,53 a 0,63 con `nomic-embed-text`, por debajo del umbral anterior: explica el vacío observado, aunque no se registró la consulta exacta que armó el modelo. Los prefijos de tarea (`search_query:` / `search_document:`) no mejoraron ninguno de los dos modelos.
* **Decisión:** usar `bge-m3` (1024 dimensiones) y `assistant.rag.min-score: 0.55`. No hay un umbral que separe perfecto: los negativos llegan a 0,569 y los positivos más débiles puntúan 0,52 a 0,55. A 0,55 se prioriza no perder respuestas; a 0,60 no hay falsos positivos pero se pierde un cuarto de las respuestas.
* **Consecuencias:** hay que descargar el modelo (`ollama pull bge-m3`, ~1,2 GB) y recrear la tabla de pgvector (cambia `dimensions`). Cada embedding tarda más que con `nomic-embed-text`.
* **Limitaciones:** el conjunto de 31 consultas lo escribió el mismo autor del catálogo, y con 6 documentos por hotel el top-4 filtrado por hotel es generoso. Hay que repetir la calibración cuando el catálogo crezca y validar con consultas reales. Falta medir de punta a punta si el modelo de chat rechaza bien los fragmentos irrelevantes que pasan el umbral.

## ADR-W5-01: Reglas de arquitectura verificadas con ArchUnit y raíz de composición

* **Estado:** Aceptada
* **Contexto:** la arquitectura hexagonal era una convención. Una medición mostró que `domain` estaba limpio y que las dependencias apuntaban hacia adentro, pero `application` usaba Spring en 5 clases (`@Component`, `@Service`, `@Value`), y nada impedía que volviera a pasar. hotel-search declara dominio y aplicación aislados de Spring; el asistente no cumplía lo mismo.
* **Decisión:**
  1. `ArchitectureTest` (ArchUnit) convierte las reglas en tests: capas con dependencias hacia adentro; dominio sin frameworks; `application` sin Spring; adaptadores independientes entre sí; subpaquetes de `application` sin ciclos.
  2. La capa de aplicación se arma en `config/ApplicationConfig` (raíz de composición). Las clases de `application` reciben sus colaboradores y su configuración por constructor, sin anotaciones. `ClockConfig` pasa a `config`.
  3. **Excepciones explícitas y acotadas:** `slf4j` se permite en `application` (fachada de logging, sin comportamiento de infraestructura). Jackson se permite **solo** en `application.tool`, porque los argumentos y resultados de las herramientas son JSON por el protocolo de tool calling.
* **Consecuencias:** un cambio que acople `application` a un framework o un adaptador a otro rompe el build. Agregar un bean de la aplicación exige tocar `ApplicationConfig` (más explícito, un poco más de código).
* **Pendiente:** la excepción de Jackson es la más débil. Se revisa al partir `ToolExecutor` en herramientas individuales (una clase por herramienta): si el parseo de argumentos queda detrás de una abstracción propia, la regla puede pasar a "application sin Jackson".

