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
