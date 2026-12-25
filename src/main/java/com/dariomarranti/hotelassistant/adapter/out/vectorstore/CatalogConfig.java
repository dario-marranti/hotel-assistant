package com.dariomarranti.hotelassistant.adapter.out.vectorstore;

import com.dariomarranti.hotelassistant.application.port.out.HotelCatalogSearchPort;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.Resource;

@Configuration
public class CatalogConfig {

    @Bean
    @ConditionalOnProperty(prefix = "assistant.rag.pgvector", name = "enabled", havingValue = "true", matchIfMissing = true)
    HotelCatalogSearchPort pgVectorCatalog(
            VectorStore vectorStore,
            @Value("${assistant.rag.top-k:4}") int topK,
            @Value("${assistant.rag.min-score:0.55}") double minScore) {
        return new PgVectorCatalogAdapter(vectorStore, topK, minScore);
    }

    @Bean
    @ConditionalOnProperty(prefix = "assistant.rag.pgvector", name = "enabled", havingValue = "false")
    HotelCatalogSearchPort emptyCatalog() {
        return new EmptyCatalogSearchAdapter();
    }

    @Bean
    @ConditionalOnProperty(prefix = "assistant.rag", name = "seed-on-startup", havingValue = "true")
    ApplicationRunner catalogSeedRunner(
            HotelCatalogSearchPort catalog,
            ObjectMapper objectMapper,
            @Value("classpath:catalog/hotels.json") Resource source) {
        CatalogSeeder seeder = new CatalogSeeder(catalog, objectMapper, source);
        return args -> seeder.seed();
    }
}
