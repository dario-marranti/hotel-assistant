# hotel-assistant

Asistente conversacional que se apoya en [hotel-search](https://github.com/dario-marranti/hotel-search):
integra un LLM local (Ollama) con **tool calling** para registrar búsquedas de hotel y consultar
cuántas veces se hizo una búsqueda idéntica. Próximas semanas: RAG con pgvector y evaluación medible.

> **Estado: semana 2 de 6.** Chat + tool calling contra hotel-search. RAG y evaluación todavía no están implementados.

## Qué hace hoy

`POST /api/chat` recibe un mensaje en lenguaje natural. Si hace falta, el modelo pide ejecutar una
de dos herramientas; el código valida los argumentos, llama a hotel-search y le devuelve el resultado
al modelo para que arme la respuesta. La respuesta incluye las herramientas usadas.

| Herramienta | Qué hace | Llama a |
|---|---|---|
| `register_search` | Registra una búsqueda (hotelId, fechas `dd/MM/yyyy`, edades) | `POST /search` |
| `get_search_count` | Cuántas veces se hizo una búsqueda idéntica | `GET /count?searchId=` |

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

Sin Docker: `mvn spring-boot:run`. Tests: `mvn verify` (reporte en `target/site/jacoco`).

## Arquitectura

Puertos y adaptadores, como en hotel-search:

```
adapter/in/web             ChatController, validación, errores como ProblemDetail (RFC 7807)
application                ChatService (bucle de herramientas), ToolExecutor, puertos LlmClient y HotelSearchGateway
adapter/out/llm            OpenAiCompatibleLlmClient (Ollama y APIs con formato OpenAI)
adapter/out/hotelsearch    HotelSearchRestAdapter (timeouts y reintentos)
domain                     ChatMessage, ToolCall, ToolSpec, SearchParams, SearchCountResult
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
- **`GET /count` sí se reintenta** (errores de red, 5xx y también 404), porque hotel-search guarda el conteo
  de forma asíncrona vía Kafka y puede tardar un instante en aparecer.
- **Una herramienta por ronda.** Si el modelo pide varias a la vez (por ejemplo contar con un `searchId` que todavía
  no existe), solo se ejecuta la primera; las otras reciben un error y el modelo debe volver a pedirlas.
- **Tope de vueltas.** Máximo 4 rondas modelo → herramienta, para evitar bucles.
- **Prompt injection.** El prompt indica que lo que devuelven las herramientas son datos, no instrucciones.
  Las defensas más completas están planeadas para la semana 5.

## Limitaciones conocidas

- Un modelo local de 8B es menos confiable en tool calling que uno comercial: puede omitir una herramienta,
  inventar un argumento (que la validación rechaza) o escribir la llamada como texto.
- Sin historial de conversación.
- El conteo puede devolver "no encontrado" si el consumidor de Kafka de hotel-search está atrasado.

## Roadmap

- [x] Semana 1: esqueleto, endpoint de chat, tests, Docker Compose
- [x] Semana 2: tool calling contra hotel-search (validación, timeouts, reintentos selectivos)
- [ ] Semana 3: RAG sobre un catálogo sintético con pgvector
- [ ] Semana 4: evaluación (casos esperados, acierto de herramienta, hit@k)
- [ ] Semana 5: observabilidad (tokens, latencia, costo) y defensas contra prompt injection
- [ ] Semana 6: pulido, diagrama y registro de decisiones

## Resultados de evaluación

_Pendiente (semana 4). Se publicarán las métricas reales, incluidos los casos donde falla._
