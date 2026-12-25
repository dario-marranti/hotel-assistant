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

* **Estado:** Aceptada (en evolución)
* **Contexto:** Evaluar selección de tools, validaciones y recuperación RAG exige un gate determinístico sin depender de Ollama ni de `hotel-search` en CI.
* **Decisión:** Mantener `EvalDataset`, `EvalCase`, `EvalReport` y `OfflineEvaluationHarnessTest` en `src/test/java/.../eval/`, cargar casos desde `src/test/resources/eval/week4-cases.json` y escribir `target/eval-report.json` (ignorado en Git).
* **Consecuencia:** El artefacto de producción no absorbe clases de evaluación; el cableado real con `HotelAssistantAgent` queda como siguiente corte.
* **Limitación actual:** el harness simula las decisiones (`simulateCase`), así que sus resultados no son métricas del asistente real hasta que ese cableado exista.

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

