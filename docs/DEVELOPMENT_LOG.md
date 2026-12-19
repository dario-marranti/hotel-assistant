## 2026-12-19 — Cierre de Semana 3: RAG con pgvector y estabilización de suite

**Componente:** `ToolExecutor`, `HotelAssistantAgent`, `HotelAssistantAgentTest`

**Contexto:** Cierre de la tercera semana incorporando búsqueda de catálogo con `pgvector` y alineando los tests unitarios del agente con los contratos vigentes de `application/tool` y `domain`.

**Decisión relacionada:** ADR — Búsqueda de catálogo por RAG en `ToolExecutor` vía `HotelCatalogSearchPort`.

**Cambios implementados:**
- Alineación de `HotelAssistantAgentTest` con `@Mock ToolExecutor` y constructores reales (`CatalogSearchResult`, `RegisterSearchResult`, `SearchCountPendingResult`, `SearchCountFoundResult`, `ToolExecutionFailure`).
- Verificación de `verify(toolExecutor, never()).execute(any())` en respuestas directas sin ejecución de herramientas.
- Actualización de documentación de cierre de semana 3 en `README.md` y `DECISIONS.md`.

**Validaciones realizadas:**
- Suite offline ejecutada con `mvn -B -ntp -o test`.

**Resultado:**
- Tests ejecutados: 69.
- Failures: 0.
- Errors: 0.
- Skipped: 0.
- Build: SUCCESS.

**Estado:** Implementado y validado.