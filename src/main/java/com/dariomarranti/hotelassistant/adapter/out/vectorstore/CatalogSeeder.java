package com.dariomarranti.hotelassistant.adapter.out.vectorstore;

import com.dariomarranti.hotelassistant.application.port.out.HotelCatalogSearchPort;
import com.dariomarranti.hotelassistant.domain.CatalogDocument;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.Resource;

import java.io.IOException;
import java.io.InputStream;
import java.util.List;

/**
 * Carga el catálogo sintético en el almacén vectorial. Es idempotente: los documentos tienen
 * identificadores estables, así que correrlo más de una vez los reemplaza en lugar de duplicarlos.
 */
public class CatalogSeeder {

    private static final Logger log = LoggerFactory.getLogger(CatalogSeeder.class);

    private final HotelCatalogSearchPort catalog;
    private final ObjectMapper objectMapper;
    private final Resource source;

    public CatalogSeeder(HotelCatalogSearchPort catalog, ObjectMapper objectMapper, Resource source) {
        this.catalog = catalog;
        this.objectMapper = objectMapper;
        this.source = source;
    }

    /** @return cantidad de documentos cargados, o 0 si falló (la app sigue funcionando sin catálogo). */
    public int seed() {
        try (InputStream in = source.getInputStream()) {
            List<CatalogDocument> documents = objectMapper.readValue(in, new TypeReference<>() { });
            catalog.upsertAll(documents);
            log.info("catalog_seeded documents={}", documents.size());
            return documents.size();

        } catch (IOException | RuntimeException e) {
            // Típico: Ollama o Postgres todavía no disponibles. No debe impedir que la app arranque.
            log.warn("catalog_seed_failed reason={}", e.getMessage(), e);
            return 0;
        }
    }
}
