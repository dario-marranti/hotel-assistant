# hotel-assistant

Asistente conversacional que se apoya en [hotel-search](https://github.com/dario-marranti/hotel-search):
integra un LLM local (Ollama) con **tool calling** para registrar búsquedas de hotel y consultar
cuántas veces se hizo una búsqueda idéntica. Próximas semanas: RAG con pgvector y evaluación medible.

## Estado del proyecto y evaluación

* **Semana 3 (RAG con `pgvector` — cerrada):** suite base de **69 tests unitarios offline en verde** (`mvn -B -ntp -o test jacoco:report`), con `RetrievedChunk` en dominio (5 campos) y `CatalogDocument` alineado a 5 argumentos en adaptadores, herramientas y serializadores.
* **Semana 4 (Evaluación offline — en curso):** harness reproducible bajo `src/test/java/com/dariomarranti/hotelassistant/eval/` (`EvalDataset`, `EvalCase`, `EvalReport`, `OfflineEvaluationHarnessTest`) y dataset en `src/test/resources/eval/week4-cases.json`.

### Ejecución offline y reporte de evaluación

```bash
mvn -B -ntp -o test jacoco:report
cat target/eval-report.json
```

## Qué hace hoy
`POST /api/chat` recibe un mensaje en lenguaje natural. Si hace falta, el modelo pide ejecutar una
de dos herramientas; el código valida los argumentos, llama a hotel-search y le devuelve el resultado
al modelo para que arme la respuesta. La respuesta incluye las herramientas usadas.

| Herramienta | Qué hace | Llama a |
|---|---|---|
| `register_search` | Registra una búsqueda (hotelId, fechas `dd/MM/yyyy`, edades) | `POST /search` |
| `get_search_count` | Cuántas veces se hizo una búsqueda idéntica | `GET /count?searchId=` |
| `search_hotel_catalog` | Consulta políticas, servicios, horarios y FAQs del catálogo | `HotelCatalogSearchPort` (`pgvector`) |


El asistente no guarda historial: cada request es una conversación nueva.

```bash
curl -s localhost:8081/api/chat -H 'Content-Type: application/json' -d '{"message":"Registrá una búsqueda para el hotel 1234aBc, del 29/12/2027 al 31/12/2027, con huéspedes de 30, 29, 1 y 3 años, y decime cuántas veces se hizo"}'
```

## Cómo correrlo

Necesitás tres cosas corriendo: Ollama, hotel-search (puerto 8080) y este servicio (puerto 8081).

```bash
ollama serve
ollama pull llama3.1:8b
```

En el repo de hotel-search: `docker compose up --build`. Después, acá:

```bash
cp .env.example .env
docker compose up --build
```

Sin Docker: `mvn spring-boot:run`.

## Tests y CI

* **Suite offline (por defecto):** `mvn test` ejecuta los tests unitarios con Surefire y genera el reporte de cobertura en `target/site/jacoco` sin depender de Ollama ni de `hotel-search`.
* **Paridad con Ollama (Failsafe):** `LlmAdapterParityIntegrationTest` valida la equivalencia funcional entre adaptadores LLM y corre aislada en `maven-failsafe-plugin` solo cuando se habilita explícitamente:
  ```bash
  OLLAMA_INTEGRATION_ENABLED=true mvn -Dit.test=LlmAdapterParityIntegrationTest verify -DfailIfNoTests=true
  ```
* **GitHub Actions:** [`.github/workflows/ci.yml`](.github/workflows/ci.yml) corre `mvn test` en cada `push` y `pull_request` (`main` y `dev`), y expone un job manual (`workflow_dispatch` con `run_ollama_parity=true`) que levanta Ollama y ejecuta la prueba de paridad en Failsafe.

## Arquitectura

Puertos y adaptadores, como en hotel-search:

```text
adapter/in/web             ChatController, validación, errores como ProblemDetail (RFC 7807)
application                HotelAssistantAgent / ChatService (bucle de herramientas), ToolExecutor, puertos LlmClient y HotelSearchGateway
adapter/out/llm            SpringAiLlmClient (adaptador activo por defecto) y OpenAiCompatibleLlmClient (respaldo)
adapter/out/hotelsearch    HotelSearchRestAdapter (timeouts, reintentos y estado pendiente)
domain                     ChatMessage, ToolCall, ToolSpec, SearchParams, SearchCountLookupResult (SearchCountFound | SearchCountPending)
```

## Decisiones de diseño

- **El modelo propone, el código decide.** Los argumentos que devuelve el LLM se validan en `ToolExecutor`
  (formato de hotelId, fechas reales con `dd/MM/yyyy`, checkIn anterior a checkOut, de 1 a 20 edades enteras
  entre 0 y 120) antes de llamar a hotel-search. Estos límites de edades son del asistente, no de hotel-search.
- **Tolerancia acotada en el borde.** Las edades se aceptan como lista de enteros o en formatos inequívocos
  que los modelos chicos suelen producir (`["30","29"]`, `"[30, 29]"`, `"30,29"`) y se convierten a enteros.
  El rango se valida siempre y nunca se infieren datos.
- **Errores de herramienta como datos.** Si una validación falla o hotel-search no responde, el modelo recibe
  un JSON con el error y se lo explica al usuario o se corrige. Los detalles de infraestructura no se filtran.
- **`POST /search` no se reintenta.** No es idempotente: reintentar tras un timeout puede registrar la búsqueda
  dos veces y distorsionar el conteo.
- **`GET /count` sí se reintenta y modela el estado pendiente.** hotel-search persiste el conteo de forma
  asíncrona vía Kafka; si tras los reintentos aún devuelve 404, `HotelSearchGateway` retorna `SearchCountPending`
  y el agente corta el bucle devolviendo una respuesta determinística sin gastar otra ronda del LLM.
- **Una herramienta por ronda.** Si el modelo pide varias a la vez (por ejemplo contar con un `searchId` que todavía
  no existe), solo se ejecuta la primera; las otras reciben un error y el modelo debe volver a pedirlas.
- **Tope de vueltas.** Máximo 4 rondas modelo → herramienta, para evitar bucles.
- **Spring AI con respaldo HTTP directo.** `SpringAiLlmClient` es el adaptador activo por defecto; `OpenAiCompatibleLlmClient`
  se conserva temporalmente como respaldo bajo los criterios documentados en [`docs/architecture/architecture_decision_records.md`](docs/architecture/architecture_decision_records.md).
- **Prompt injection.** El prompt indica que lo que devuelven las herramientas son datos, no instrucciones.
  Las defensas más completas están planeadas para la semana 5.

## Limitaciones conocidas

- Un modelo local de 8B es menos confiable en tool calling que uno comercial: puede omitir una herramienta,
  inventar un argumento (que la validación rechaza) o escribir la llamada como texto.
- Sin historial de conversación.
- El conteo puede devolver estado pendiente (`SearchCountPending`) si el consumidor de Kafka de hotel-search está atrasado.

## Roadmap

- [x] Semana 1: esqueleto, endpoint de chat, tests, Docker Compose
- [x] Semana 2: tool calling contra hotel-search (validación, timeouts, reintentos selectivos, estado pendiente, Spring AI + Failsafe + CI)
- [x] Semana 3: RAG sobre un catálogo sintético con pgvector
- [ ] Semana 4: evaluación (casos esperados, acierto de herramienta, hit@k)
- [ ] Semana 5: observabilidad (tokens, latencia, costo) y defensas contra prompt injection
- [ ] Semana 6: pulido, diagrama y registro de decisiones

## Resultados de evaluación

_Pendiente (semana 4). Se publicarán las métricas reales, incluidos los casos donde falla._