## `DECISIONS.md`

```markdown
### ADR-W3-02: `RetrievedChunk` en dominio y `CatalogDocument` de 5 argumentos
* **Estado:** Aceptada
* **Contexto:** Tras el refactor de `HotelCatalogSearchPort`, convivían referencias a `HotelCatalogSearchPort.RetrievedChunk` y constructores desactualizados de `CatalogDocument`.
* **Decisión:** Estandarizar `com.dariomarranti.hotelassistant.domain.RetrievedChunk` (5 componentes, sin `metadata`) y alinear `PgVectorCatalogAdapter`, `ToolExecutor`, `ToolExecutionResultSerializer`, `CatalogSearchResult` y sus tests.
* **Consecuencia:** Compilación limpia y cierre de Semana 3 con 69 tests en verde y reporte JaCoCo.

### ADR-W4-01: Harness de evaluación offline en `src/test` con reporte en `target/`
* **Estado:** Aceptada (en evolución)
* **Contexto:** Evaluar selección de tools, validaciones y recuperación RAG exige un gate determinístico sin depender de Ollama ni de `hotel-search` en CI.
* **Decisión:** Mantener `EvalDataset`, `EvalCase`, `EvalReport` y `OfflineEvaluationHarnessTest` en `src/test/java/.../eval/`, cargar casos desde `src/test/resources/eval/week4-cases.json` y escribir `target/eval-report.json` (ignorado en Git).
* **Consecuencia:** El artefacto de producción no absorbe clases de evaluación; el cableado real con `HotelAssistantAgent` queda como siguiente corte.