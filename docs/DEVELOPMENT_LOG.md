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