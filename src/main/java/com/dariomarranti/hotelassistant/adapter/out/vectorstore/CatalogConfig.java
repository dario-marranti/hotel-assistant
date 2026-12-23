package com.dariomarranti.hotelassistant.adapter.out.vectorstore;

import com.dariomarranti.hotelassistant.application.port.out.HotelCatalogSearchPort;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Conecta el puerto del catálogo con el VectorStore de Spring AI (pgvector). */
@Configuration
public class CatalogConfig {

    @Bean
    HotelCatalogSearchPort hotelCatalogSearchPort(
            VectorStore vectorStore,
            @Value("${assistant.rag.top-k:4}") int topK,
            @Value("${assistant.rag.min-score:0.65}") double minScore) {
        return new PgVectorCatalogAdapter(vectorStore, topK, minScore);
    }
}
