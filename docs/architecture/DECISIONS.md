## ADR: Detener el ciclo del agente ante resultados pending

**Fecha:** 2026-12-17  
**Estado:** Aceptada

### Contexto

El servicio `hotel-search` procesa las búsquedas de forma asíncrona mediante Kafka. Por este motivo, una consulta de conteo puede devolver un resultado todavía no disponible, aunque el registro de la búsqueda haya sido exitoso.

Actualmente, `HotelSearchRestAdapter` implementa reintentos acotados para las consultas GET. Sin embargo, si después de esos reintentos el resultado continúa pendiente, `HotelAssistantAgent` incorpora el resultado al historial y vuelve a consultar al LLM.

Esto permite que el modelo solicite nuevamente `get_search_count`, generando consultas redundantes y consumo adicional de tokens.

### Decisión

Cuando `HotelAssistantAgent` recibe un `SearchCountPendingResult`, debe interrumpir inmediatamente el ciclo de tool calling y devolver una respuesta controlada.

No debe realizar otra llamada al LLM ni volver a ejecutar automáticamente `get_search_count` para esa búsqueda durante la misma ejecución.

### Justificación

- Evitar consultas redundantes al servicio externo.
- Evitar delegar al LLM una decisión de control que corresponde a la aplicación.
- Reducir consumo de tokens y latencia.
- Mantener los reintentos en una única responsabilidad: el adaptador HTTP.
- Diferenciar claramente un resultado pendiente de un error.

### Alternativas consideradas

1. Permitir que el LLM decida si vuelve a consultar. Descartada porque introduce comportamiento no determinístico.
2. Permitir nuevas consultas hasta alcanzar `MAX_TOOL_ROUNDS`. Descartada porque puede generar tráfico innecesario.
3. Interrumpir el ciclo y devolver una respuesta controlada. Aceptada.

### Consecuencias

- El agente debe reconocer explícitamente `SearchCountPendingResult`.
- Se incorpora una respuesta controlada sin una nueva llamada al LLM.
- Se agregan tests que verifican la interrupción del ciclo.
- Los reintentos HTTP permanecen bajo responsabilidad de `HotelSearchRestAdapter`.