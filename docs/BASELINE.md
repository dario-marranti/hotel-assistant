# Línea base

Estado de referencia a partir del cual se sigue desarrollando. Si algo de esta lista cambia, actualizá este archivo.

## Qué garantiza la línea base

1. El grafo de beans completo se arma (`ApplicationContextTest`), incluidos `HotelCatalogSearchPort`, `ToolExecutionResultSerializer` y el cliente de LLM por defecto.
2. El modelo recibe **tres** herramientas: `register_search`, `get_search_count` y `search_hotel_catalog`.
3. El conteo llega al modelo como **número** (antes llegaba el texto `"found"`).
4. Una caída del catálogo vectorial se reporta como `UNAVAILABLE` sin filtrar detalles de infraestructura.
5. `docker compose up` usa un solo Postgres y las variables que la app necesita dentro del contenedor.

## Cómo verificarla

```bash
mvn verify                          # tests unitarios + contexto + JaCoCo
docker compose up --build           # app en :8081, pgvector en :5433
curl localhost:8081/actuator/health
```

Requisitos externos para probar de punta a punta: Ollama con `llama3.1:8b` y `nomic-embed-text`, y hotel-search en `:8080`.

## Estado de verificación

* **Verificado en una corrida real de `mvn clean verify` (2026-12-23):** compila, y `ApplicationContextTest` pasa (el grafo de beans completo se arma). La suite quedó en 117 tests; la única falla de esa corrida fue un test heredado que afirmaba que había 2 herramientas (`exposesBothToolSpecsWithRequiredFields`), corregido en el commit siguiente.
* **No verificado:** `docker compose up` (no se levantó), el flujo de punta a punta con Ollama y hotel-search reales, y los tests de integración de Failsafe (se omiten sin Ollama).

## Dependencia con hotel-search

El estado `pending` depende de que `GET /count` devuelva **404** mientras Kafka no persistió la búsqueda. El hotel-search original devuelve **500**: hasta aplicar el fix (`SearchNotFoundException` → 404), el flujo "registrar y consultar enseguida" termina en "servicio no disponible". Los tests de este repo simulan el 404, por lo que no lo detectan: hace falta una prueba de integración con ambos servicios levantados.

## Deuda conocida (por prioridad)

1. **El RAG no tiene datos.** `assistant.rag.seed-on-startup` no lo lee ningún código y no hay documentos. `search_hotel_catalog` responde vacío hasta que exista la carga idempotente. Verificar además el tipo de ID del `PgVectorStore` (`id-type`): los ids actuales (`policy-checkin-htl01`) no son UUID.
2. **Formato de `hotelId`.** `register_search` exige alfanumérico (igual que hotel-search); el catálogo y sus tests usan `HTL-01`. Definir un esquema de ids único para los dos servicios.
3. **La evaluación de la semana 4 usa `simulateCase`**, no el agente real: sus métricas no miden el sistema.
4. **Modelo de embeddings:** `nomic-embed-text` (orientado a inglés) con contenido en español y `min-score` 0.65 sin calibrar. Decidir con una medición.
5. **Versiones:** Spring Boot 3.4.0 (hotel-search usa 3.4.13) y Spring AI 1.0.9 (hotel-search, 1.1.x).
6. **Sin validación de `checkIn` en el pasado** ni de que `hotelId` exista.
7. Código sin uso: `SystemPromptProvider` y `prompts/hotel-assistant-system.txt` (el prompt vive inline en el agente), `SearchHotelCatalogRequest/Response`, `CatalogSnippet`, y el cliente `AnthropicLlmClient`, que compila pero no tiene configuración que lo active.
8. El workflow siempre consulta el conteo tras registrar, aunque no se haya pedido.
