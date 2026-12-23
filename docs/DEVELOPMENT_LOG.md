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
### 2026-12-23 — Línea base (`baseline`)

* **Objetivo:** dejar una base que arranque y cuyos tests no oculten roturas, antes de seguir con la semana 4.
* **Regresiones corregidas (detectadas por revisión estática de `dev`, `0582ab3`):**
    * `ToolExecutor` solo registraba `search_hotel_catalog`: se habían perdido `register_search` y `get_search_count` (y con ellas la validación estricta de fechas y edades). Ahora registra las tres herramientas; la lógica original se recuperó de `main` y el catálogo se sumó encima.
    * `ToolExecutionResultSerializer` había perdido `@Component` (el agente no podía construirse) y serializaba el conteo con `found.status()`, es decir, el texto `"found"` en lugar del número. Se restauró la serialización original y se agregó el caso del catálogo.
    * `HotelCatalogSearchPort` no tenía bean: se agregó `CatalogConfig`.
    * El cliente OpenAI-compatible activo (`@Primary`) se construía sin los timeouts de `llm.*`; ahora lo crea solo `LlmConfig`, con timeouts.
* **Decisión:** el modelo ya **no** controla `minScore` en `search_hotel_catalog`; el umbral lo fija `assistant.rag.min-score`. `topK` queda acotado a 10.
* **Configuración:** `application.yml` sin bloques mal anidados (`assistant.mvc`, `assistant.ai`); `LLM_PROVIDER` ahora gobierna la selección real del cliente; `docker-compose.yml` con un solo Postgres, host/puertos correctos dentro de Docker y `depends_on`.
* **Tests:** restaurados los tests originales de `ToolExecutor` y del serializador (el de `found` ahora exige conteo numérico), más casos del catálogo; nuevo `ApplicationContextTest`, que falla si falta un bean.
* **Estado de verificación:** primera corrida real de `mvn clean verify` con 117 tests; `ApplicationContextTest` en verde. Detalle y pendientes en `docs/BASELINE.md`.
