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

* Evitar consultas redundantes al servicio externo.
* Evitar delegar al LLM una decisión de control que corresponde a la aplicación.
* Reducir consumo de tokens y latencia.
* Mantener los reintentos en una única responsabilidad: el adaptador HTTP.
* Diferenciar claramente un resultado pendiente de un error.

### Alternativas consideradas

1. Permitir que el LLM decida si vuelve a consultar. Descartada porque introduce comportamiento no determinístico.
2. Permitir nuevas consultas hasta alcanzar `MAX_TOOL_ROUNDS`. Descartada porque puede generar tráfico innecesario.
3. Interrumpir el ciclo y devolver una respuesta controlada. Aceptada.

### Consecuencias

* El agente debe reconocer explícitamente `SearchCountPendingResult`.
* Se incorpora una respuesta controlada sin una nueva llamada al LLM.
* Se agregan tests que verifican la interrupción del ciclo.
* Los reintentos HTTP permanecen bajo responsabilidad de `HotelSearchRestAdapter`.

## ADR: Evaluación de `OpenAiCompatibleLlmClient` frente a Spring AI 1.0.9

**Fecha:** 2026-12-18

**Estado:** Aceptada (respaldo temporal tras POC)

### Contexto

Durante la POC del adaptador de salida `LlmClient` (Java 21, Spring Boot 3.4, arquitectura hexagonal), se cablearon en paralelo `springAiLlmClient` (sobre Spring AI `1.0.9` con `OllamaOptions` y `internalToolExecutionEnabled(false)`) y `openAiCompatibleLlmClient` (basado en `RestClient` y `LlmProperties`). En pruebas de paridad contra Ollama local (`llama3.1:8b`, perfil `poc-ollama`, ejecutadas en Failsafe `verify`) ambos cumplieron el contrato de texto, telemetría positiva y *tool calling* con ejecución manual en el agente, con asimetrías menores como `id` vacío en `tool_call` según el runtime.

### Decisión

Conservar temporalmente `OpenAiCompatibleLlmClient` como adaptador secundario/respaldo detrás del puerto `LlmClient` mientras se estabiliza la operación con Spring AI `1.0.9`, y aplicar los criterios definidos abajo antes de retirarlo o promoverlo a único adaptador.

### Justificación

* **Pros de conservar `OpenAiCompatibleLlmClient`:**
  * Escape hatch operativo ante regresiones de serialización, *tool calling* o `Usage` en una versión de Spring AI.
  * Mayor control directo sobre `RestClient`, encabezados, timeouts y runtimes OpenAI-compatibles.
  * Referencia cruzada en `LlmAdapterParityIntegrationTest` para detectar deriva entre adaptadores.
* **Contras de conservar `OpenAiCompatibleLlmClient`:**
  * Duplicación de mappers y DTOs para mensajes, herramientas y tokens.
  * Riesgo de deriva silenciosa en campos opcionales si no se mantiene la paridad en `verify`.
  * Menor aprovechamiento directo de la observabilidad y convenciones nativas de Spring AI.

### Alternativas consideradas

1. Reemplazar de inmediato `OpenAiCompatibleLlmClient` por `springAiLlmClient`. Descartada por ahora hasta acumular estabilidad operativa frente a cambios de Spring AI `1.0.9`.
2. Mantener ambos adaptadores sin criterios formales de retiro. Descartada porque perpetúa mantenimiento duplicado.
3. Conservar `OpenAiCompatibleLlmClient` como respaldo temporal sujeto a criterios explícitos de retiro. Aceptada.

### Criterios de decisión

* **Conservar `OpenAiCompatibleLlmClient` si se cumple al menos uno:**
  * Incidencias en producción o staging atribuibles a `SpringAiLlmAdapter` / `OllamaChatModel` sin workaround limpio.
  * Dependencia de gateways o proveedores `/v1` con contratos que Spring AI no normaliza igual.
  * Necesidad de fallback rápido por `llm.provider`.
* **Reemplazar / retirar `OpenAiCompatibleLlmClient` si se cumplen todos:**
  * Paridad sostenida en `LlmAdapterParityIntegrationTest` (y suites equivalentes contra el proveedor objetivo) sin parches durante al menos dos ciclos o releases.
  * Cobertura funcional completa (*tool calling* manual, manejo de errores y métricas de tokens) verificada en el proveedor final.
  * Cero incidentes reales cubiertos por el cliente propio frente al costo de mantenimiento de mappers y `LlmProperties`.

### Consecuencias

* El puerto `LlmClient` permanece sin cambios y la conmutación sigue siendo reversible por configuración.
* Los tests de paridad permanecen aislados en Failsafe (`verify`) para no afectar `mvn test` offline.
* Si se retira `OpenAiCompatibleLlmClient`, se limpiarán sus propiedades asociadas en `LlmProperties`.

### Actualización (2026-12-20)

* La selección del adaptador se hace con una única propiedad, `llm.provider`: `openai-compatible` (valor por defecto) o `spring-ai`. Se eliminó el segundo namespace `hotel-assistant.llm` y `LlmPocProperties`; ambos adaptadores usan `llm.model` y `llm.max-tokens`.
* Solo un `LlmClient` está activo por vez (`LlmConfig` y `SpringAiLlmConfig`, ambos condicionales). Antes había hasta cinco beans y el cliente por defecto se construía sin los timeouts de `llm.*`.
* `LlmAdapterParityIntegrationTest` arma el adaptador de Spring AI a mano a partir del `ChatModel`, para poder comparar los dos contra el mismo Ollama.
* El valor por defecto sigue siendo `openai-compatible`, lo que contradice la intención original de esta decisión (Spring AI como principal). Para promover Spring AI basta cambiar `matchIfMissing` entre las dos configuraciones y el valor por defecto de `LLM_PROVIDER`. Pendiente de decidir.
* Se retiró `AnthropicLlmClient`: no estaba conectado a ninguna configuración.
* `SpringAiLlmAdapter` traduce los fallos del proveedor y las respuestas vacías a `LlmUnavailableException` (HTTP 503), igual que el adaptador HTTP.
