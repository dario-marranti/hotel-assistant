## 2026-12-17 — Control de resultados pending en HotelAssistantAgent

**Componente:** `HotelAssistantAgent`

**Contexto:** Durante la revisión del ciclo de tool calling se identificó que un resultado `SearchCountPendingResult` provocaba una nueva consulta al LLM. El modelo podía solicitar nuevamente `get_search_count`, generando consultas redundantes.

**Decisión relacionada:** ADR — Detener el ciclo del agente ante resultados pending.

**Cambios implementados:**
- Se incorporó el reconocimiento explícito de `SearchCountPendingResult`.
- Se interrumpe inmediatamente el ciclo de tool calling al recibir un resultado pendiente.
- Se devuelve una respuesta controlada en español.
- Se evita realizar llamadas adicionales al LLM.
- Se conservan los tokens consumidos y las herramientas utilizadas.

**Validaciones realizadas:**
- Test `stopsExecutionWhenSearchCountIsPending`: verifica la interrupción del ciclo.
- Se verificó que no se realicen llamadas adicionales al LLM.
- Se verificó que `get_search_count` se ejecute una sola vez.
- Se verificó el contenido de la respuesta.
- Suite completa ejecutada mediante `mvn test`.

**Resultado:**
- Tests ejecutados: 75.
- Failures: 0.
- Errors: 0.
- Skipped: 0.
- Build: SUCCESS.

**Estado:** Implementado y validado.