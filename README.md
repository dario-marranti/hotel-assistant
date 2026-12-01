# hotel-assistant

Asistente conversacional que se apoya en [hotel-search](https://github.com/dario-marranti/hotel-search):
integra un LLM (local con Ollama o por API), y (en las próximas semanas) tool calling, RAG con pgvector y evaluación medible.

> **Estado: semana 1 de 6.** Esqueleto con arquitectura hexagonal y un endpoint que responde con el LLM.
> Tool calling, RAG y evaluación todavía no están implementados.

## Qué hace hoy

`POST /api/chat` recibe un mensaje, lo envía al LLM con un prompt de sistema y devuelve la respuesta
junto con el consumo de tokens.

```bash
curl -s localhost:8080/api/chat \
  -H 'Content-Type: application/json' \
  -d '{"message":"¿Qué conviene preguntar antes de reservar un hotel con niños?"}'
```

## Cómo correrlo

Por defecto usa un modelo local con [Ollama](https://ollama.com) (gratis, sin API key).

```bash
brew install ollama
ollama serve
ollama pull llama3.1:8b
cp .env.example .env
docker compose up --build
```

Sin Docker: `mvn spring-boot:run` (con Ollama corriendo, usa `localhost:11434` por defecto).
Tests: `mvn verify` (el reporte de cobertura queda en `target/site/jacoco`).

La primera respuesta puede tardar, porque Ollama carga el modelo en memoria.

### Otros proveedores

El adaptador `openai-compatible` sirve para cualquier API con formato OpenAI (OpenAI, Groq, etc.):
cambiá `LLM_BASE_URL`, `LLM_MODEL` y `LLM_API_KEY`. Para Anthropic: `LLM_PROVIDER=anthropic`,
`LLM_BASE_URL=https://api.anthropic.com` y tu clave en `LLM_API_KEY`.

## Arquitectura

Puertos y adaptadores, como en hotel-search:

```
adapter/in/web      ChatController, validación, errores como ProblemDetail (RFC 7807)
application         ChatService + puerto LlmClient
adapter/out/llm     OpenAiCompatibleLlmClient (Ollama y otros) y AnthropicLlmClient, ambos por HTTP con timeouts
domain              ChatMessage
```

El dominio no conoce al proveedor: cambiar de LLM es elegir otro adaptador por configuración.

`python/structured_output_demo.py` es un experimento aparte: salida JSON estructurada con
validación (pydantic) y un reintento cuando el modelo devuelve algo inválido.

## Roadmap

- [x] Semana 1: esqueleto, endpoint de chat, tests, Docker Compose
- [ ] Semana 2: tool calling contra hotel-search (validación de argumentos, timeouts, reintentos)
- [ ] Semana 3: RAG sobre un catálogo sintético con pgvector
- [ ] Semana 4: evaluación (casos esperados, acierto de herramienta, hit@k)
- [ ] Semana 5: observabilidad (tokens, latencia, costo) y defensas básicas contra prompt injection
- [ ] Semana 6: pulido, diagrama y registro de decisiones

## Resultados de evaluación

_Pendiente (semana 4). Se publicarán las métricas reales, incluidos los casos donde falla._

## Decisiones y limitaciones

_Se irán registrando a medida que se tomen._
