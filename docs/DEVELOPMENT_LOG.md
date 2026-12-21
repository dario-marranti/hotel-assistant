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

