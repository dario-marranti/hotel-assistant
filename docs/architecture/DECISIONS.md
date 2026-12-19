## ADR: Búsqueda de catálogo por RAG en `ToolExecutor` vía `HotelCatalogSearchPort`

**Fecha:** 2026-12-19  
**Estado:** Aceptada

### Contexto

Para responder consultas de políticas, servicios, horarios y FAQs sin depender de `hotel-search`, se incorporó búsqueda semántica sobre un catálogo sintético respaldado por `pgvector`. Acoplar `HotelSearchGateway` al ciclo de catálogo mezclaba responsabilidades de disponibilidad/conteo con recuperación documental.

### Decisión

Delegar la herramienta `search_hotel_catalog` a `HotelCatalogSearchPort` (con parámetros acotados de `top-k` y umbral mínimo de similitud) y desacoplar `ToolExecutor` de `HotelSearchGateway` en su constructor actual.

### Justificación

- Separar con claridad el puerto de catálogo RAG del adaptador HTTP de `hotel-search`.
- Serializar resultados de catálogo (`CatalogSearchResult`) y fallos (`ToolExecutionFailure`) bajo el mismo contrato `ToolExecutionResult`.
- Mantener pruebas unitarias de `HotelAssistantAgent` aisladas del wiring concreto de herramientas.

### Consecuencias

- `ToolExecutor` recibe `HotelCatalogSearchPort`, `ObjectMapper`, `defaultTopK` y `defaultMinScore`.
- `HotelAssistantAgentTest` valida el bucle del agente con `@Mock ToolExecutor` y los records reales de `application/tool`.