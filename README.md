# hotel-assistant

Asistente conversacional que se apoya en [hotel-search](https://github.com/dario-marranti/hotel-search):
integra un LLM local (Ollama) con **tool calling** para registrar búsquedas de hotel y consultar
cuántas veces se hizo una búsqueda idéntica, y responde preguntas sobre políticas y servicios de los
hoteles con RAG sobre pgvector. Próximas semanas: evaluación medible y observabilidad.

## Estado del proyecto y evaluación

* **Semana 3 (RAG con `pgvector` — cerrada):** suite base de **69 tests unitarios offline en verde** (`mvn -B -ntp -o test jacoco:report`), con `RetrievedChunk` en dominio (5 campos) y `CatalogDocument` alineado a 5 argumentos en adaptadores, herramientas y serializadores.
* **Estabilización posterior (2026-12-20):** se restauraron `register_search` y `get_search_count` en `ToolExecutor`, se conectó el catálogo RAG y se unificó la configuración del LLM. Detalle en [`docs/DEVELOPMENT_LOG.md`](docs/DEVELOPMENT_LOG.md); pendiente de validar con `mvn verify`.
* **Semana 4 (Evaluación — en curso):** `AgentScenarioEvaluationTest` ejecuta el **código real** del asistente (`ChatService`, `HotelAssistantAgent`, `ToolExecutor`, serializador y workflow) con un modelo guionado, un `hotel-search` falso y un catálogo falso, sobre los escenarios de `src/test/resources/eval/agent-scenarios.json`. Es determinístico y corre en `mvn test`. **Mide que el sistema se comporte bien ante lo que el modelo y los servicios hagan; no mide si el modelo real elige bien las herramientas.** Eso lo mide el nivel 2 (abajo), que necesita Ollama.

### Evaluación del modelo real (nivel 2, a demanda)

`LiveModelEvaluationIntegrationTest` le da a un modelo real (Ollama) los mensajes de `src/test/resources/eval/model-cases.json`, **sin guion**, dentro del mismo sistema (agente, `ToolExecutor`, serializador y workflow reales; `hotel-search` y el catálogo son falsos). Cada caso se repite varias veces y se puntúa por separado:

* **Primera herramienta:** ¿pidió la herramienta correcta (o ninguna, cuando no corresponde)?
* **Argumentos:** ¿mandó los argumentos correctos en la primera llamada (hotel, fechas con año resuelto, edades en orden, sin inventar datos)?
* **Punta a punta:** ¿qué quedó como resultado observable (qué llegó a `hotel-search`, qué respondió), aunque el modelo se haya corregido en el camino?

```bash
ollama pull llama3.1:8b
OLLAMA_INTEGRATION_ENABLED=true mvn -Dit.test=LiveModelEvaluationIntegrationTest verify
cat target/eval-model-report.md
```

Variables opcionales: `LLM_MODEL`, `LLM_BASE_URL`, `EVAL_RUNS` (corridas por caso, 3 por defecto), `EVAL_CASES` (ids separados por coma). Es una **medición**, no un gate: el modelo no es determinístico y el cliente no fija la temperatura, así que con pocas corridas conviene leer los conteos (`7/9`) y no solo los porcentajes. Los casos incluyen datos faltantes (no debe inventarlos), fechas sin año (hoy es siempre 20/12/2026 en la evaluación), abstención sin datos y una instrucción maliciosa dentro de un fragmento del catálogo.

El evaluador se prueba sin Ollama en `ModelCaseEvaluatorTest`, con modelos "oráculo" (uno correcto y varios que se equivocan a propósito).

### Ejecución offline y reporte de evaluación

```bash
mvn -B -ntp -o test jacoco:report
cat target/eval-report.json   # escenarios por categoría y, si los hay, los que fallaron con su motivo
```

Cada escenario define el guion del modelo, el comportamiento de los servicios falsos y lo que se espera (herramientas ejecutadas, llamadas a hotel-search y al catálogo, qué texto recibe el modelo y qué no, respuesta final). Para agregar un caso, sumá un objeto a `agent-scenarios.json`; `AgentScenarioEvaluationTest` también verifica que el propio harness detecta expectativas incumplidas.

## Qué hace hoy
`POST /api/chat` recibe un mensaje en lenguaje natural. Si hace falta, el modelo pide ejecutar una
de tres herramientas; el código valida los argumentos, llama a hotel-search o al catálogo y le devuelve el
resultado al modelo para que arme la respuesta. La respuesta incluye las herramientas usadas.

Cuando se registra una búsqueda, el conteo **no lo pide el modelo**: lo consulta el código
(`SearchCountWorkflow`) y el modelo solo redacta la respuesta final con ese dato.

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

Necesitás cuatro cosas corriendo: Ollama (chat y embeddings), Postgres con pgvector, hotel-search
(puerto 8080) y este servicio (puerto 8081).

```bash
ollama serve
ollama pull llama3.1:8b
ollama pull bge-m3
```

En el repo de hotel-search: `docker compose up --build`. Después, acá (levanta también pgvector):

```bash
cp .env.example .env
docker compose up --build
```

Sin Docker para la app: `docker compose up -d pgvector` y `mvn spring-boot:run`.

Al arrancar se carga el catálogo sintético (`src/main/resources/catalog/hotels.json`, hoteles `HTL01` y `HTL02`)
si `RAG_SEED_ON_STARTUP=true`. Es idempotente. Si Ollama o Postgres no están listos, el seed falla con un
warning y el asistente sigue funcionando, sin catálogo.

> **Si venías de otro modelo de embeddings** (por ejemplo `nomic-embed-text`, 768 dimensiones), la tabla de pgvector
> tiene otro tamaño de vector y el seed falla. Recreala: `docker compose down -v && docker compose up -d pgvector`.

## Tests y CI

* **Suite offline (por defecto):** `mvn verify` ejecuta los tests con Surefire y genera el reporte de cobertura en `target/site/jacoco` sin depender de Ollama, Postgres ni `hotel-search`. Incluye `HotelAssistantApplicationTest`, que levanta el contexto completo (perfil `test`) y comprueba que el agente, el cliente LLM, el catálogo y las tres herramientas quedan cableados.
* **Paridad con Ollama (Failsafe):** `LlmAdapterParityIntegrationTest` valida la equivalencia funcional entre adaptadores LLM y corre aislada en `maven-failsafe-plugin` solo cuando se habilita explícitamente:
  ```bash
  OLLAMA_INTEGRATION_ENABLED=true mvn -Dit.test=LlmAdapterParityIntegrationTest verify -DfailIfNoTests=true
  ```
* **GitHub Actions:** [`.github/workflows/ci.yml`](.github/workflows/ci.yml) corre `mvn verify` en cada `push` a `main` o `dev` y en cada `pull_request` hacia esas ramas, y expone un job manual (`workflow_dispatch` con `run_ollama_parity=true`) que levanta Ollama y ejecuta la prueba de paridad en Failsafe.

## Arquitectura

Puertos y adaptadores, como en hotel-search. Las reglas se verifican en cada build con ArchUnit (`ArchitectureTest`): las dependencias apuntan hacia adentro, el dominio no usa frameworks, `application` no conoce a Spring y los adaptadores no se conocen entre sí. La capa de aplicación se arma en un único lugar, `config/ApplicationConfig` (raíz de composición). Las dos excepciones documentadas (slf4j y Jackson en `application.tool`) están en ADR-W5-01.

```text
adapter/in/web             ChatController, validación, errores como ProblemDetail (RFC 7807)
application                ChatService (orquesta agente + workflow); puertos LlmClient, HotelSearchGateway y HotelCatalogSearchPort
application/agent          HotelAssistantAgent (ciclo modelo → herramienta, tope de rondas)
application/tool           ToolExecutor (valida y ejecuta las tres herramientas), resultados tipados y su serialización
application/workflow       SearchCountWorkflow (conteo determinístico tras registrar una búsqueda)
adapter/out/llm            OpenAiCompatibleLlmClient (por defecto) y springai/ (adaptador alternativo con Spring AI)
adapter/out/hotelsearch    HotelSearchRestAdapter (timeouts, reintentos y estado pendiente)
adapter/out/vectorstore    PgVectorCatalogAdapter, CatalogSeeder y la configuración del catálogo
config                     ApplicationConfig (raíz de composición de la capa de aplicación), ClockConfig
domain                     ChatMessage, ToolCall, ToolSpec, SearchParams (reglas de validación), SearchCountLookupResult, RetrievedChunk, CatalogDocument
```

## Decisiones de diseño

- **El modelo propone, el código decide.** Los argumentos que devuelve el LLM se validan antes de llamar a
  hotel-search: `ToolExecutor` interpreta el formato (fechas reales con `dd/MM/yyyy`, edades enteras) y
  `SearchParams` aplica las reglas de negocio (hotelId alfanumérico, checkIn anterior a checkOut, de 1 a 20
  edades entre 0 y 120). Estos límites son del asistente, no de hotel-search.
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
- **Una herramienta por ronda.** Si el modelo pide varias a la vez, solo se ejecuta la primera; las otras
  reciben un error y el modelo debe volver a pedirlas.
- **El conteo tras registrar no lo decide el modelo.** Evita que pida contar con un `searchId` inventado.
- **El RAG no le deja elegir al modelo `top-k` ni el umbral.** Salen de `assistant.rag.*`. Al modelo solo le llegan
  `hotelId`, `category` y `content` de cada fragmento, sin el score ni ids técnicos.
- **Un catálogo caído degrada, no rompe.** Si pgvector o los embeddings fallan, la herramienta devuelve un error
  genérico al modelo (el detalle va al log) y el resto del asistente sigue funcionando.
- **Tope de vueltas.** Máximo 4 rondas modelo → herramienta, para evitar bucles.
- **Dos adaptadores de LLM, uno activo.** `llm.provider` elige entre `openai-compatible` (por defecto, cliente HTTP
  propio con timeouts) y `spring-ai`. Criterios y estado en
  [`docs/architecture/architecture_decision_records.md`](docs/architecture/architecture_decision_records.md).
- **Prompt injection.** El prompt indica que lo que devuelven las herramientas son datos, no instrucciones.
  Las defensas más completas están planeadas para la semana 5.

## Limitaciones conocidas

- Un modelo local de 8B es menos confiable en tool calling que uno comercial: puede omitir una herramienta,
  inventar un argumento (que la validación rechaza) o escribir la llamada como texto.
- Sin historial de conversación.
- El catálogo es sintético y sus hoteles (`HTL01`, `HTL02`) no corresponden a hoteles reales de hotel-search.
- Con cualquiera de los dos proveedores, los embeddings del catálogo requieren Ollama.
- El conteo puede devolver estado pendiente (`SearchCountPending`) si el consumidor de Kafka de hotel-search está atrasado.

## Roadmap

- [x] Semana 1: esqueleto, endpoint de chat, tests, Docker Compose
- [x] Semana 2: tool calling contra hotel-search (validación, timeouts, reintentos selectivos, estado pendiente, Spring AI + Failsafe + CI)
- [x] Semana 3: RAG sobre un catálogo sintético con pgvector
- [ ] Semana 4: evaluación (hecho: regresión del sistema con escenarios; pendiente: acierto de herramienta con el modelo real y hit@k de punta a punta)
- [ ] Semana 5: observabilidad (tokens, latencia, costo) y defensas contra prompt injection
- [ ] Semana 6: pulido, diagrama y registro de decisiones

## Resultados de evaluación

_Todavía no se publicaron métricas del modelo real._ `target/eval-report.json` es la regresión del sistema (escenarios cumplidos, no calidad del modelo). Las métricas del modelo salen de `target/eval-model-report.md` (nivel 2) y se publicarán acá tal como salgan, con modelo, cantidad de corridas y los casos donde falla.